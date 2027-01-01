package openggf.timeattack.mp;

import com.openggf.audio.GameSound;
import com.openggf.mods.run.RunHandle;
import com.openggf.net.ghost.GhostFrame;
import openggf.timeattack.AttemptInputRecording;
import openggf.timeattack.GhostStore;
import openggf.timeattack.TimeAttackRuntime;
import com.openggf.net.client.ClientRaceSession;
import com.openggf.net.client.GhostStreamPublisher;
import com.openggf.net.client.LobbyPosePublisher;
import com.openggf.net.client.RaceClient;
import com.openggf.net.client.RemoteGhostRegistry;
import com.openggf.net.hub.HostRoundEngine;
import com.openggf.net.identity.DisplayNames;
import com.openggf.net.identity.PlayerAppearance;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.ReadyRules;
import com.openggf.net.protocol.ChatMode;
import com.openggf.net.protocol.QuickChatPhrase;
import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.GhostPose;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.net.protocol.GhostPackets;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.ui.LevelOverlayCanvas;

import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.net.URI;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Bridges a room connection to one attached time-attack runtime per round. */
public final class MultiplayerRaceCoordinator implements TimeAttackRuntime.AttemptListener,
        TimeAttackRuntime.FrameCompanion {
    private final Logger LOGGER = Logger.getLogger(
            MultiplayerRaceCoordinator.class.getName());
    private static final long PING_INTERVAL_MILLIS = 500;
    private static final long STANDINGS_PAGE_INTERVAL_MILLIS = 2000;
    private static final int STANDINGS_PAGE_SIZE = 10;
    private static final int AROUND_YOU_ROWS = 5;

    private final RaceTransport transport;
    private final ClientRaceSession session;
    private final RemoteGhostRegistry registry = new RemoteGhostRegistry();
    /** Frames a player's progress marker keeps flashing after their hurt state ends. */
    private static final int HURT_FLASH_FRAMES = 45;
    private final java.util.Map<Integer, Integer> hurtFlash = new java.util.HashMap<>();
    private int hudTick;
    /** Lobby presence: other players in the lobby level between rounds. */
    private final RemoteGhostRegistry lobbyRegistry = new RemoteGhostRegistry();
    private LobbyPosePublisher lobbyPublisher;
    private List<GhostPose> lobbyGhosts = List.of();
    private final LongSupplier clockMillis;
    private final AttemptRecordingVault recordingVault;
    private final RecordingUploader recordingUploader;
    /** The admitted master endpoint (upload origin), or null when the room has no master. */
    private final URI masterEndpoint;
    private final GhostStore ghostStore;

    private TimeAttackRuntime runtime;
    private final RemoteGhostVisibility ghostVisibility = new RemoteGhostVisibility();
    private boolean viewportSupported;
    private GhostPackets.Viewport lastViewport;
    private int viewportCooldown;
    private GhostStreamPublisher publisher;
    private boolean publisherActive;
    private int pendingAttemptOrdinal = -1;
    private List<GhostPose> remoteGhosts = List.of();
    private boolean connectionLost;
    /** The reason the room's connection closed with (a room that closed on purpose), or null. */
    private String closeReason;
    private boolean terminal;
    private long lastPingAtMillis = Long.MIN_VALUE;
    private long lastStandingsPageRequestAt = Long.MIN_VALUE;
    private int localRank = -1;
    private List<ControlMessage.StandingsRow> topStandings = List.of();
    private List<ControlMessage.StandingsRow> aroundYouStandings = List.of();
    private int roundsStarted;
    /** {@link #roundsStarted} when the runtime was attached: the round its run belongs to. */
    private int attachedRound;
    /**
     * The host has closed the latest round ({@code RoundEnd}, a vote offer or a vote result).
     * Unlike {@link ClientRaceSession#phase()}, this never comes from the estimated hub clock.
     */
    private boolean latestRoundClosed;
    private long cutoffEndsAtHubMillis;
    private boolean levelLoaded;
    private int competitionFieldSize;
    private final java.util.Map<Integer, GhostFrame> latestGhostFrames = new java.util.HashMap<>();
    private List<ControlMessage.StandingsRow> finalPlacements = List.of();
    private boolean leaveRequested;
    /**
     * The last admitted frame has not executed a step yet. A finished arena keeps its final native
     * frame and takes no more steps, while the rest of the room is still racing.
     */
    private boolean stepPending;
    private boolean showMinimap = true;
    private final QuickChatChooser quickChat = new QuickChatChooser();
    private boolean chatKeyConsumed;
    private java.util.function.BooleanSupplier censorChat = () -> true;
    private java.util.function.BooleanSupplier disableChat = () -> false;
    private com.openggf.mods.ModMessages messages;

    public void setMessages(com.openggf.mods.ModMessages messages) {
        this.messages = messages;
        session.setQuickChatFormatter(msg -> TimeAttackQuickChat.format(msg, this.messages));
    }
    private Consumer<RunLevelStart> levelReadyHook;
    /** Spectator pan speed in pixels per held frame after the local attempt has finished. */
    static final int SPECTATE_PAN_SPEED_PX = 8;

    public MultiplayerRaceCoordinator(RaceTransport transport, ClientRaceSession session) {
        this(transport, session, System::currentTimeMillis, null, false,
                new GhostStore(openggf.timeattack.TimeAttackScene.dataPath("ghosts")));
    }

    public MultiplayerRaceCoordinator(RaceTransport transport, ClientRaceSession session,
                                      LongSupplier clockMillis) {
        this(transport, session, clockMillis, null, false,
                new GhostStore(openggf.timeattack.TimeAttackScene.dataPath("ghosts")));
    }

    public MultiplayerRaceCoordinator(RaceTransport transport, ClientRaceSession session,
                                      LongSupplier clockMillis, URI masterEndpoint,
                                      boolean trustInsecure, GhostStore ghostStore) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.session = Objects.requireNonNull(session, "session");
        session.setQuickChatFormatter(msg -> TimeAttackQuickChat.format(msg, this.messages));
        this.clockMillis = Objects.requireNonNull(clockMillis, "clockMillis");
        this.recordingVault = new AttemptRecordingVault(clockMillis);
        this.masterEndpoint = masterEndpoint;
        this.ghostStore = Objects.requireNonNull(ghostStore, "ghostStore");
        String token = transport.sessionToken();
        this.recordingUploader = token == null || token.isBlank()
                ? null : new RecordingUploader(token, trustInsecure);
    }

    public void attachRuntime(TimeAttackRuntime runtime) {
        Objects.requireNonNull(runtime, "runtime");
        detachRuntime();
        this.runtime = runtime;
        this.publisher = new GhostStreamPublisher(transport::sendBinary);
        attachedRound = roundsStarted;
        competitionFieldSize = session.players().size();
        leaveRequested = false;
        runtime.setAttemptListener(this);
        runtime.setExtraGhostSupplier(this::remoteActiveGhosts);
        runtime.setFrameCompanion(this);
    }

    public void detachRuntime() {
        quickChat.resetRaceInput();
        chatKeyConsumed = false;
        if (runtime != null) {
            runtime.spectate(false, 0, 0);
        }
        if (runtime != null) {
            runtime.setAttemptListener(null);
            runtime.setExtraGhostSupplier(null);
            runtime.setFrameCompanion(null);
            runtime = null;
        }
        if (publisherActive && publisher != null) {
            publisher.abandonAttempt();
        }
        publisherActive = false;
        pendingAttemptOrdinal = -1;
        leaveRequested = false;
        stepPending = false;
        publisher = null;
        ghostVisibility.clear();
        lastViewport = null;
        viewportCooldown = 0;
        remoteGhosts = List.of();
    }

    public boolean isRuntimeAttached() {
        return runtime != null;
    }

    private java.util.function.Consumer<ControlMessage> accessListener = message -> { };

    public void setAccessListener(java.util.function.Consumer<ControlMessage> listener) {
        accessListener = java.util.Objects.requireNonNull(listener, "listener");
    }

    public ControlMessage.RoomInviteRequest requestInvite() {
        ControlMessage.RoomInviteRequest request = session.beginInviteRequest();
        transport.sendControl(request);
        return request;
    }
    public void rotateInvite() { transport.sendControl(new ControlMessage.RoomInviteRotate()); }
    public void setMemberInvites(boolean allowed) { transport.sendControl(new ControlMessage.RoomInviteSharing(allowed)); }
    public void changePassword(com.openggf.net.protocol.RoomPassword password) {
        transport.sendControl(new ControlMessage.RoomPasswordChange(password));
    }

    /** Single network drain, used by both lobby and gameplay contexts. */
    public void pump() {
        if (terminal) return;
        session.setChatPreferences(censorChat.getAsBoolean(), disableChat.getAsBoolean());
        for (RaceClient.InboundEvent event : transport.drainInbound()) {
            switch (event) {
                case RaceClient.Control control -> {
                    long previousLaunchId = session.launch() == null ? -1 : session.launch().roundId();
                    try {
                        session.onControl(control.message());
                    } catch (IllegalArgumentException invalidHostMessage) {
                        connectionLost = true;
                        retireConnection();
                        transport.close();
                        break;
                    }
                    if (control.message() instanceof ControlMessage.Kick) {
                        retireConnection();
                        break;
                    }
                    if (control.message() instanceof ControlMessage.RoomAccessState
                            || control.message() instanceof ControlMessage.RoomInvite
                            || control.message() instanceof ControlMessage.RoomInviteInvalidated
                            || control.message() instanceof ControlMessage.RoomInviteRejected
                            || control.message() instanceof ControlMessage.RoomPasswordChanged) {
                        accessListener.accept(control.message());
                    }
                    if (control.message() instanceof ControlMessage.RoomState state) {
                        ghostVisibility.clear();
                        registry.onRoomState(state.players());
                        lobbyRegistry.onRoomState(state.players());
                    } else if (control.message() instanceof ControlMessage.PlayerUpsert upsert) {
                        registry.onPlayerUpsert(upsert.player());
                        lobbyRegistry.onPlayerUpsert(upsert.player());
                    } else if (control.message() instanceof ControlMessage.PlayerLeft left) {
                        registry.onPlayerLeft(left.slot());
                        latestGhostFrames.remove(left.slot());
                        lobbyRegistry.onPlayerLeft(left.slot());
                    } else if (control.message() instanceof ControlMessage.RoundStart
                            && session.launch() != null
                            && session.launch().roundId() != previousLaunchId) {
                        quickChat.close();
                        roundsStarted++;
                        latestRoundClosed = false;
                        cutoffEndsAtHubMillis = 0;
                        finalPlacements = List.of();
                        latestGhostFrames.clear();
                        levelLoaded = false;
                        competitionFieldSize = session.players().size();
                        ghostVisibility.clear();
                        lastViewport = null;
                        viewportCooldown = 0;
                        registry.reset();
                        lobbyRegistry.reset();
                        lobbyGhosts = List.of();
                        remoteGhosts = List.of();
                        localRank = -1;
                        topStandings = List.of();
                        aroundYouStandings = List.of();
                    } else if (control.message() instanceof ControlMessage.StandingsDelta delta) {
                        boolean wasInTop = topStandings.stream()
                                .anyMatch(row -> row.slot() == session.localSlot());
                        topStandings = List.copyOf(delta.rows());
                        var localRow = delta.rows().stream()
                                .filter(row -> row.slot() == session.localSlot())
                                .findFirst();
                        if (localRow.isPresent()) {
                            localRank = localRow.get().rank();
                        } else if (wasInTop) {
                            // Pushed out of the top ten (the host's RankUpdate follows on
                            // this ordered connection) or the only result was removed.
                            localRank = -1;
                        }
                        maybeRequestAroundYouPage();
                    } else if (control.message() instanceof ControlMessage.RankUpdate rank) {
                        localRank = rank.rank();
                        maybeRequestAroundYouPage();
                    } else if (control.message() instanceof ControlMessage.StandingsPage page) {
                        applyAroundYouPage(page.rows());
                    } else if (control.message() instanceof ControlMessage.TeleportSwap swap) {
                        if (runtime != null && session.launch() != null && swap.roundId() == session.launch().roundId()) {
                            int local = session.localSlot();
                            if (local == swap.slotA() || local == swap.slotB()) {
                                int sentAt = local == swap.slotA() ? swap.sentAtFrameA() : swap.sentAtFrameB();
                                if (runtime.nextStepIndex() > sentAt + 180) {
                                    runtime.queueExpiredSwap(swap.swapId());
                                    continue;
                                }
                                int other = local == swap.slotA() ? swap.slotB() : swap.slotA();
                                String name = session.players().stream().filter(p -> p.slot() == other)
                                        .map(ControlMessage.PlayerInfo::displayName).findFirst().orElse("?");
                                var target = local == swap.slotA() ? swap.targetB() : swap.targetA();
                                runtime.queueSwap(new com.openggf.game.arena.RaceEvent.SwapApply(swap.swapId(),
                                        new com.openggf.game.arena.SwapTarget(target.centreX(), target.centreY(),
                                                target.xVel(), target.yVel(), target.facingLeft(), target.secondaryPath(),
                                                target.priorityBucket(), target.highPriority(), target.shoeKind(),
                                                target.shoeTimer(), target.progress())), name);
                            }
                        }
                    } else if (control.message() instanceof ControlMessage.TeleportNoPartner none) {
                        if (runtime != null && publisherActive && none.attemptId() == publisher.currentAttemptId()) {
                            if (runtime.nextStepIndex() > none.requestFrame() + 180) runtime.queueExpiredSwap(none.swapId());
                            else if (!"NO_PARTNER".equals(none.reason())) runtime.queueRefusedSwap(none.swapId());
                            else runtime.queueSwap(new com.openggf.game.arena.RaceEvent.SwapFallback(none.swapId()), "");
                        }
                    } else if (control.message() instanceof ControlMessage.RaceCutoff cutoff) {
                        if (session.launch() != null && cutoff.roundId() == session.launch().roundId())
                            cutoffEndsAtHubMillis = cutoff.endsAtHubMillis();
                    } else if (control.message() instanceof ControlMessage.RoundEnd end) {
                        finalPlacements = List.copyOf(end.finalStandings());
                        latestRoundClosed = true;
                        recordingVault.onRoundEnd();
                    } else if (control.message() instanceof ControlMessage.TrackVoteOffer
                            || control.message() instanceof ControlMessage.TrackVoteResult) {
                        latestRoundClosed = true;
                    } else if (control.message() instanceof ControlMessage.RecordingRequest request) {
                        uploadRequestedRecording(request);
                    }
                }
                case RaceClient.GhostData ghost -> {
                    if (ghost.aggregate().hubTick() == GhostPackets.VIEWPORT_CAPABILITY_TICK
                            && ghost.aggregate().entries().isEmpty()) {
                        viewportSupported = true;
                        break;
                    }
                    registry.onAggregate(ghost.aggregate());
                    for (var entry : ghost.aggregate().entries()) {
                        if (entry.frameCount() > 0) latestGhostFrames.put(entry.playerSlot(),
                                com.openggf.net.ghost.GhostFrameCodec.decode(entry.frameData(),
                                        (entry.frameCount() - 1) * com.openggf.net.ghost.GhostFrameCodec.BYTES));
                    }
                }
                case RaceClient.LobbyGhostData lobby -> lobbyRegistry.onAggregate(lobby.aggregate());
                case RaceClient.Roster roster -> registry.onRoster(roster.entries());
                case RaceClient.Disconnected disconnected -> {
                    connectionLost = true;
                    closeReason = disconnected.reason();
                    retireConnection();
                }
            }
            if (terminal) break;
        }
        if (!terminal) maybePing();
        recordingVault.evictExpired();
    }

    /** The lobby checks the last pump's outcome without building a HUD for the whole room. */
    boolean connectionLost() {
        return connectionLost;
    }

    String closeReason() {
        return closeReason;
    }

    private void retireConnection() {
        if (terminal) return;
        terminal = true;
        quickChat.close();
        if (publisherActive && publisher != null) publisher.abandonAttempt();
        publisherActive = false;
        pendingAttemptOrdinal = -1;
        if (runtime != null && !leaveRequested) {
            leaveRequested = true;
            runtime.leaveRun();
        }
    }

    public void beforeLevelFrame() {
        pump();
    }

    /**
     * Holds the attached run during its own round's countdown and once it has asked to leave. A
     * newer round's countdown never freezes an older run, such as its finished results tally.
     */
    private boolean competition() {
        return session.launch() != null && "COMPETITION".equals(session.launch().config().mode());
    }

    public boolean holdGameplay() {
        return runtime != null && (leaveRequested || (roundsStarted == attachedRound
                && session.phase() == ClientRaceSession.Phase.COUNTDOWN
                && (!competition() || !openggf.timeattack.MassStartRelease.released(clockMillis.getAsLong(),
                        session.clockOffsetMillis(), session.launch().countdownEndsAtHubMillis(),
                        "ARENA".equals(session.launch().config().trackKind())))));
    }

    @Override
    public boolean admit(com.openggf.mods.run.RunInput input) {
        pump();
        if (terminal) return false;
        // The previous admitted frame took no step: other racers' presentation still advances.
        boolean advanced = stepPending;
        if (advanced) advancePresentation();
        leaveIfRoundOver();
        pollLocalInput(input);
        boolean released = !holdGameplay();
        if (released && competition() && !publisherActive && pendingAttemptOrdinal >= 0) {
            startPublisher(pendingAttemptOrdinal);
        }
        if (!released && !advanced) advancePresentation();
        stepPending = released;
        return released;
    }

    /** The round-start digit the HUD draws over the attached run, or 0 outside its countdown. */
    @Override
    public int countdownDigit() {
        long millis = session.remainingCountdownMillis();
        return runtime != null && roundsStarted == attachedRound && millis > 0
                ? (int) Math.max(1, (millis + 999) / 1000) : 0;
    }

    /** An open window turns a completed act into the next attempt; a closed one ends the run. */
    @Override
    public boolean continueAfterActCompletion() {
        return !competition() && runtime != null && isAttachedRoundCurrent() && session.isWindowOpen();
    }

    /** Retries restart the act only while the attached round can still take an attempt. */
    @Override
    public boolean mayRetry() {
        return !competition() && runtime != null && isAttachedRoundCurrent()
                && (session.phase() == ClientRaceSession.Phase.COUNTDOWN || session.isWindowOpen());
    }

    private boolean isAttachedRoundCurrent() {
        return !leaveRequested && roundsStarted == attachedRound;
    }

    /**
     * An unfinished run outlives its round once the host has closed it or a newer one has
     * started: leave it so the lobby can take over. Only the host's messages count here: the
     * lobby never relaunches a round, so leaving on the estimated deadline would lock out a
     * player whose clock runs ahead of the hub, while that estimate only voids the attempt. A
     * finished attempt keeps its results tally; the run then ends when the tally exits because
     * the window is closed.
     */
    private void leaveIfRoundOver() {
        if (runtime == null || leaveRequested) return;
        // An act's finished attempt ends with its results tally. An arena has no tally, so its
        // finisher leaves when the host closes the round.
        boolean arena = runtime.launch() != null && runtime.launch().kind() == com.openggf.mods.run.TrackKind.ARENA;
        if (runtime.isAttemptFinished() && !(arena && latestRoundClosed)) {
            return;
        }
        if (roundsStarted != attachedRound || latestRoundClosed) {
            leaveRequested = true;
            runtime.leaveRun();
        }
    }

    @Override
    public void afterStep() {
        reportViewport();
        afterLevelFrame();
    }

    @Override
    public void levelReady(RunLevelStart start) {
        levelLoaded = true;
        registry.configureGeometry(start.geometry().wrapWidthPx(), start.geometry().wrapHeightPx());
        quickChat.resetRaceInput();
        if (levelReadyHook != null) {
            levelReadyHook.accept(start);
        }
    }

    private void reportViewport() {
        if (!viewportSupported || runtime == null || competition() || !isAttachedRoundCurrent()
                || session.phase() != ClientRaceSession.Phase.RUNNING || !transport.isOpen()) {
            return;
        }
        if (viewportCooldown > 0) {
            viewportCooldown--;
            return;
        }
        var camera = runtime.viewport();
        if (camera == null) {
            return;
        }
        var viewport = new GhostPackets.Viewport(camera.left(), camera.top(), camera.width(), camera.height());
        if (!viewport.equals(lastViewport)) {
            transport.sendBinary(GhostPackets.encodeViewport(viewport));
            lastViewport = viewport;
            // Match the cadence of the three-frame upstream pose batches.
            viewportCooldown = GhostPackets.MAX_UPSTREAM_FRAMES_PER_PACKET - 1;
        }
    }

    /** Draws the multiplayer HUD (countdown, window, standings, votes, minimap) over the run. */
    @Override
    public void drawOverlay(LevelOverlayCanvas canvas, int levelWidth, int localCentreX) {
        ArenaStartCard.Card card = arenaStartCard();
        if (card != null) {
            ArenaStartCard.draw(canvas, card, messages);
            if (quickChat.isOpen() && session.chatMode().allowsQuickChat()) {
                quickChat.drawRace(canvas, openggf.timeattack.ui.MenuPage.words(card.track()), quickChatKeyLabel(), messages);
            }
            return;
        }
        MultiplayerHudRenderer.render(canvas, hudState(), levelWidth, localCentreX, showMinimap,
                runtime != null && runtime.isAttemptFinished(), messages);
        if (quickChat.isOpen() && session.chatMode().allowsQuickChat()) {
            ControlMessage.RoundConfig round = session.roundConfig();
            quickChat.drawRace(canvas, round == null
                    ? (messages == null ? "the zone" : messages.text("quick_chat.fallback_zone"))
                    : TimeAttackQuickChat.zoneName(round.gameId(), round.zone(), round.act(), messages),
                    quickChatKeyLabel(), messages);
        } else if (session.chatMode().allowsQuickChat()) {
            String hint = quickChat.raceHint(quickChatKeyLabel(), messages);
            // Accents and tall scripts reach up from the capitals: keep them clear of the chat above.
            int hintY = Math.max(4, canvas.height() - 56) + openggf.timeattack.ui.LocalizedText.compactRows(hint, false)[0];
            HudTextLayout.shadowed(canvas, hint, 6, hintY, HudTextLayout.MUTED);
        }
    }

    /**
     * The pre-race page while this round's arena is held for the mass start, else null. The held
     * native arena has not run a frame, so the page stands in for it until release.
     */
    ArenaStartCard.Card arenaStartCard() {
        if (runtime == null || leaveRequested || latestRoundClosed || roundsStarted != attachedRound
                || !competition() || !"ARENA".equals(session.launch().config().trackKind())
                || session.phase() != ClientRaceSession.Phase.COUNTDOWN) {
            return null;
        }
        long goAt = session.launch().countdownEndsAtHubMillis();
        long hubNow = clockMillis.getAsLong() + session.clockOffsetMillis();
        long toRelease = openggf.timeattack.MassStartRelease.releaseAt(goAt, true) - hubNow;
        if (toRelease <= 0) return null;
        ControlMessage.RoundConfig config = session.roundConfig();
        var track = config == null ? java.util.Optional.<openggf.timeattack.TimeAttackTrackCatalog.Track>empty()
                : openggf.timeattack.TimeAttackTrackCatalog.arenas().stream()
                        .filter(t -> t.zone() == config.zone()).findFirst();
        var colours = nameColours();
        List<ArenaStartCard.Racer> racers = new ArrayList<>();
        List<ControlMessage.PlayerInfo> players = new ArrayList<>(session.players());
        players.sort(java.util.Comparator.comparingInt((ControlMessage.PlayerInfo p) ->
                p.slot() == session.localSlot() ? 0 : 1).thenComparingInt(ControlMessage.PlayerInfo::slot));
        for (ControlMessage.PlayerInfo player : players) {
            racers.add(new ArenaStartCard.Racer(player.displayName(),
                    colours.getOrDefault(player.slot(), openggf.timeattack.ui.MenuPage.TEXT),
                    player.slot() == session.localSlot()));
        }
        String fallbackTrack = messages == null ? "ARENA" : messages.text("arena_card.fallback_track");
        return new ArenaStartCard.Card(track.map(openggf.timeattack.TimeAttackTrackCatalog.Track::label).orElse(fallbackTrack),
                session.launch().config().laps(),
                competitionFieldSize, Math.max(0, goAt - hubNow), toRelease, racers,
                session.chatMode().allowsQuickChat() && !session.chatDisabled() ? quickChatKeyLabel() : "");
    }

    /** Called on the engine thread when an attached run's level is ready (launch and retry). */
    public void setLevelReadyHook(Consumer<RunLevelStart> hook) {
        this.levelReadyHook = hook;
    }

    /** Whether the in-run HUD draws the minimap progress strip. */
    public void setShowMinimap(boolean show) {
        this.showMinimap = show;
    }

    /**
     * Round starts seen on this connection; a lobby launches one run per value. A player who
     * joins during a running round sees zero starts, so that round still launches once.
     */
    public int roundsStarted() {
        return roundsStarted;
    }

    public void afterLevelFrame() {
        if (runtime != null && !session.isWindowOpen() && runtime.isAttemptActive()
                && !(competition() && session.phase() == ClientRaceSession.Phase.COUNTDOWN)) {
            runtime.voidCurrentAttempt();
        }
        advancePresentation();
    }

    /** One display frame of the remote ghosts and hurt flashes. */
    private void advancePresentation() {
        stepPending = false;
        if (competition()) {
            remoteGhosts = presentRemoteGhosts(registry.advanceAll(session.localSlot()), session::appearance);
        } else {
            remoteGhosts = ghostVisibility.advance(presentRemoteGhosts(
                    registry.advanceStreaming(session.localSlot()), session::appearance));
        }
        trackHurt();
    }

    /**
     * Counts down every player's hurt flash and restarts it for anyone hurt this frame: the
     * remote ghosts' frames carry their hurt state, and the runtime knows the local player's.
     */
    private void trackHurt() {
        hudTick++;
        hurtFlash.replaceAll((slot, frames) -> frames - 1);
        hurtFlash.values().removeIf(frames -> frames <= 0);
        for (GhostPose ghost : remoteGhosts) {
            if (ghost.retiring() || !ghost.pose().hurt()) continue;
            try {
                hurtFlash.put(Integer.parseInt(ghost.slotId().substring("net:".length())), HURT_FLASH_FRAMES);
            } catch (RuntimeException ignored) {
                // Not a room slot.
            }
        }
        if (runtime != null && runtime.isLocalHurt()) {
            hurtFlash.put(session.localSlot(), HURT_FLASH_FRAMES);
        }
    }

    public List<GhostPose> remoteActiveGhosts() {
        return remoteGhosts;
    }

    public MultiplayerHudState hudState() {
        ControlMessage.RoundConfig config = session.roundConfig();
        ControlMessage.StandingsRow local = session.localStandingsRow();
        List<RemoteGhostRegistry.FarPlayer> minimapPlayers = new ArrayList<>(
                registry.farPlayers(session.localSlot()));
        for (GhostPose ghost : remoteGhosts) {
            if (ghost.retiring()) continue;
            int slot;
            try {
                slot = Integer.parseInt(ghost.slotId().substring("net:".length()));
            } catch (RuntimeException ignored) {
                continue;
            }
            minimapPlayers.add(new RemoteGhostRegistry.FarPlayer(slot,
                    ghost.nameplate() == null ? "?" : ghost.nameplate(),
                    ghost.characterCode(), ghost.pose().centreX() >> 6,
                    ghost.pose().centreY() >> 6, -1));
        }
        return new MultiplayerHudState(transport.isOpen() || connectionLost,
                session.phase().name(), session.remainingWindowMillis(),
                session.remainingCountdownMillis(), combinedStandings(),
                session.chatDisabled() || session.chatMode() == ChatMode.OFF ? List.of() : session.chatLines(),
                connectionLost, session.kickReason(),
                session.players().size(), minimapPlayers,
                config == null ? null : config.characterPolicy(),
                session.voteOptions(), session.voteCounts(), session.voteRemainingMillis(),
                session.lastVoteResultTrackKey(), session.podiumTop(3),
                local == null ? localRank : local.rank(), nameColours(), session.localSlot(), hudTick,
                hurtFlash, runtime == null ? idleCompetitionHud() : runtime.competitionHudState(),
                closeReason);
    }

    private openggf.timeattack.CompetitionHudState idleCompetitionHud() {
        var config = session.roundConfig();
        if (config == null || !"COMPETITION".equals(config.mode()))
            return openggf.timeattack.CompetitionHudState.inactive();
        var kind = com.openggf.mods.run.TrackKind.valueOf(config.trackKind());
        return competitionHud(new openggf.timeattack.CompetitionHudState(
                openggf.timeattack.CompetitionRoomSettings.Mode.COMPETITION, kind, 0,
                kind == com.openggf.mods.run.TrackKind.ARENA ? config.laps() : 0, 0, List.of(), -1, 0, 0, false, 0,
                openggf.timeattack.CompetitionHudState.MassStartPhase.LOADING, 0,
                openggf.timeattack.CompetitionHudState.SwapNotice.none(), List.of(), false));
    }

    @Override
    public void openRaceChat() {
        if (session.chatMode().allowsQuickChat() && !session.chatDisabled()) quickChat.open();
    }

    public openggf.timeattack.CompetitionHudState competitionHudState() {
        return runtime != null && runtime.isActive() ? runtime.competitionHudState()
                : competitionHud(openggf.timeattack.CompetitionHudState.inactive());
    }

    @Override
    public openggf.timeattack.CompetitionHudState competitionHud(openggf.timeattack.CompetitionHudState local) {
        var rows = (latestRoundClosed ? finalPlacements : combinedStandings()).stream().map(row ->
                new openggf.timeattack.CompetitionHudState.PlacementRow(row.rank(), row.displayName(),
                        row.character(), row.bestTimeFrames(), row.bestLapFrames(), row.lapFrames(),
                        openggf.timeattack.CompetitionHudState.Outcome.valueOf(row.outcome()),
                        "FINISHED".equals(row.outcome()) ? "" : row.outcome(),
                        openggf.timeattack.CompetitionHudState.VerifyState.valueOf(row.verifyState()), row.taintedSwap(), row.slot())).toList();
        var phase = latestRoundClosed ? openggf.timeattack.CompetitionHudState.MassStartPhase.RELEASED
                : !levelLoaded ? openggf.timeattack.CompetitionHudState.MassStartPhase.LOADING
                : holdGameplay() ? openggf.timeattack.CompetitionHudState.MassStartPhase.HELD
                : session.remainingCountdownMillis() > 0 ? openggf.timeattack.CompetitionHudState.MassStartPhase.COUNTDOWN
                : openggf.timeattack.CompetitionHudState.MassStartPhase.RELEASED;
        int estimate = 0;
        if (runtime != null) {
            var localResult = (latestRoundClosed ? finalPlacements : combinedStandings()).stream()
                    .filter(r -> r.slot() == session.localSlot()).findFirst();
            if (runtime.isAttemptFinished() && localResult.isPresent()) estimate = localResult.get().rank();
            else {
                estimate = 1;
                java.util.Set<Integer> seen = new java.util.HashSet<>();
                for (var entry : latestGhostFrames.entrySet()) {
                    if (entry.getKey() == session.localSlot()) continue;
                    seen.add(entry.getKey());
                    GhostFrame f = entry.getValue();
                    if (f.finished() || runtime.progressEstimate(f.progress(), f.x()) > runtime.progressEstimate()) estimate++;
                }
                for (var far : registry.farPlayers(session.localSlot())) {
                    if (!seen.add(far.slot()) || (far.status() & 15) == com.openggf.net.protocol.GhostPackets.ROSTER_STATUS_IDLE) continue;
                    if ((far.status() & 15) == com.openggf.net.protocol.GhostPackets.ROSTER_STATUS_FINISHED
                            || runtime.progressEstimate(far.status() >>> 4, far.cellX() * 64) > runtime.progressEstimate()) estimate++;
                }
            }
        }
        var config = session.roundConfig();
        var mode = config == null ? local.mode() : openggf.timeattack.CompetitionRoomSettings.Mode.valueOf(config.mode());
        var kind = config == null ? local.trackKind() : com.openggf.mods.run.TrackKind.valueOf(config.trackKind());
        return new openggf.timeattack.CompetitionHudState(mode, kind, local.currentLap(),
                local.lapCount(), local.currentLapFrames(), local.completedLapFrames(), local.bestLapFrames(),
                estimate, competitionFieldSize, cutoffEndsAtHubMillis > 0,
                Math.max(0, cutoffEndsAtHubMillis - session.hubNowEstimateMillis()), phase,
                session.remainingCountdownMillis(), local.swapNotice(), rows,
                session.room() != null && !session.room().verified());
    }

    private java.util.Map<Integer, Integer> nameColours() {
        java.util.Map<Integer, Integer> colours = new java.util.HashMap<>();
        for (ControlMessage.PlayerInfo player : session.players()) {
            PlayerAppearance look = session.appearance(player.slot());
            if (!look.isStock()) colours.put(player.slot(), look.nameArgb());
        }
        return colours;
    }

    public ClientRaceSession session() {
        return session;
    }

    public void sendChat(String text) {
        if (session.chatMode().allowsText()) transport.sendControl(new ControlMessage.Chat(text));
    }

    public void sendQuickChat(QuickChatPhrase phrase) {
        if (session.chatMode().allowsQuickChat()) transport.sendControl(new ControlMessage.QuickChat(phrase.name()));
    }

    public void setChatMode(ChatMode mode) {
        transport.sendControl(new ControlMessage.SetChatMode(mode.name()));
    }

    public void setChatPreferenceSource(java.util.function.BooleanSupplier censor,
                                        java.util.function.BooleanSupplier disabled) {
        censorChat = Objects.requireNonNull(censor, "censor");
        disableChat = Objects.requireNonNull(disabled, "disabled");
        session.setChatPreferences(censorChat.getAsBoolean(), disableChat.getAsBoolean());
    }

    /** Q opens/closes; P is advertised instead when Q is the configured retry key. */
    int quickChatKey() { return runtime != null && runtime.retryKeyCode() == SceneKeys.Q ? SceneKeys.P : SceneKeys.Q; }
    String quickChatKeyLabel() { return quickChatKey() == SceneKeys.Q ? "Q" : "P"; }
    boolean isQuickChatOpen() { return quickChat.isOpen(); }

    @Override public boolean consumesRetryKey() { return chatKeyConsumed; }

    /**
     * Asks the host to rename this player and change its look without a new identity. The
     * host accepts it only in the lobby; the change arrives back as PlayerUpsert/PlayerLook.
     */
    public void updateProfile(String displayName, PlayerAppearance appearance) {
        transport.sendControl(new ControlMessage.UpdateProfile(DisplayNames.sanitize(displayName),
                appearance.encode()));
    }

    /** Tells the room this player is (or is no longer) ready; the host answers with PlayerReady. */
    public void setReady(boolean ready) {
        transport.sendControl(new ControlMessage.SetReady(ready));
    }

    /** The room owner's ready rule; the host ignores it from anyone else. */
    public void setReadyRule(ReadyRules rule) {
        transport.sendControl(new ControlMessage.SetReadyRule(rule.name()));
    }

    // ── Lobby presence (between rounds, in the lobby level) ──────────────

    /** A lobby level was loaded: start a new presence stream from its spawn. */
    public void beginLobbyPresence() {
        if (lobbyPublisher == null) {
            lobbyPublisher = new LobbyPosePublisher(transport::sendBinary);
        }
        lobbyPublisher.beginStream();
    }

    /** One executed lobby frame's pose; sent only between rounds, where the host relays it. */
    public void publishLobbyPose(PlayerPose pose, GameSound sound) {
        if (lobbyPublisher == null || !betweenRounds() || !transport.isOpen()) {
            return;
        }
        lobbyPublisher.onFrame(pose.toGhostFrame(false, LobbyMovement.encode(sound)));
    }

    /** The lobby level ended. */
    public void endLobbyPresence() {
        if (lobbyPublisher != null) {
            lobbyPublisher.end();
        }
        lobbyGhosts = List.of();
    }

    /** Advances the other players' lobby playback by one frame. */
    public void advanceLobbyGhosts(RunHandle handle) {
        // Drain buffered poses through countdown, with movement cues confined to the lobby.
        var ghosts = lobbyRegistry.advanceLobby(session.localSlot(), betweenRounds() && handle != null
                ? (player, frame) -> {
                    GameSound sound = LobbyMovement.decode(frame.progress());
                    if (sound != null) handle.playGhostMovementSound(player, sound);
                } : null);
        lobbyGhosts = presentRemoteGhosts("lobby:", ghosts, session::appearance);
    }

    /** The other players near this one in the lobby level, named and in their looks. */
    public List<GhostPose> lobbyGhosts() {
        return lobbyGhosts;
    }

    private boolean betweenRounds() {
        return switch (session.phase()) {
            case LOBBY, ROUND_END, VOTE -> true;
            case COUNTDOWN, RUNNING -> false;
        };
    }

    public void sendRoundConfigure(ControlMessage.RoundConfig config) {
        long revision = config != null && config.equals(session.nextRoundConfig())
                ? session.nextPlanRevision() : 0;
        transport.sendControl(new ControlMessage.RoundConfigure(config, revision));
    }

    public void pollLocalInput(com.openggf.mods.run.RunInput input) {
        if (terminal) return;
        chatKeyConsumed = false;
        if (input.resumedAfterPause()) quickChat.resetRaceInput();
        boolean raceInput = runtime != null && !leaveRequested && roundsStarted == attachedRound
                && (session.phase() == ClientRaceSession.Phase.COUNTDOWN
                    || session.phase() == ClientRaceSession.Phase.RUNNING);
        quickChat.updateController(input.physicalInput(), raceInput && session.chatMode().allowsQuickChat(),
                this::sendQuickChat);
        if (raceInput && session.chatMode().allowsQuickChat()) {
            if (input.keyPressed(quickChatKey())) {
                if (quickChat.isOpen()) quickChat.close(); else quickChat.open();
                chatKeyConsumed = true;
            }
            if (quickChat.isOpen() && quickChat.number(input::keyPressed, this::sendQuickChat)) {
                chatKeyConsumed = true;
            }
        }
        for (int option = 0; option < 3; option++) {
            if (!quickChat.isOpen() && !chatKeyConsumed && input.keyPressed(SceneKeys.DIGIT_1 + option)) {
                castVote(option);
            }
        }
        var logical = input.input();
        int dx = (logical.menuRight() ? 1 : 0) - (logical.menuLeft() ? 1 : 0);
        int dy = (logical.menuDown() ? 1 : 0) - (logical.menuUp() ? 1 : 0);
        boolean active = runtime != null && runtime.isAttemptFinished()
                && session.phase() == ClientRaceSession.Phase.RUNNING;
        if (runtime != null) {
            runtime.spectate(active, dx * SPECTATE_PAN_SPEED_PX,
                    dy * SPECTATE_PAN_SPEED_PX);
        }
    }

    void castVote(int optionIndex) {
        List<String> options = session.voteOptions();
        if (session.phase() == ClientRaceSession.Phase.VOTE
                && optionIndex >= 0 && optionIndex < options.size()) {
            transport.sendControl(new ControlMessage.TrackVote(options.get(optionIndex)));
        }
    }

    public void shutdown() {
        detachRuntime();
        if (recordingUploader != null) {
            recordingUploader.close();
        }
        transport.close();
    }

    /**
     * Records the attempt as pending. Its {@code AttemptStart} waits for the first sampled frame,
     * so the reload fade and title card never count against the host's pacing check.
     */
    @Override
    public void onAttemptBegan(int attemptOrdinal) {
        if (terminal) return;
        requirePublisher();
        if (publisherActive) {
            // The runtime voids before every reload, so this is defensive: never throw here.
            int stale = publisher.currentAttemptId();
            LOGGER.warning("Attempt " + attemptOrdinal + " began while attempt " + stale
                    + " was still published; resetting it");
            publisher.abandonAttempt();
            publisherActive = false;
            transport.sendControl(new ControlMessage.AttemptReset(stale));
        }
        pendingAttemptOrdinal = attemptOrdinal;
    }

    @Override
    public void onFrameSampled(int attemptOrdinal, GhostFrame frame) {
        if (terminal) return;
        requirePublisher();
        if (!publisherActive && pendingAttemptOrdinal == attemptOrdinal) {
            if (session.phase() != ClientRaceSession.Phase.RUNNING) {
                // Outside the window the attempt can never count; afterLevelFrame voids it.
                return;
            }
            startPublisher(attemptOrdinal);
        }
        if (!publisherActive || publisher.currentAttemptId() != attemptOrdinal) {
            throw new IllegalStateException(
                    "frame sampled for attempt " + attemptOrdinal + " that never began");
        }
        publisher.onFrame(frame);
    }

    @Override
    public void onAttemptFinished(int attemptOrdinal, int timeFrames,
                                  int firstInputFrame, int finishFrame,
                                  byte[] inputRecordingSha256,
                                  AttemptInputRecording recording) {
        if (terminal) return;
        requirePublisher();
        if (!publisherActive && pendingAttemptOrdinal == attemptOrdinal) {
            // Every frame was dropped outside the window, so the host never saw this attempt.
            pendingAttemptOrdinal = -1;
            return;
        }
        publisher.finishAttempt();
        publisherActive = false;
        String recordingHash = HexFormat.of().formatHex(inputRecordingSha256);
        AttemptRecordingVault.PutResult custody = recordingVault.put(recordingHash, recording.encode());
        if (custody != AttemptRecordingVault.PutResult.STORED && custody != AttemptRecordingVault.PutResult.DUPLICATE) {
            LOGGER.warning("Attempt recording custody refused: " + custody);
        }
        transport.sendControl(new ControlMessage.AttemptFinish(
                attemptOrdinal, timeFrames, firstInputFrame, finishFrame,
                runtime == null ? List.of() : java.util.Arrays.stream(runtime.lapFrames()).boxed().toList(),
                runtime == null ? List.of() : java.util.Arrays.stream(runtime.splitFrames()).boxed().toList(),
                recordingHash,
                HexFormat.of().formatHex(publisher.streamHashSha256()), null));
    }

    @Override
    public void onCheckpoint(int attempt, int frame, int progress, int x, int y) {
        if (!terminal && competition()) transport.sendControl(new ControlMessage.CheckpointReached(attempt,frame,progress,x,y));
    }

    @Override
    public void onTeleportRequest(int attemptOrdinal, int frame) {
        if (!terminal && competition()) transport.sendControl(new ControlMessage.TeleportRequest(attemptOrdinal, frame));
    }

    @Override
    public void onTeleportOutcome(long swapId, int frame, String outcome) {
        if (!terminal && competition()) transport.sendControl(new ControlMessage.TeleportOutcome(swapId, frame, outcome));
    }

    @Override
    public void onAttemptVoided(int attemptOrdinal) {
        onAttemptVoided(attemptOrdinal, "RETRY");
    }

    @Override
    public void onAttemptVoided(int attemptOrdinal, String reason) {
        if (terminal) return;
        requirePublisher();
        if (!publisherActive && pendingAttemptOrdinal == attemptOrdinal) {
            pendingAttemptOrdinal = -1;
            return;
        }
        publisher.abandonAttempt();
        publisherActive = false;
        transport.sendControl(new ControlMessage.AttemptReset(attemptOrdinal, reason));
    }

    private GhostStreamPublisher requirePublisher() {
        if (publisher == null) {
            throw new IllegalStateException("no runtime attached");
        }
        return publisher;
    }

    private void startPublisher(int attemptOrdinal) {
        publisher.beginAttempt(attemptOrdinal);
        publisherActive = true;
        pendingAttemptOrdinal = -1;
        transport.sendControl(new ControlMessage.AttemptStart(attemptOrdinal));
    }

    private void uploadRequestedRecording(ControlMessage.RecordingRequest request) {
        if (terminal) return;
        if (recordingUploader == null) {
            LOGGER.warning("Ignoring recording request without an upload session token");
            return;
        }
        byte[] recording = recordingVault.get(request.expectedHashHex()).orElse(null);
        if (recording == null) {
            try {
                recording = ghostStore.findInputRecording(request.expectedHashHex())
                        .orElse(null);
            } catch (java.io.IOException failure) {
                LOGGER.log(Level.WARNING, "Unable to search persisted recording sidecars", failure);
            }
        }
        if (recording == null) {
            LOGGER.warning("Requested attempt recording is no longer available: "
                    + request.expectedHashHex());
            return;
        }
        try {
            String url = RecordingUploader.resolveUploadUrl(
                    request.uploadUrl(), masterEndpoint);
            RecordingUploader.Admission admission = recordingUploader.upload(url, recording, success -> {
                if (!success) {
                    LOGGER.warning("Attempt recording upload failed: "
                            + request.expectedHashHex());
                }
            });
            if (admission != RecordingUploader.Admission.ACCEPTED && admission != RecordingUploader.Admission.DUPLICATE) {
                LOGGER.warning("Attempt recording upload refused: " + admission);
            }
        } catch (IllegalArgumentException invalidUrl) {
            LOGGER.log(Level.WARNING, "Invalid recording upload URL", invalidUrl);
        }
    }

    static List<GhostPose> presentRemoteGhosts(
            List<RemoteGhostRegistry.RemoteGhost> ghosts, java.util.function.IntFunction<PlayerAppearance> looks) {
        return presentRemoteGhosts("net:", ghosts, looks);
    }

    static List<GhostPose> presentRemoteGhosts(String slotPrefix,
            List<RemoteGhostRegistry.RemoteGhost> ghosts, java.util.function.IntFunction<PlayerAppearance> looks) {
        List<GhostPose> active = new ArrayList<>(ghosts.size());
        for (RemoteGhostRegistry.RemoteGhost ghost : ghosts) {
            float finishedScale = ghost.state().frame().finished() ? 0.55f : 1f;
            active.add(new GhostPose(slotPrefix + ghost.slot(), ghost.character(),
                    TimeAttackRuntime.poseOf(ghost.state().frame()), ghost.displayName(),
                    ghost.state().opacityScale() * finishedScale, looks.apply(ghost.slot())));
        }
        return List.copyOf(active);
    }

    private void maybePing() {
        if (!session.needsMoreClockSamples() || !transport.isOpen()) {
            return;
        }
        long now = clockMillis.getAsLong();
        if (lastPingAtMillis == Long.MIN_VALUE
                || now - lastPingAtMillis >= PING_INTERVAL_MILLIS) {
            lastPingAtMillis = now;
            transport.sendControl(new ControlMessage.Ping(now));
        }
    }

    private void maybeRequestAroundYouPage() {
        if (localRank <= HostRoundEngine.STANDINGS_BROADCAST_CAP || !transport.isOpen()) {
            return;
        }
        long now = clockMillis.getAsLong();
        if (lastStandingsPageRequestAt != Long.MIN_VALUE
                && now - lastStandingsPageRequestAt < STANDINGS_PAGE_INTERVAL_MILLIS) {
            return;
        }
        lastStandingsPageRequestAt = now;
        transport.sendControl(new ControlMessage.StandingsPageRequest(
                (localRank - 1) / STANDINGS_PAGE_SIZE));
    }

    private void applyAroundYouPage(List<ControlMessage.StandingsRow> rows) {
        int localIndex = -1;
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).slot() == session.localSlot()) {
                localIndex = index;
                localRank = rows.get(index).rank();
                break;
            }
        }
        if (localIndex < 0) {
            aroundYouStandings = List.of();
            return;
        }
        int start = Math.max(0, localIndex - AROUND_YOU_ROWS / 2);
        start = Math.min(start, Math.max(0, rows.size() - AROUND_YOU_ROWS));
        aroundYouStandings = List.copyOf(rows.subList(
                start, Math.min(rows.size(), start + AROUND_YOU_ROWS)));
    }

    private List<ControlMessage.StandingsRow> combinedStandings() {
        List<ControlMessage.StandingsRow> top = topStandings.isEmpty()
                ? session.standings() : topStandings;
        if (aroundYouStandings.isEmpty()) {
            return top;
        }
        List<ControlMessage.StandingsRow> combined = new ArrayList<>(top);
        for (ControlMessage.StandingsRow row : aroundYouStandings) {
            if (combined.stream().noneMatch(existing -> existing.slot() == row.slot())) {
                combined.add(row);
            }
        }
        return List.copyOf(combined);
    }
}
