package openggf.racing.server.master;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.net.identity.PlayerIdentity;
import com.openggf.net.protocol.VerdictCodec;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelFuture;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpContent;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpRequest;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpUtil;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.codec.http.LastHttpContent;
import io.netty.handler.codec.http.QueryStringDecoder;
import io.netty.util.ReferenceCountUtil;
import io.netty.util.concurrent.ScheduledFuture;

import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/** Bounded HTTP recording and verifier API mounted ahead of the master WebSocket. */
public final class MasterHttpRoutes extends SimpleChannelInboundHandler<FullHttpRequest> {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final System.Logger LOG = System.getLogger(MasterHttpRoutes.class.getName());

    private record RegisterRequest(String pubKeyBase64, Set<String> fingerprints,
                                   Long issuedAtMillis, String proofBase64) { }
    private record RegisterResponse(String workerId, String workerToken) { }
    private record VerdictRequest(String jobId, String result, String signatureBase64) { }
    private record RequestData(HttpMethod method, String path, String authorization,
                               String workerId, byte[] body, boolean keepAlive) { }
    private record ResponseData(HttpResponseStatus status, String contentType, byte[] body) { }

    private final MasterConfig config;
    private final Function<String, Optional<String>> sessionIdentity;
    private final RecordingBlobStore blobs;
    private final VerifierRegistry verifiers;
    private final VerificationJobQueue jobs;
    private final VerdictConsequences consequences;
    private final LongSupplier clock;
    private final BiConsumer<VerificationJobQueue.Job, Boolean> verdictRouter;
    private final Map<String, Long> lastUploadByIdentity;
    private final MasterHttpAdmission admission;
    private Pending pending;
    private boolean terminal;
    private boolean responsePending;
    private ScheduledFuture<?> closeTimeout;

    private static final class Pending {
        final MasterHttpAdmission.Ticket ticket;
        ScheduledFuture<?> timeout;

        Pending(MasterHttpAdmission.Ticket ticket) {
            this.ticket = ticket;
        }

        void finish() {
            try {
                cancelTimeout(timeout);
            } finally {
                ticket.finish();
            }
        }
    }

    public MasterHttpRoutes(MasterConfig config,
                            Function<String, Optional<String>> sessionIdentity,
                            RecordingBlobStore blobs, VerifierRegistry verifiers,
                            VerificationJobQueue jobs, VerdictConsequences consequences,
                            LongSupplier clock, Executor brokerLoop,
                            BiConsumer<VerificationJobQueue.Job, Boolean> verdictRouter,
                            Map<String, Long> lastUploadByIdentity) {
        this(config, sessionIdentity, blobs, verifiers, jobs, consequences, clock,
                brokerLoop, verdictRouter, lastUploadByIdentity,
                new MasterHttpAdmission(brokerLoop));
    }

    MasterHttpRoutes(MasterConfig config,
                     Function<String, Optional<String>> sessionIdentity,
                     RecordingBlobStore blobs, VerifierRegistry verifiers,
                     VerificationJobQueue jobs, VerdictConsequences consequences,
                     LongSupplier clock, Executor brokerLoop,
                     BiConsumer<VerificationJobQueue.Job, Boolean> verdictRouter,
                     Map<String, Long> lastUploadByIdentity, MasterHttpAdmission admission) {
        this.config = config;
        this.sessionIdentity = sessionIdentity;
        this.blobs = blobs;
        this.verifiers = verifiers;
        this.jobs = jobs;
        this.consequences = consequences;
        this.clock = clock;
        this.verdictRouter = verdictRouter;
        this.lastUploadByIdentity = lastUploadByIdentity;
        this.admission = admission;
    }

    public MasterHttpRoutes(MasterConfig config,
                            Function<String, Optional<String>> sessionIdentity,
                            RecordingBlobStore blobs, VerifierRegistry verifiers,
                            VerificationJobQueue jobs, VerdictConsequences consequences,
                            LongSupplier clock, Executor brokerLoop,
                            BiConsumer<VerificationJobQueue.Job, Boolean> verdictRouter) {
        this(config, sessionIdentity, blobs, verifiers, jobs, consequences, clock,
                brokerLoop, verdictRouter, new HashMap<>());
    }

    /** Compatibility constructor for focused route tests. */
    public MasterHttpRoutes(MasterConfig config, Predicate<String> sessionTokenValid,
                            RecordingBlobStore blobs, VerifierRegistry verifiers,
                            VerificationJobQueue jobs, VerdictConsequences consequences,
                            LongSupplier clock, Executor brokerLoop,
                            BiConsumer<VerificationJobQueue.Job, Boolean> verdictRouter) {
        this(config, (Function<String, Optional<String>>) token ->
                        sessionTokenValid.test(token)
                                ? Optional.of("player") : Optional.empty(),
                blobs, verifiers, jobs, consequences, clock, brokerLoop, verdictRouter);
    }

    @Override
    protected void channelRead0(ChannelHandlerContext context, FullHttpRequest request) {
        if (!context.channel().isActive() || terminal) return;
        if (pending != null || responsePending) {
            // autoRead cannot stop messages already decoded from the current TCP read.
            // Closing without a second response preserves HTTP response ordering.
            context.close();
            return;
        }
        String path;
        try {
            path = new QueryStringDecoder(request.uri()).path();
        } catch (IllegalArgumentException malformedUri) {
            reject(context, HttpResponseStatus.BAD_REQUEST, HttpUtil.isKeepAlive(request));
            return;
        }
        if (!path.startsWith("/recordings") && !path.startsWith("/verifier")) {
            context.fireChannelRead(request.retain());
            return;
        }
        int bytes = request.content().readableBytes();
        if (bytes > maxHttpBodyBytes(config)) {
            reject(context, HttpResponseStatus.REQUEST_ENTITY_TOO_LARGE);
            return;
        }
        MasterHttpAdmission.Ticket ticket = admission.reserve(bytes);
        if (ticket == null) {
            reject(context, HttpResponseStatus.SERVICE_UNAVAILABLE);
            return;
        }
        Pending accepted = new Pending(ticket);
        pending = accepted;
        context.channel().config().setAutoRead(false);
        try {
            accepted.timeout = context.executor().schedule(() -> {
                if (pending == accepted) context.close();
            }, 30, TimeUnit.SECONDS);
            RequestData data = new RequestData(request.method(), path,
                    request.headers().get(HttpHeaderNames.AUTHORIZATION),
                    request.headers().get("X-Worker-Id"),
                    ByteBufUtil.getBytes(request.content()), HttpUtil.isKeepAlive(request));
            admission.dispatch(ticket, () -> {
                if (ticket.isFinished()) return;
                ResponseData response;
                try {
                    response = handle(data);
                } catch (IllegalArgumentException badRequest) {
                    response = response(HttpResponseStatus.BAD_REQUEST);
                } catch (Throwable serverFailure) {
                    LOG.log(System.Logger.Level.ERROR, "master HTTP route failed", serverFailure);
                    response = response(HttpResponseStatus.INTERNAL_SERVER_ERROR);
                }
                ResponseData completed = response;
                boolean keepAlive = data.keepAlive();
                try {
                    context.executor().execute(() -> complete(context, accepted,
                            completed, keepAlive));
                } catch (RuntimeException | Error stopped) {
                    accepted.finish();
                    context.close();
                }
            }, context::close);
        } catch (RuntimeException | Error failure) {
            pending = null;
            accepted.finish();
            reject(context, HttpResponseStatus.SERVICE_UNAVAILABLE);
        }
    }

    private void reject(ChannelHandlerContext context, HttpResponseStatus status) {
        reject(context, status, false);
    }

    private void reject(ChannelHandlerContext context, HttpResponseStatus status, boolean keepAlive) {
        // A write may remain pending: stop both new reads and already-decoded messages
        // before submitting the response, without retaining a body ticket.
        terminal = !keepAlive;
        responsePending = true;
        context.channel().config().setAutoRead(false);
        try {
            closeTimeout = context.executor().schedule(() -> {
                context.close();
            }, 30, TimeUnit.SECONDS);
            if (terminal) {
                // MessageAggregator can call read() while autoRead is false and a
                // partial body exists. Removal releases that body and stops its reads.
                var aggregator = context.pipeline().get(HttpObjectAggregator.class);
                if (aggregator != null) context.pipeline().remove(aggregator);
            }
            write(context, response(status), keepAlive).addListener(future -> {
                cancelTimeout(closeTimeout);
                responsePending = false;
                if (future.isSuccess() && keepAlive && context.channel().isActive()) {
                    context.channel().config().setAutoRead(true);
                }
            });
        } catch (RuntimeException | Error stopped) {
            context.close();
        }
    }

    private static void cancelTimeout(ScheduledFuture<?> timeout) {
        try {
            if (timeout != null) timeout.cancel(false);
        } catch (RejectedExecutionException stopped) {
            // Netty may reject removal of a canceled timer during executor shutdown.
        }
    }

    static int maxHttpBodyBytes(MasterConfig config) {
        return (int) Math.min(MasterHttpAdmission.MAX_BODY_BYTES,
                (long) config.maxRecordingBytes() + 8192);
    }

    /** Own rejection before aggregation can emit an unbounded sequence of automatic responses. */
    ChannelInboundHandlerAdapter pipelineGuard() {
        int maxBodyBytes = maxHttpBodyBytes(config);
        return new ChannelInboundHandlerAdapter() {
            private int bodyBytes;
            private boolean readingRequest;

            @Override
            public void channelRead(ChannelHandlerContext context, Object message) {
                if (terminal) {
                    ReferenceCountUtil.release(message);
                } else if (!context.channel().isActive()
                        || (message instanceof HttpRequest && (pending != null || responsePending))) {
                    ReferenceCountUtil.release(message);
                    context.close();
                } else {
                    if (message instanceof HttpRequest request) {
                        readingRequest = true;
                        bodyBytes = 0;
                        // Match HTTP's applicability rule; HTTP/1.0 ignores Expect.
                        // Check every field so a supported first value cannot hide another.
                        if (request.protocolVersion().compareTo(HttpVersion.HTTP_1_1) >= 0) {
                            for (String expectation : request.headers().getAll(HttpHeaderNames.EXPECT)) {
                                if (!HttpHeaderValues.CONTINUE.toString().equalsIgnoreCase(expectation)) {
                                    rejectMessage(context, message, HttpResponseStatus.EXPECTATION_FAILED);
                                    return;
                                }
                            }
                        }
                        try {
                            if (HttpUtil.getContentLength(request, -1L) > maxBodyBytes) {
                                rejectMessage(context, message, HttpResponseStatus.REQUEST_ENTITY_TOO_LARGE);
                                return;
                            }
                        } catch (NumberFormatException malformedLength) {
                            rejectMessage(context, message, HttpResponseStatus.BAD_REQUEST);
                            return;
                        }
                    }
                    if (message instanceof HttpContent content) {
                        int bytes = content.content().readableBytes();
                        if (bytes > maxBodyBytes - bodyBytes) {
                            rejectMessage(context, message, HttpResponseStatus.REQUEST_ENTITY_TOO_LARGE);
                            return;
                        }
                        bodyBytes += bytes;
                        if (message instanceof LastHttpContent) {
                            readingRequest = false;
                            bodyBytes = 0;
                        }
                    }
                    context.fireChannelRead(message);
                }
            }

            private void rejectMessage(ChannelHandlerContext context, Object message, HttpResponseStatus status) {
                ReferenceCountUtil.release(message);
                reject(context, status);
            }

            @Override
            public void handlerRemoved(ChannelHandlerContext context) {
                if (readingRequest || terminal || responsePending || pending != null) context.close();
            }
        };
    }

    private void complete(ChannelHandlerContext context, Pending accepted,
                          ResponseData response, boolean keepAlive) {
        if (pending != accepted || !context.channel().isActive()) {
            accepted.finish();
            return;
        }
        write(context, response, keepAlive).addListener(future -> {
            accepted.finish();
            if (pending == accepted) {
                pending = null;
                if (future.isSuccess() && keepAlive && context.channel().isActive()) {
                    context.channel().config().setAutoRead(true);
                } else {
                    context.close();
                }
            }
        });
    }

    @Override
    public void channelInactive(ChannelHandlerContext context) throws Exception {
        cancelTimeout(closeTimeout);
        if (pending != null) {
            pending.finish();
            pending = null;
        }
        super.channelInactive(context);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {
        context.close();
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext context) {
        cancelTimeout(closeTimeout);
        if (terminal || responsePending) context.close();
        if (pending != null) {
            pending.finish();
            pending = null;
            context.close();
        }
    }

    private ResponseData handle(RequestData request) {
        if (request.method().equals(HttpMethod.PUT)
                && request.path().startsWith("/recordings/")) {
            return putRecording(request);
        }
        if (request.method().equals(HttpMethod.POST)
                && request.path().equals("/verifier/register")) {
            return register(request);
        }
        Optional<VerifierRegistry.Worker> worker = authenticateWorker(request);
        if (request.path().startsWith("/verifier")
                || request.method().equals(HttpMethod.GET)) {
            if (worker.isEmpty()) {
                return response(HttpResponseStatus.UNAUTHORIZED);
            }
        }
        if (request.method().equals(HttpMethod.POST)
                && request.path().equals("/verifier/heartbeat")) {
            // authenticateWorker above refreshed this worker without leasing another job.
            return response(HttpResponseStatus.NO_CONTENT);
        }
        if (request.method().equals(HttpMethod.GET)
                && request.path().equals("/verifier/jobs")) {
            return jobs.lease(worker.orElseThrow().workerId(),
                            worker.orElseThrow().fingerprints())
                    .map(job -> json(HttpResponseStatus.OK, job))
                    .orElseGet(() -> response(HttpResponseStatus.NO_CONTENT));
        }
        if (request.method().equals(HttpMethod.GET)
                && request.path().startsWith("/recordings/")) {
            String hash = recordingHash(request.path());
            if (!jobs.holdsLease(worker.orElseThrow().workerId(), hash)) {
                // Workers handle identifiable attempts: a worker reads only the recording of
                // a job it currently leases, never retained recordings by hash.
                return response(HttpResponseStatus.FORBIDDEN);
            }
            Optional<byte[]> recording = blobs.get(hash);
            if (recording.isEmpty()) {
                return response(HttpResponseStatus.NOT_FOUND);
            }
            String actual = HexFormat.of().formatHex(sha256(recording.orElseThrow()));
            if (!actual.equals(hash)) {
                // These bytes came back from master-owned storage, after the upload
                // boundary had already validated the player's body. Never turn a
                // storage-integrity failure into verifier evidence against the player.
                LOG.log(System.Logger.Level.ERROR,
                        "recording storage integrity failure for hash " + hash);
                return response(HttpResponseStatus.SERVICE_UNAVAILABLE);
            }
            return new ResponseData(HttpResponseStatus.OK,
                    "application/octet-stream", recording.orElseThrow());
        }
        if (request.method().equals(HttpMethod.POST)
                && request.path().equals("/verifier/verdicts")) {
            return postVerdict(request, worker.orElseThrow());
        }
        return response(HttpResponseStatus.NOT_FOUND);
    }

    private ResponseData putRecording(RequestData request) {
        String token = bearer(request.authorization());
        Optional<String> identity = token == null
                ? Optional.empty() : sessionIdentity.apply(token);
        if (identity.isEmpty()) {
            return response(HttpResponseStatus.UNAUTHORIZED);
        }
        if (request.body().length > config.maxRecordingBytes()) {
            return response(HttpResponseStatus.REQUEST_ENTITY_TOO_LARGE);
        }
        String hash = recordingHash(request.path());
        String actual = HexFormat.of().formatHex(sha256(request.body()));
        if (!actual.equals(hash)) {
            return response(HttpResponseStatus.BAD_REQUEST);
        }
        if (!jobs.awaitsUpload(hash, identity.orElseThrow())) {
            return response(HttpResponseStatus.CONFLICT);
        }
        long now = clock.getAsLong();
        lastUploadByIdentity.entrySet().removeIf(entry ->
                now - entry.getValue() >= config.recordingUploadMinIntervalMillis());
        Long lastUpload = lastUploadByIdentity.get(identity.orElseThrow());
        if (lastUpload != null
                && now - lastUpload < config.recordingUploadMinIntervalMillis()) {
            return response(HttpResponseStatus.TOO_MANY_REQUESTS);
        }
        if (!blobs.putIfWithinLimit(hash, request.body(),
                config.maxRecordingStorageBytes())) {
            return response(HttpResponseStatus.INSUFFICIENT_STORAGE);
        }
        jobs.onRecordingUploaded(hash, identity.orElseThrow());
        lastUploadByIdentity.put(identity.orElseThrow(), now);
        return response(HttpResponseStatus.NO_CONTENT);
    }

    private ResponseData register(RequestData request) {
        String registrationToken = config.verifierRegistrationToken();
        if (registrationToken == null || registrationToken.isBlank()) {
            return response(HttpResponseStatus.NOT_FOUND);
        }
        if (!registrationToken.equals(bearer(request.authorization()))) {
            return response(HttpResponseStatus.UNAUTHORIZED);
        }
        final byte[] publicKey;
        final Set<String> fingerprints;
        final long issuedAtMillis;
        final byte[] proof;
        try {
            RegisterRequest registration = JSON.readValue(request.body(), RegisterRequest.class);
            publicKey = Base64.getDecoder().decode(registration.pubKeyBase64());
            fingerprints = registration.fingerprints() == null ? Set.of()
                    : Set.copyOf(registration.fingerprints());
            issuedAtMillis = registration.issuedAtMillis() == null ? Long.MIN_VALUE
                    : registration.issuedAtMillis();
            proof = registration.proofBase64() == null ? new byte[0]
                    : Base64.getDecoder().decode(registration.proofBase64());
        } catch (Exception invalid) {
            return response(HttpResponseStatus.BAD_REQUEST);
        }
        if (!VerifierRegistrationProof.verify(publicKey, fingerprints, issuedAtMillis, proof,
                clock.getAsLong())) {
            // No proof of the private key, a replayed proof or a skewed worker clock.
            return response(HttpResponseStatus.UNAUTHORIZED);
        }
        try {
            VerifierRegistry.Worker worker = verifiers.register(publicKey, fingerprints);
            return json(HttpResponseStatus.OK,
                    new RegisterResponse(worker.workerId(), worker.workerToken()));
        } catch (VerifierRegistry.NotEnrolledException notEnrolled) {
            return response(HttpResponseStatus.FORBIDDEN);
        }
    }

    private ResponseData postVerdict(RequestData request,
                                     VerifierRegistry.Worker worker) {
        try {
            VerdictRequest verdict = JSON.readValue(request.body(), VerdictRequest.class);
            if (verdict == null || verdict.signatureBase64() == null
                    || !VerdictCodec.isWorkerResult(verdict.result())) {
                return response(HttpResponseStatus.BAD_REQUEST);
            }
            VerificationJobQueue.Job job = jobs.find(verdict.jobId()).orElse(null);
            if (job == null) {
                return response(HttpResponseStatus.CONFLICT);
            }
            byte[] signature = Base64.getDecoder().decode(verdict.signatureBase64());
            if (!PlayerIdentity.verify(worker.publicKeyEncoded(),
                    VerdictCodec.canonicalBytes(job.jobId(), job.attemptRef(),
                            job.inputRecordingHashHex(), verdict.result()), signature)) {
                return response(HttpResponseStatus.BAD_REQUEST);
            }
            var record = new IdentityStore.VerdictRecord(job.identityFingerprint(), job.attemptRef(),
                    job.inputRecordingHashHex(), verdict.result(), verdict.signatureBase64(), clock.getAsLong());
            try {
                if (jobs.complete(job.jobId(), worker.workerId(), () -> consequences.record(record, job)).isEmpty()) {
                    return response(HttpResponseStatus.CONFLICT);
                }
            } catch (IllegalStateException unavailable) {
                LOG.log(System.Logger.Level.ERROR, "Could not store verifier verdict", unavailable);
                return response(HttpResponseStatus.SERVICE_UNAVAILABLE);
            }
            // The insert is durable. Further failures must not allow a duplicate verdict.
            verdictRouter.accept(job, consequences.afterRecording(record, worker.workerId(), job));
            return response(HttpResponseStatus.NO_CONTENT);
        } catch (java.io.IOException | IllegalArgumentException invalid) {
            return response(HttpResponseStatus.BAD_REQUEST);
        }
    }

    private Optional<VerifierRegistry.Worker> authenticateWorker(RequestData request) {
        String token = bearer(request.authorization());
        if (request.workerId() == null || token == null) {
            return Optional.empty();
        }
        return verifiers.authenticate(request.workerId(), token);
    }

    private static String recordingHash(String path) {
        String prefix = "/recordings/";
        if (!path.startsWith(prefix) || path.length() != prefix.length() + 64) {
            throw new IllegalArgumentException("invalid recording path");
        }
        return path.substring(prefix.length());
    }

    private static String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring("Bearer ".length()) : null;
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (Exception impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static ResponseData json(HttpResponseStatus status, Object value) {
        try {
            return new ResponseData(status, "application/json",
                    JSON.writeValueAsBytes(value));
        } catch (Exception failure) {
            throw new IllegalStateException("unable to encode JSON", failure);
        }
    }

    private static ResponseData response(HttpResponseStatus status) {
        return new ResponseData(status, "text/plain; charset=utf-8", new byte[0]);
    }

    private static ChannelFuture write(ChannelHandlerContext context, ResponseData response,
                              boolean keepAlive) {
        var message = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1,
                response.status(), Unpooled.wrappedBuffer(response.body()));
        message.headers().set(HttpHeaderNames.CONTENT_LENGTH, response.body().length);
        message.headers().set(HttpHeaderNames.CONTENT_TYPE, response.contentType());
        if (keepAlive) {
            message.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.KEEP_ALIVE);
        } else {
            message.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);
        }
        return context.writeAndFlush(message).addListener(future -> {
            if (!future.isSuccess()) {
                LOG.log(System.Logger.Level.ERROR, "master HTTP response write failed", future.cause());
            }
            if (!keepAlive || !future.isSuccess()) context.close();
        });
    }
}
