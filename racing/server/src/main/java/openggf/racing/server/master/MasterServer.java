package openggf.racing.server.master;

import com.openggf.net.protocol.ControlMessage;

import com.openggf.net.host.ConnectionHygiene;
import openggf.racing.server.master.BundledProfileSource;
import openggf.timeattack.TimeAttackTrackCatalog;
import com.openggf.net.identity.PlayerIdentity;
import com.openggf.net.protocol.Protocol;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.WebSocketFrameAggregator;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.flow.FlowControlHandler;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.timeout.IdleStateHandler;
import io.netty.util.concurrent.EventExecutor;
import io.netty.util.concurrent.Future;
import io.netty.util.concurrent.GlobalEventExecutor;
import io.netty.util.concurrent.ScheduledFuture;

import java.io.File;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Standalone TLS master/browser server with master-owned relay rooms. */
public final class MasterServer implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(MasterServer.class.getName());
    private static final int MAX_CONNECTIONS_PER_IP = 4;

    private final MasterConfig config;
    private final Path dataDir;
    private final NioEventLoopGroup brokerGroup;
    private final NioEventLoopGroup relayGroup;
    private final Channel serverChannel;
    private final ChannelGroup clientChannels;
    private final List<ScheduledFuture<?>> scheduledTasks;
    private final SqliteIdentityStore store;
    private final TrustLadder ladder;
    private final SessionRegistry registry;
    private final GuestTunnelRouter tunnels;
    private final RelayRoomManager relays;
    private final RoomBroker broker;
    private final RecordingBlobStore recordingBlobs;
    private final VerifierRegistry verifiers;
    private final VerificationJobQueue verificationJobs;
    private final VerdictConsequences verdictConsequences;
    private final RacingStatsFile statsFile;
    private final AtomicBoolean closed = new AtomicBoolean();
    private AdminEndpoint admin;
    private OfficialRoomDirector officialRooms;

    private MasterServer(MasterConfig config, Path dataDir,
                         NioEventLoopGroup brokerGroup, NioEventLoopGroup relayGroup,
                         Channel serverChannel, ChannelGroup clientChannels,
                         List<ScheduledFuture<?>> scheduledTasks,
                         SqliteIdentityStore store,
                         TrustLadder ladder, SessionRegistry registry,
                         GuestTunnelRouter tunnels, RelayRoomManager relays,
                         RoomBroker broker, RecordingBlobStore recordingBlobs,
                         VerifierRegistry verifiers,
                         VerificationJobQueue verificationJobs,
                         VerdictConsequences verdictConsequences, RacingStatsFile statsFile) {
        this.config = config;
        this.dataDir = dataDir;
        this.brokerGroup = brokerGroup;
        this.relayGroup = relayGroup;
        this.serverChannel = serverChannel;
        this.clientChannels = clientChannels;
        this.scheduledTasks = scheduledTasks;
        this.store = store;
        this.ladder = ladder;
        this.registry = registry;
        this.tunnels = tunnels;
        this.relays = relays;
        this.broker = broker;
        this.recordingBlobs = recordingBlobs;
        this.verifiers = verifiers;
        this.verificationJobs = verificationJobs;
        this.verdictConsequences = verdictConsequences;
        this.statsFile = statsFile;
    }

    // Netty cancels all future invocations if a periodic task throws.
    static Runnable recurring(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (RuntimeException failure) {
                LOG.log(System.Logger.Level.ERROR, "Master maintenance failed. Will retry on the next tick.", failure);
            }
        };
    }

    public static MasterServer start(MasterConfig config, Path dataDir) throws Exception {
        return start(config, dataDir, System::currentTimeMillis);
    }

    static MasterServer start(MasterConfig config, Path dataDir,
                              java.util.function.LongSupplier clock) throws Exception {
        Files.createDirectories(dataDir);
        NioEventLoopGroup brokerGroup = new NioEventLoopGroup(1);
        NioEventLoopGroup relayGroup = new NioEventLoopGroup(
                Math.max(1, Runtime.getRuntime().availableProcessors()));
        SqliteIdentityStore store = null;
        Channel channel = null;
        ChannelGroup clientChannels = new DefaultChannelGroup(GlobalEventExecutor.INSTANCE);
        try {
            store = new SqliteIdentityStore(dataDir.resolve(config.dbPath()));
            NewIdentityCache cache = new NewIdentityCache(config.newIdentityCacheSize(),
                    config.newIdentityCacheTtlMinutes() * 60_000L, clock);
            TrustLadder ladder = new TrustLadder(store, cache, config.thresholds(), clock);
            SessionRegistry registry = new SessionRegistry(clock, config);
            GuestTunnelRouter tunnels = new GuestTunnelRouter();
            List<Executor> roomLoops = new ArrayList<>();
            for (EventExecutor eventExecutor : relayGroup) {
                roomLoops.add(eventExecutor);
            }
            Executor brokerLoop = brokerGroup.next();
            PlayerIdentity masterIdentity = PlayerIdentity.loadOrCreate(
                    dataDir.resolve("master-identity"));
            BundledProfileSource profiles = new BundledProfileSource();
            requireOfficialTrackProfiles(config, profiles);
            RecordingBlobStore recordingBlobs = new RecordingBlobStore(
                    dataDir.resolve("recordings"));
            SqliteIdentityStore identities = store;
            // Only operator-enrolled keys register as workers; see enrollVerifier.
            VerifierRegistry verifiers = new VerifierRegistry(clock,
                    config.verifierStaleSeconds() * 1000L,
                    workerId -> identities.activeVerifierEnrollment(workerId).isPresent());
            VerificationJobQueue verificationJobs = new VerificationJobQueue(clock,
                    config.verifierLeaseSeconds() * 1000L);
            ModerationQueue moderation = new ModerationQueue(store, ladder, clock,
                    ModerationQueue.Policy.of(config));
            VerdictConsequences verdictConsequences = new VerdictConsequences(store, moderation);
            RelayRoomManager relays = new RelayRoomManager(masterIdentity, ladder,
                    profiles, roomLoops, brokerLoop, clock,
                    registry::heartbeat,
                    new RelayRoomManager.TrackUpdateSink() {
                        @Override public void accept(String roomId, String owner, int zone, int act) {
                            registry.updateTrack(roomId, owner, zone, act);
                        }
                        @Override public void accept(String roomId, String owner, ControlMessage.RoomDescriptor descriptor) {
                            registry.updateTrack(roomId, owner, descriptor.zone(), descriptor.act(), descriptor.trackKind(), descriptor.mode());
                        }
                    },
                    config, verificationJobs, verdictConsequences, verifiers,
                    registry::updateChatMode);
            RoomBroker broker = new RoomBroker(masterIdentity, config, registry, store,
                    ladder, cache, clock, relays, tunnels,
                    key -> ("ARENA".equals(com.openggf.net.protocol.TrackKey.parse(key).kind()) || TimeAttackTrackCatalog.isEligibleKey(key)) && profileExists(profiles, key),
                    verifiers, brokerLoop);
            RacingStatsFile statsFile = new RacingStatsFile(dataDir, clock);
            relays.observeStats(statsFile.stats());
            broker.observeStats(statsFile.stats());
            tunnels.setAccessAdmission(broker::allowRoomText);
            ConnectionHygiene.ConnectionCounter counter =
                    new ConnectionHygiene.ConnectionCounter(MAX_CONNECTIONS_PER_IP);
            SslContext ssl = sslContext(config);
            Map<String, Long> lastUploadByIdentity = new HashMap<>();
            MasterHttpAdmission httpAdmission = new MasterHttpAdmission(brokerLoop);
            channel = new ServerBootstrap().group(brokerGroup, relayGroup)
                    .channel(NioServerSocketChannel.class)
                    .childHandler(new ChannelInitializer<SocketChannel>() {
                        @Override
                        protected void initChannel(SocketChannel socket) {
                            clientChannels.add(socket);
                            ChannelPipeline pipeline = socket.pipeline();
                            if (ssl != null) {
                                pipeline.addLast(ssl.newHandler(socket.alloc()));
                            }
                            pipeline.addLast(new HttpServerCodec());
                            MasterHttpRoutes routes = new MasterHttpRoutes(config,
                                    broker::fingerprintForSessionToken, recordingBlobs,
                                    verifiers, verificationJobs, verdictConsequences,
                                    clock, brokerLoop, (job, pass) ->
                                            routeVerdict(broker, relays, job, pass),
                                    lastUploadByIdentity, httpAdmission);
                            pipeline.addLast(routes.pipelineGuard());
                            pipeline.addLast(new HttpObjectAggregator(
                                    MasterHttpRoutes.maxHttpBodyBytes(config)));
                            pipeline.addLast(routes);
                            pipeline.addLast(new WebSocketServerProtocolHandler(
                                    "/master", null, true,
                                    Protocol.MAX_MASTER_FRAME_BYTES));
                            pipeline.addLast(new WebSocketFrameAggregator(
                                    Protocol.MAX_MASTER_FRAME_BYTES));
                            pipeline.addLast(new IdleStateHandler(60, 0, 0));
                            pipeline.addLast(new FlowControlHandler());
                            pipeline.addLast(new MasterChannelHandler(broker, relays,
                                    tunnels, brokerLoop, counter));
                        }
                    }).bind(config.port()).syncUninterruptibly().channel();
            List<ScheduledFuture<?>> scheduledTasks = new ArrayList<>();
            scheduledTasks.add(brokerGroup.next().scheduleAtFixedRate(recurring(broker::tick),
                    1, 1, TimeUnit.SECONDS));
            long[] nextRelayTick = {System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(50)};
            scheduledTasks.add(brokerGroup.next().scheduleAtFixedRate(recurring(() -> {
                RelayTimingEvents.dispatch(nextRelayTick[0]);
                nextRelayTick[0] += TimeUnit.MILLISECONDS.toNanos(50);
                relays.tickAll();
            }),
                    50, 50, TimeUnit.MILLISECONDS));
            scheduledTasks.add(brokerGroup.next().scheduleAtFixedRate(recurring(() -> {
                relays.voidExpiredUploads();
                verificationJobs.requeueExpiredLeases();
                relays.voidStalledVerificationJobs();
                verifiers.expireStale();
            }), 1, 1, TimeUnit.SECONDS));
            scheduledTasks.add(brokerGroup.next().scheduleAtFixedRate(recurring(() -> {
                long now = clock.getAsLong();
                long cutoffMillis = now - TimeUnit.DAYS.toMillis(config.recordingRetentionDays());
                collectRecordings(config, identities, recordingBlobs, now);
                verificationJobs.pruneTerminalBefore(cutoffMillis);
            }), 1, 1, TimeUnit.HOURS));
            OfficialRoomDirector director = new OfficialRoomDirector(config.officialRooms(),
                    registry, relays, masterIdentity.fingerprint(), config.chatModeLimit(),
                    brokerLoop, clock);
            scheduledTasks.add(brokerGroup.next().scheduleAtFixedRate(recurring(director::tick),
                    1, 1, TimeUnit.SECONDS));
            brokerLoop.execute(director::openAll);
            awaitOfficialRooms(brokerGroup, director);
            MasterServer server = new MasterServer(config, dataDir, brokerGroup,
                    relayGroup, channel, clientChannels, List.copyOf(scheduledTasks),
                    store, ladder, registry, tunnels, relays, broker,
                    recordingBlobs, verifiers, verificationJobs, verdictConsequences, statsFile);
            server.officialRooms = director;
            server.admin = AdminEndpoint.start(config, server, dataDir);
            statsFile.start();
            return server;
        } catch (Throwable failure) {
            if (channel != null) {
                channel.close().syncUninterruptibly();
            }
            clientChannels.close().syncUninterruptibly();
            if (store != null) {
                store.close();
            }
            relayGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
            brokerGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
            throw failure;
        }
    }

    /**
     * After a worker's verdict is recorded: a failure that soft-banned the identity takes it
     * out of its rooms (a ban, if an operator issued one meanwhile, disconnects it), and the
     * verdict reaches the room. Runs on the broker loop.
     */
    private static void routeVerdict(RoomBroker broker, RelayRoomManager relays,
                                     VerificationJobQueue.Job job, boolean pass) {
        if (!pass) {
            broker.revokeSanctioned(job.identityFingerprint());
            broker.enforceSoftBan(job.identityFingerprint());
        }
        relays.onVerdict(job, pass);
    }

    /** Start-up waits until every configured official room is listed. */
    private static final long OFFICIAL_ROOM_OPEN_TIMEOUT_MILLIS = 10_000;

    private static void awaitOfficialRooms(NioEventLoopGroup brokerGroup,
                                           OfficialRoomDirector director) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(OFFICIAL_ROOM_OPEN_TIMEOUT_MILLIS);
        while (!brokerGroup.next().submit(director::allOpen).get()) {
            if (System.nanoTime() - deadline > 0) {
                List<OfficialRoomDirector.Status> status = brokerGroup.next().submit(director::status).get();
                throw new IllegalStateException("official rooms did not open: " + status.stream()
                        .filter(room -> !room.open()).map(room -> room.id() + " ("
                                + (room.lastProblem() == null ? "still opening" : room.lastProblem()) + ")")
                        .toList());
            }
            Thread.sleep(20);
        }
    }

    /** Every official track needs the bounds the master checks a relay round against. */
    private static void requireOfficialTrackProfiles(MasterConfig config, BundledProfileSource profiles) {
        for (OfficialRoomConfig room : config.officialRooms()) {
            for (String track : room.tracks()) {
                if (!profileExists(profiles, track)) {
                    throw new IllegalArgumentException("official room " + room.id() + ": track "
                            + track + " has no track validation profile on this master");
                }
            }
        }
    }

    public int port() {
        return ((InetSocketAddress) serverChannel.localAddress()).getPort();
    }

    public int adminPort() {
        return admin.port();
    }

    public void execute(Runnable task) {
        if (closed.get()) {
            throw new IllegalStateException("master server is closed");
        }
        brokerGroup.next().execute(task);
    }

    public RoomBroker broker() { return broker; }
    public RelayRoomManager relays() { return relays; }
    /** The official-room supervisor; use it on the broker loop ({@link #execute}). */
    OfficialRoomDirector officialRooms() { return officialRooms; }
    RacingStats.Report stats() { return statsFile.report(); }
    public VerifierRegistry verifiers() { return verifiers; }
    public VerificationJobQueue verificationJobs() { return verificationJobs; }
    public RecordingBlobStore recordingBlobs() { return recordingBlobs; }

    public void sanction(IdentityStore.SanctionRecord sanction) {
        ladder.sanction(sanction);
        broker.revokeSanctioned(sanction.fingerprint());
    }

    /** Operator host admission; invoked on the broker loop by the admin endpoint. */
    void admitHost(String fingerprint, String approvedBy, String identityCheck, String reason) {
        ladder.admitHost(fingerprint, approvedBy, identityCheck, reason);
    }

    /** Why a host admission would be refused now, or null; invoked on the broker loop. */
    String hostAdmissionProblem(String fingerprint) {
        return ladder.hostAdmissionProblem(fingerprint);
    }

    /** Withdraws an operator host admission; invoked on the broker loop. */
    boolean withdrawHostAdmission(String fingerprint, String withdrawnBy, String reason) {
        return ladder.withdrawHostAdmission(fingerprint, withdrawnBy, reason);
    }

    /** Every recorded host admission, active and withdrawn; invoked on the broker loop. */
    List<IdentityStore.HostAdmissionRecord> hostAdmissions() {
        return store.hostAdmissions();
    }

    /**
     * Operator enrollment of one verifier key; invoked on the broker loop by the admin
     * endpoint. Returns false when the key is already enrolled.
     */
    boolean enrollVerifier(String workerId, String enrolledBy, String operatedBy, String reason) {
        return store.addVerifierEnrollment(new IdentityStore.VerifierEnrollmentRecord(workerId,
                enrolledBy, operatedBy, reason, System.currentTimeMillis(), 0, null, null));
    }

    /**
     * Revokes a verifier key, invoked on the broker loop. Its token stops working at once and
     * its leased jobs return to the queue for another worker. Returns the number of released
     * leases, or -1 when the key had no active enrollment.
     */
    int revokeVerifier(String workerId, String revokedBy, String reason) {
        if (!store.revokeVerifierEnrollment(workerId, revokedBy, reason,
                System.currentTimeMillis())) {
            return -1;
        }
        verifiers.revoke(workerId);
        return verificationJobs.releaseLeasesOf(workerId);
    }

    /** Every recorded verifier enrollment, active and revoked; invoked on the broker loop. */
    List<IdentityStore.VerifierEnrollmentRecord> verifierEnrollments() {
        return store.verifierEnrollments();
    }

    static void collectRecordings(MasterConfig config, SqliteIdentityStore identities,
                                  RecordingBlobStore blobs, long now) {
        var retained = config.moderationReplayDays() == 0 ? java.util.Set.<String>of()
                : identities.retainedRecordings(now - TimeUnit.DAYS.toMillis(config.moderationReplayDays()));
        blobs.deleteOlderThan(now - TimeUnit.DAYS.toMillis(config.recordingRetentionDays()), retained);
    }

    long moderationTime() {
        return verdictConsequences.moderation().nowMillis();
    }

    List<IdentityStore.BanRecord> bans(String fingerprint, boolean history, long now) {
        return store.bans(fingerprint, history, now);
    }

    List<IdentityStore.IdentityRecord> lookupPlayers(String displayName) {
        return store.lookup(displayName);
    }

    /** Checks one item before auditing a decision on the broker loop. */
    Optional<IdentityStore.ModerationItemRecord> moderationItem(long id) {
        return store.moderationItem(id);
    }

    VerificationJobQueue.Job moderationClaim(long id) {
        return store.moderationClaim(id);
    }

    /** Matching open and decided items, read on the broker loop. */
    List<IdentityStore.ModerationItemRecord> moderationItems(String fingerprint, String workerId) {
        return store.moderationItems(fingerprint, workerId);
    }

    /** Active and lifted bans belong to identities, regardless of the reporting worker. */
    List<IdentityStore.SoftBanRecord> softBans(String fingerprint) {
        return store.softBans(fingerprint);
    }

    /** Whether the identity is soft-banned now; invoked on the broker loop. */
    boolean isSoftBanned(String fingerprint) {
        return ladder.isSoftBanned(fingerprint);
    }

    /**
     * A moderator's decision on one item, invoked on the broker loop. A confirmation bans the
     * identity and disconnects it.
     */
    ModerationQueue.Decision decideModeration(long itemId, ModerationQueue.Outcome outcome,
                                              String decidedBy, String reason) {
        ModerationQueue.Decision decision = verdictConsequences.moderation()
                .decide(itemId, outcome, decidedBy, reason);
        if (outcome == ModerationQueue.Outcome.CONFIRM) {
            broker.revokeSanctioned(decision.item().fingerprint());
        }
        return decision;
    }

    /** Lifts an identity's active bans and restores its tier; invoked on the broker loop. */
    TrustLadder.BanLift liftBan(String fingerprint, String liftedBy, String reason) {
        return verdictConsequences.moderation().liftBan(fingerprint, liftedBy, reason);
    }

    /** Whether the identity has an active BAN; invoked on the broker loop. */
    boolean hasActiveBan(String fingerprint) {
        return ladder.hasActiveBan(fingerprint);
    }

    /** The identity's tier now; invoked on the broker loop. */
    TrustLadder.Tier tierOf(String fingerprint) {
        return ladder.tierOf(fingerprint);
    }

    /**
     * Test-only: records a worker's failed verdict on {@code job} exactly as the verdict route
     * does, then routes it; invoked on the broker loop.
     */
    public void failCheckForTest(VerificationJobQueue.Job job, String workerId) {
        boolean pass = verdictConsequences.apply(new IdentityStore.VerdictRecord(
                job.identityFingerprint(), job.attemptRef(), job.inputRecordingHashHex(),
                com.openggf.net.protocol.VerdictCodec.RESULT_FAIL_DIVERGENT, "test-signature",
                System.currentTimeMillis()), workerId, job);
        routeVerdict(broker, relays, job, pass);
    }

    /** Test-only deterministic promotion, invoked on the broker loop. */
    public void establishForTest(String fingerprint) {
        long now = System.currentTimeMillis();
        long firstSeen = now - config.thresholds().establishedAgeMillis() - 1;
        store.establishForTest(fingerprint, firstSeen, now,
                config.thresholds().establishedCleanRounds());
        ladder.tierOf(fingerprint);
    }

    /** Test-only deterministic TRUSTED promotion, invoked on the broker loop. */
    public void trustForTest(String fingerprint) {
        long now = System.currentTimeMillis();
        long firstSeen = now - config.thresholds().trustedAgeMillis() - 1;
        store.establishForTest(fingerprint, firstSeen, now,
                config.thresholds().trustedCleanRounds());
        ladder.tierOf(fingerprint);
    }

    /** Test-only: the identity's recorded clean rounds; invoked on the broker loop. */
    public int cleanRoundsForTest(String fingerprint) {
        return store.find(fingerprint).map(IdentityStore.IdentityRecord::cleanRounds).orElse(0);
    }

    public List<IdentityStore.VerdictRecord> verdictsForTest(String fingerprint) {
        return store.verdictsFor(fingerprint);
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        statsFile.stats().stopping();
        if (admin != null) {
            admin.close();
        }
        scheduledTasks.forEach(task -> task.cancel(false));
        if (officialRooms != null) brokerGroup.next().execute(officialRooms::close);
        serverChannel.close().syncUninterruptibly();
        clientChannels.close().syncUninterruptibly();
        drain(brokerGroup);
        relays.close();
        drain(relayGroup);
        drain(brokerGroup);
        relayGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        brokerGroup.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        statsFile.close();
        store.close();
    }

    private static void drain(NioEventLoopGroup group) {
        List<Future<?>> barriers = new ArrayList<>();
        for (EventExecutor executor : group) {
            barriers.add(executor.submit(() -> { }));
        }
        barriers.forEach(Future::syncUninterruptibly);
    }

    private static SslContext sslContext(MasterConfig config) throws Exception {
        if (config.plaintextForTest()) {
            LOG.log(System.Logger.Level.WARNING,
                    "MASTER RUNNING WITHOUT TLS - test mode only");
            return null;
        }
        if (config.tlsCertPath() == null || config.tlsKeyPath() == null) {
            throw new IllegalArgumentException("TLS certificate and key are required");
        }
        return SslContextBuilder.forServer(new File(config.tlsCertPath()),
                new File(config.tlsKeyPath())).build();
    }

    private static boolean profileExists(BundledProfileSource profiles, String key) {
        try { return profiles.profileFor(com.openggf.net.protocol.TrackKey.parse(key)).isPresent(); }
        catch (IllegalArgumentException invalid) { return false; }
    }
}
