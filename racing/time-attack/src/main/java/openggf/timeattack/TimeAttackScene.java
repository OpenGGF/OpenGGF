package openggf.timeattack;

import com.openggf.mods.ModMessages;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.ModStorage;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.net.identity.PlayerAppearance;
import com.openggf.net.protocol.ControlMessage;
import openggf.timeattack.mp.RaceLobbyView;
import openggf.timeattack.mp.RaceSession;
import openggf.timeattack.mp.ServerBrowserView;
import openggf.timeattack.mp.VoteTrackPools;
import openggf.timeattack.mp.RoomAccessView;
import openggf.timeattack.mp.LobbyInviteController;
import com.openggf.net.protocol.RoomAccessPolicy;
import com.openggf.net.protocol.RoomPassword;
import com.openggf.mods.ui.NameFont;
import openggf.timeattack.ui.LocalizedText;
import openggf.timeattack.ui.MenuCue;
import openggf.timeattack.ui.MenuPage;
import openggf.timeattack.ui.FullTextReader;
import openggf.timeattack.ui.OverLevelCanvas;
import openggf.timeattack.ui.TextEntry;
import openggf.timeattack.ui.ViewInput;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The Time Attack menu, opened from the master title. Choosing a route and pressing GO
 * launches a stock run through {@link SceneContext#gameplay()} with a fresh
 * {@link TimeAttackRuntime} as its host; the scene is resumed when the run ends.
 *
 * <p>The multiplayer modes hand the choice to the scene's {@link RaceSession}: host or join a
 * LAN room, or browse the master server. While the session is connecting, browsing or in a
 * room, the scene shows its views (connecting page, {@link ServerBrowserView},
 * {@link RaceLobbyView}); each round plays as a run launched by the session, and the lobby
 * returns when it ends. The session's sockets and threads close when the player leaves and
 * when this scene exits for any reason.
 */
public final class TimeAttackScene implements ModScene {
    /** Characters accepted in a LAN invite besides letters and digits (IPv6 brackets included). */
    private static final String INVITE_CHARACTERS = ".:/#-_[]";
    /** {@code PlayerIdentity}'s key file: its absence means this player has never raced online. */
    private static final String IDENTITY_KEY_FILE = "player-identity.key";

    private final Path ghostsRoot;
    /** Created on first entry: the host directory store, or the scene's own storage when isolated. */
    private GhostStore ghostStore;
    private final Path identityDir;
    private final Path legacyConfigDirectory;
    private TimeAttackMenuState state;
    private TimeAttackSettings settings;
    private ModStorage storage;
    private RaceSession session;
    private TimeAttackRuntime runtime;
    /** The latest solo launch, which a solo arena's restart launches again. */
    private TimeAttackLaunchRequest lastSoloRequest;
    private int focus;
    private String status = "";
    private LocalizedText.Message statusMessage = LocalizedText.Message.empty();
    private MenuPage.Tone statusTone = MenuPage.Tone.WARNING;
    private ModMessages messages;
    private FullTextReader reader = new FullTextReader();
    private String joinInvite = "";
    private TextEntry inviteEditor;
    private TextEntry namePrompt;
    private RoomAccessView accessView;
    private TextEntry codeEditor;
    private TextEntry passwordEditor;
    private LobbyInviteController invites;
    private SceneContext context;
    private SettingsView settingsView;
    private VotePoolEditorView poolEditor;
    private ServerBrowserView browser;
    private RaceLobbyView lobby;
    private Object lobbyCoordinator;
    /** Hints name controller buttons after a pad press, keyboard keys after a key press. */
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();
    private final String buildDefaultMaster;

    /**
     * The isolated scene uses private storage. Author runs retain the legacy directories.
     *
     * @param buildDefaultMaster this build's default master address, read once at registration
     *                           (empty when the build has none)
     */
    public TimeAttackScene(String buildDefaultMaster) {
        this(dataPath("ghosts"), dataPath("identity"), buildDefaultMaster, null);
    }

    public TimeAttackScene(String buildDefaultMaster, ModMessages messages) {
        this(dataPath("ghosts"), dataPath("identity"), buildDefaultMaster, messages);
    }

    /** System property naming the folder that holds Time Attack's ghosts and identity. */
    public static final String DATA_DIR_PROPERTY = "openggf.timeAttack.dataDir";

    /**
     * Where Time Attack keeps {@code name} (ghosts, identity). A host whose working directory is
     * not writable (Android's is {@code /}) sets {@link #DATA_DIR_PROPERTY} to its files folder;
     * without it this is the relative path desktop has always used. Replace with a supported
     * storage folder once the Mod API offers one.
     */
    public static Path dataPath(String name) {
        return Path.of(System.getProperty(DATA_DIR_PROPERTY, "")).resolve(name);
    }

    TimeAttackScene(Path ghostsRoot, Path identityDir) {
        this(ghostsRoot, identityDir, "", null);
    }

    TimeAttackScene(Path ghostsRoot, Path identityDir, String buildDefaultMaster) {
        this(ghostsRoot, identityDir, buildDefaultMaster, null);
    }

    TimeAttackScene(Path ghostsRoot, Path identityDir, String buildDefaultMaster, ModMessages messages) {
        this.ghostsRoot = java.util.Objects.requireNonNull(ghostsRoot, "ghostsRoot");
        this.identityDir = identityDir;
        this.legacyConfigDirectory = ghostsRoot.toAbsolutePath().getParent();
        this.buildDefaultMaster = java.util.Objects.requireNonNull(buildDefaultMaster, "buildDefaultMaster");
        this.messages = messages;
        this.reader = new FullTextReader(messages);
    }

    private String t(String id, String fallback) {
        if (messages == null) return fallback;
        String value = messages.text(id);
        return id.equals(value) ? fallback : value;
    }

    private String t(String id, Map<String, ?> args, String fallback) {
        if (messages == null) return fallback;
        String value = messages.text(id, args);
        return id.equals(value) ? fallback : value;
    }

    private String lang() { return messages == null ? "en" : messages.languageTag(); }

    private void setStatus(LocalizedText.Message message, MenuPage.Tone tone) {
        this.status = "";
        this.statusMessage = message == null ? LocalizedText.Message.empty() : message;
        this.statusTone = tone;
    }

    private void setStatus(String message, MenuPage.Tone tone) {
        setStatus(LocalizedText.Message.literal(message), tone);
    }

    private void clearStatus() {
        this.status = "";
        this.statusMessage = LocalizedText.Message.empty();
    }

    private String currentStatus() {
        return !status.isEmpty() ? status : statusMessage.resolve(messages);
    }

    @Override
    public void enter(SceneContext ctx) {
        context = ctx;
        if (messages == null && ctx.messages() != null) {
            // Only adopt ctx.messages() when it carries a real catalog (not an empty test stub).
            if (!"mod.name".equals(ctx.messages().text("mod.name"))) {
                messages = ctx.messages();
                reader = new FullTextReader(messages);
            }
        }
        storage = ctx.storage();
        boolean isolated = isolated();
        // An isolated session cannot reach (or keep) a host directory: its bests live in the
        // scene's own storage. Trusted builds keep the original ghosts directory.
        if (ghostStore == null) ghostStore = isolated ? GhostStore.inStorage(storage) : new GhostStore(ghostsRoot);
        try {
            settings = isolated ? TimeAttackSettings.load(storage)
                    : LegacyTimeAttackSettings.loadOrImport(storage, legacyConfigDirectory);
            if (settings.pendingPublication()) {
                setStatus(LocalizedText.Message.of("menu.status.previous_save_pending",
                        "Previous settings active - save pending"), MenuPage.Tone.WARNING);
            }
        } catch (java.io.IOException failure) {
            setStatus(LocalizedText.Message.of("menu.status.previous_import_failed",
                    "Previous settings could not be imported"), MenuPage.Tone.WARNING);
            settings = TimeAttackSettings.load(storage);
        }
        settings.setBuildDefaultMaster(buildDefaultMaster);
        joinInvite = "";
        session = new RaceSession(identityDir, ghostStore, settings, storage,
                (spec, host) -> ctx.gameplay().launch(spec, host), this::newRuntime, System::currentTimeMillis);
        session.setMessages(messages);
        // Every join (Hello) and lobby entry announces the look the settings hold for that game/character.
        session.setLookSource(settings::appearanceFor);
        session.setChatPreferenceSource(ctx::censorMultiplayerProfanity, ctx::multiplayerChatDisabled);
        // Each room's lobby is a short level of its game, playing behind the lobby menu.
        session.setLobbyLauncher((spec, host) -> ctx.gameplay().launchBehind(spec, host));
        List<String> games = ctx.gameplay().availableGames().stream()
                .filter(game -> !TimeAttackTrackCatalog.eligibleFor(game).isEmpty()).toList();
        if (!games.isEmpty()) {
            state = new TimeAttackMenuState(games, games.get(0), ghostStore, poolChoices(),
                    onlineRacingSupported());
        }
        // A new player names themselves before anything else. Profiles from before names were
        // asked for (an identity but no name) keep racing under their identity prefix. Only
        // other racers see the name, so a solo-only host (Android, an isolated session) never asks.
        if (state != null && onlineRacingSupported() && settings.displayName().isEmpty()
                && !Files.exists(identityDir.resolve(IDENTITY_KEY_FILE))) {
            namePrompt = TextEntry.name(t("menu.prompt.choose_name.title", "CHOOSE YOUR NAME"), "")
                    .withMessages(messages)
                    .withPrompt(t("menu.prompt.choose_name.body", "Other racers see it. Any script works."));
        }
    }

    /** True in the isolated worker: solo only, no network, no host paths. */
    private static boolean isolated() {
        return Boolean.getBoolean("openggf.isolatedSession");
    }

    /** The menu's vote-pool row, backed by the saved custom pools and the per-game choice. */
    private TimeAttackMenuState.PoolChoices poolChoices() {
        return new TimeAttackMenuState.PoolChoices() {
            @Override public List<String> names(String gameId) {
                return settings.votePools(gameId).stream().map(VotePool::name).toList();
            }
            @Override public String chosen(String gameId) { return settings.votePoolChoice(gameId); }
            @Override public void choose(String gameId, String name) {
                settings.setVotePoolChoice(gameId, name);
                settingsChanged();
            }
            @Override public List<String> keys(String gameId, String name) {
                return name.isEmpty() ? VoteTrackPools.forGame(gameId)
                        : settings.votePool(gameId, name).map(pool -> VoteTrackPools.keysOf(gameId, pool))
                                .orElseGet(() -> VoteTrackPools.forGame(gameId));
            }
        };
    }

    /** The vote pool a room hosted for {@code gameId} carries: the chosen custom pool or the default. */
    private List<String> hostedVotePool(String gameId) {
        String chosen = state.currentPoolName();
        return chosen.isEmpty() ? VoteTrackPools.defaultFor(gameId, state.raceMode())
                : settings.votePool(gameId, chosen).map(pool -> VoteTrackPools.keysOf(gameId, pool))
                        .orElseGet(() -> VoteTrackPools.forGame(gameId));
    }

    private TimeAttackRuntime newRuntime() {
        // Isolated solo runs race without a player identity (it names online racers only).
        TimeAttackRuntime run = new TimeAttackRuntime(ghostStore, isolated() ? null : identityDir, () -> false);
        run.setMessages(messages);
        run.setRetryKey(settings::retryKey);
        run.setLookSource(settings::appearanceFor);
        // The run plays through the launched game's own sound driver.
        run.setSfxPlayer(id -> context.audio().playSfx(id));
        return run;
    }

    @Override
    public void update(SceneContext ctx) {
        session.poll();
        syncViews();
        ViewInput input = ViewInput.of(ctx);
        keys = MenuPage.Keys.of(input, keys);
        if (session.state() != RaceSession.State.IDLE && session.state() != RaceSession.State.CONNECTING) reader.close();
        if (accessView != null) {
            accessView.update(input);
            return;
        }
        if (codeEditor != null) {
            switch (codeEditor.update(input)) {
                case ACCEPTED -> {
                    String code = codeEditor.text();
                    codeEditor.clear();
                    codeEditor = null;
                    session.joinCode(code);
                }
                case CANCELLED -> { codeEditor.clear(); codeEditor = null; }
                case NONE -> { }
            }
            return;
        }
        if (session.state() == RaceSession.State.PASSWORD_REQUIRED) {
            updatePassword(input);
            return;
        }
        if (passwordEditor != null) { passwordEditor.clear(); passwordEditor = null; }
        switch (session.state()) {
            case CONNECTING -> {
                if (reader.handle(input, this::detailsText)) return;
                if (input.back()) {
                    session.cancel();
                }
                return;
            }
            case BROWSING -> {
                if (browser != null) browser.update(input);
                return;
            }
            case LOBBY -> {
                if (lobby != null) updateLobby(input);
                return;
            }
            case RACING -> {
                return;
            }
            case IDLE, PASSWORD_REQUIRED -> { }
        }
        if (state == null) {
            if (reader.handle(input, this::detailsText)) return;
            if (input.back() || input.accept()) {
                ctx.exitToMasterTitle();
            }
            return;
        }
        if (namePrompt != null) {
            switch (namePrompt.update(input)) {
                case ACCEPTED -> {
                    settings.setDisplayName(namePrompt.acceptedName());
                    namePrompt = null;
                    settingsChanged();
                }
                case CANCELLED -> ctx.exitToMasterTitle(); // no skipping: the prompt returns next time
                case NONE -> { }
            }
            return;
        }
        if (settingsView != null) {
            settingsView.update(input);
            if (settingsView.consumeCloseRequested()) {
                settingsView = null;
            }
            return;
        }
        if (poolEditor != null) {
            poolEditor.update(input);
            if (poolEditor.consumeCloseRequested()) {
                poolEditor = null;
            }
            return;
        }
        if (inviteEditor != null) {
            switch (inviteEditor.update(input)) {
                case ACCEPTED -> {
                    joinInvite = inviteEditor.text().strip();
                    inviteEditor.clear();
                    inviteEditor = null;
                }
                case CANCELLED -> { inviteEditor.clear(); inviteEditor = null; }
                case NONE -> { }
            }
            return;
        }
        if (reader.handle(input, this::detailsText)) return;
        updateMenu(ctx, input);
    }

    @FunctionalInterface
    private interface CreateRoom {
        void create(RoomAccessPolicy policy, RoomPassword password);
    }

    private void openAccess(RoomAccessView.Route route, CreateRoom create) {
        accessView = new RoomAccessView(route, new RoomAccessView.Actions() {
            @Override public void create(boolean privateRoom, boolean membersCanInvite, String password) {
                accessView.close();
                accessView = null;
                RoomAccessPolicy policy = new RoomAccessPolicy(privateRoom ? RoomAccessPolicy.Mode.PRIVATE
                        : RoomAccessPolicy.Mode.PUBLIC, membersCanInvite);
                try (RoomPassword secret = privateRoom ? RoomPassword.of(password) : null) {
                    create.create(policy, secret);
                }
            }
            @Override public void cancelled() { accessView.close(); accessView = null; }
        }, this::cue, messages);
    }

    private void updatePassword(ViewInput input) {
        if (passwordEditor == null) {
            RaceSession.PasswordPrompt prompt = session.passwordPrompt();
            String identity = prompt == null ? "" : prompt.hostIdentity();
            if (identity != null && identity.length() > 12) identity = identity.substring(0, 12);
            String hostId = identity == null ? t("menu.prompt.room_password.host_unavailable", "unavailable") : identity;
            passwordEditor = TextEntry.password(t("menu.prompt.room_password.title", "ROOM PASSWORD"))
                    .withMessages(messages)
                    .withPrompt(t("menu.prompt.room_password.body", Map.of("hostId", hostId),
                            "This room is private. Host ID " + hostId));
        }
        switch (passwordEditor.update(input)) {
            case ACCEPTED -> {
                try (RoomPassword password = RoomPassword.of(passwordEditor.text())) {
                    passwordEditor.clear();
                    passwordEditor = null;
                    joinInvite = "";
                    session.submitPassword(password);
                } catch (IllegalArgumentException invalid) {
                    passwordEditor.withPrompt(t("menu.prompt.password_length",
                            "Use 15 to 128 characters. Nothing is trimmed."));
                }
            }
            case CANCELLED -> {
                passwordEditor.clear();
                passwordEditor = null;
                joinInvite = "";
                session.cancel();
            }
            case NONE -> { }
        }
    }

    private void clearEditors() {
        if (accessView != null) accessView.close();
        accessView = null;
        if (codeEditor != null) codeEditor.clear();
        codeEditor = null;
        if (passwordEditor != null) passwordEditor.clear();
        passwordEditor = null;
        if (inviteEditor != null) inviteEditor.clear();
        inviteEditor = null;
    }

    @Override
    public void focusLost(SceneContext ctx) {
        if (accessView != null) accessView.focusLost();
        if (codeEditor != null) { codeEditor.clear(); codeEditor = null; }
        if (passwordEditor != null) passwordEditor.clear();
        if (inviteEditor != null) { inviteEditor.clear(); inviteEditor = null; }
        joinInvite = "";
        if (invites != null) invites.focusLost();
    }

    /**
     * The lobby menu, over the lobby level when it plays. Once ready, Start or Enter on the
     * lobby's own page hides the menu and hands the controller to the character; pressing it
     * again brings the menu back, like a pause menu. While hidden the menu takes no input.
     */
    private void updateLobby(ViewInput input) {
        if (invites != null) {
            invites.poll(context.clipboard());
            if (invites.isOpen()) {
                invites.update(input, context.mouse(), context.clipboard());
                return;
            }
        }
        boolean overLevel = session.lobbyRunActive();
        lobby.setLevelBehind(overLevel);
        if (overLevel && !session.lobbyMenuShown()) {
            if (input.start()) {
                session.setLobbyMenuShown(true);
                cue(MenuCue.CONFIRM);
            }
            return;
        }
        if (overLevel && input.start() && lobby.isOnMainPage()
                && session.coordinator().session().isLocalReady() && !lobby.opensDetails(input)) {
            session.setLobbyMenuShown(false);
            cue(MenuCue.CONFIRM);
            return;
        }
        lobby.update(input);
    }

    private void updateMenu(SceneContext ctx, ViewInput input) {
        if (input.back()) {
            ctx.exitToMasterTitle();
            return;
        }
        List<TimeAttackMenuState.Row> fields = state.visibleRows();
        int count = fields.size() + (joining() ? 1 : 0) + 2; // invite, action and settings
        if (input.up()) focus = Math.floorMod(focus - 1, count);
        if (input.down()) focus = (focus + 1) % count;
        if (focus < fields.size()) {
            int selected = fields.indexOf(state.focusedRow());
            if (focus != selected) state.moveFocus(focus - selected);
            boolean left = input.left();
            boolean right = input.right();
            if (left) state.adjust(-1);
            if (right) state.adjust(1);
            // A change of game, track, mode or pool can add or remove rows before confirm.
            if (left || right) fields = state.visibleRows();
        }
        int rows = fields.size();
        int inviteRow = joining() ? rows : -1;
        int go = rows + (joining() ? 1 : 0);
        int settingsRow = go + 1;
        focus = Math.min(focus, settingsRow);
        if (input.accept()) {
            if (focus == go) {
                state.pressGo();
            } else if (focus == inviteRow) {
                inviteEditor = new TextEntry(t("menu.prompt.lan_invite.title", "LAN INVITE"),
                        joinInvite, TimeAttackSettings.MAX_TEXT_LENGTH, INVITE_CHARACTERS).masked()
                        .withMessages(messages)
                        .withPrompt(t("menu.prompt.lan_invite.body",
                                "Type the invite the host shared, with HOST_IP replaced. It stays hidden."));
            } else if (focus == settingsRow) {
                settingsView = new SettingsView(settings, this::settingsChanged, this::cue,
                        state.currentGameId(), state.currentCharacter(),
                        stockLine(state.currentGameId(), state.currentCharacter()), messages);
            } else if (focus < rows && fields.get(focus) == TimeAttackMenuState.Row.POOL) {
                poolEditor = new VotePoolEditorView(settings, state.currentGameId(), state.raceMode(),
                        this::settingsChanged, this::cue, messages);
            } else {
                focus = Math.min(focus + 1, go);
            }
        }
        TimeAttackLaunchRequest request = state.consumeLaunchRequest();
        if (request != null) {
            start(ctx, request);
        }
    }

    private void start(SceneContext ctx, TimeAttackLaunchRequest request) {
        TimeAttackMenuState.Mode mode = state.mode();
        if (mode == TimeAttackMenuState.Mode.SOLO) {
            launch(ctx, request);
            return;
        }
        if (mode == TimeAttackMenuState.Mode.JOIN_LAN && joinInvite.isBlank()) {
            setStatus(LocalizedText.Message.of("menu.status.enter_lan_invite",
                    "Enter the host's LAN invite first"), MenuPage.Tone.WARNING);
            return;
        }
        Optional<String> fingerprint = ctx.gameplay().determinismFingerprint(request.gameId());
        if (fingerprint.isEmpty()) {
            String g = request.gameId().toUpperCase(java.util.Locale.ROOT);
            setStatus(LocalizedText.Message.of("menu.status.rom_unavailable", Map.of("game", g),
                    "The " + g + " ROM is not available for racing"), MenuPage.Tone.WARNING);
            return;
        }
        List<String> votePool = hostedVotePool(request.gameId());
        if (mode != TimeAttackMenuState.Mode.JOIN_LAN) {
            Optional<LocalizedText.Message> rejected = VoteTrackPools.rejectionMessage(request.gameId(), votePool,
                    state.lockedCharacter(), state.raceMode());
            if (rejected.isPresent()) {
                setStatus(rejected.get(), MenuPage.Tone.WARNING);
                return;
            }
        }
        clearStatus();
        RaceSession.RoundSetup setup = new RaceSession.RoundSetup(request.gameId(), request.zone(),
                request.act(), request.character(), state.characterPolicy(), state.lockedCharacter(),
                state.windowSeconds(), votePool, request.kind(), state.competitionSettings());
        switch (mode) {
            case HOST_LAN -> openAccess(settings.masterAddress().isPresent()
                            ? RoomAccessView.Route.DIRECT : RoomAccessView.Route.LAN_ONLY,
                    (policy, password) -> session.hostLan(setup, fingerprint.get(), policy, password));
            case JOIN_LAN -> {
                session.joinLan(joinInvite, request.character(), fingerprint.get());
                joinInvite = "";
            }
            case BROWSE -> session.browse(setup, fingerprint.get());
            case SOLO -> { }
        }
    }

    private void launch(SceneContext ctx, TimeAttackLaunchRequest request) {
        lastSoloRequest = request;
        TimeAttackRuntime run = newRuntime();
        run.armForLaunch(request);
        RunHandle handle = ctx.gameplay().launch(run.runSpec(), run);
        run.attachHandle(handle);
        runtime = run;
        clearStatus();
    }

    /** Creates, keeps or drops the browser and lobby views to match the session. */
    private void syncViews() {
        LocalizedText.Message notice = session.consumeNoticeMessage();
        RaceSession.State current = session.state();
        boolean browsing = current == RaceSession.State.BROWSING || session.connectingFromBrowser();
        if (browsing && browser == null && session.roomDirectory() != null) {
            browser = new ServerBrowserView(session.roomDirectory(), session.browseGameId(),
                    new ServerBrowserView.Actions() {
                        @Override public void join(ControlMessage.RoomSummary room) { session.joinMasterRoom(room); }
                        @Override public void create(String routing) {
                            openAccess(RoomAccessView.Route.valueOf(routing),
                                    (policy, password) -> session.createMasterRoom(routing, policy, password));
                        }
                        @Override public void joinCode() {
                            codeEditor = new TextEntry(t("menu.prompt.join_code.title", "JOIN BY CODE"),
                                    "", 32, " -").masked()
                                    .withMessages(messages)
                                    .withPrompt(t("menu.prompt.join_code.body",
                                            "Six characters. Uses your selected master."));
                        }
                        @Override public void back() { session.leave(); }
                    }, this::cue, System::currentTimeMillis, settings.chatMode(), messages);
        } else if (!browsing && browser != null) {
            browser.deactivate();
            browser = null;
        }
        boolean inRoom = current == RaceSession.State.LOBBY || current == RaceSession.State.RACING;
        if (current == RaceSession.State.RACING && invites != null) invites.dismiss();
        if (inRoom && (lobby == null || lobbyCoordinator != session.coordinator())) {
            RaceSession raceSession = session;
            lobby = new RaceLobbyView(session.coordinator(), session.isHosting(), session.roundConfig(),
                    null, session::leave, this::cue,
                    () -> {
                        String game = raceSession.roundConfig() == null ? null : raceSession.roundConfig().gameId();
                        return new ProfileView(settings, game, raceSession.character(),
                                stockLine(game, raceSession.character()), this::settingsChanged, this::cue, messages);
                    }, messages);
            if (invites != null) invites.close();
            invites = new LobbyInviteController(session.coordinator(), session.isHosting(),
                    session::manualInviteFallback, this::cue, System::currentTimeMillis, messages);
            lobby.setCompetitionSource(raceSession.coordinator()::competitionHudState);
            // An official room is listed for everyone and has no host to issue invites.
            if (session.inOfficialRoom()) lobby.setOfficialRoom(System::currentTimeMillis);
            else lobby.setInviteAction(invites::open);
            lobby.setReadyRuleListener(rule -> {
                settings.setReadyRule(rule);
                settingsChanged();
            });
            lobby.setChatModeListener(mode -> {
                settings.setChatMode(mode);
                settingsChanged();
            });
            lobbyCoordinator = session.coordinator();
        } else if (!inRoom) {
            if (invites != null) invites.close();
            invites = null;
            lobby = null;
            lobbyCoordinator = null;
        }
        if (!notice.isEmpty()) {
            if (browser != null && current == RaceSession.State.BROWSING) {
                browser.showStatus(notice);
            } else if (lobby != null && inRoom) {
                lobby.showStatus(notice);
            } else {
                setStatus(notice, MenuPage.Tone.WARNING);
            }
        }
    }

    /**
     * The character's stock palette line as Mega Drive colour words, read through the ROM pipeline,
     * or null when that game's ROM art is unavailable.
     */
    private int[] stockLine(String gameId, String character) {
        if (context == null || gameId == null || character == null) return null;
        // The scene ROM path has no KiS2 Knuckles line; it would return the Sonic/Tails one.
        if (gameId.equals("s2") && character.equalsIgnoreCase("knuckles")) return null;
        SceneRomArt rom = context.art().rom(gameId);
        return stockLineFrom(rom == null ? null : rom.characterPalette(character));
    }

    /**
     * A ROM palette line as colour words, or null when there is none. The scene's ROM art answers
     * transparent zeros when its game has no character palette loaded: that is no line at all, not
     * sixteen black entries, and the profile page then says it cannot show the ROM colours.
     */
    static int[] stockLineFrom(int[] argb) {
        if (argb == null || argb.length < 16) return null;
        boolean any = false;
        for (int i = 1; i < 16; i++) any |= (argb[i] >>> 24) != 0;
        if (!any) return null;
        int[] line = new int[16];
        for (int i = 0; i < 16; i++) line[i] = PlayerAppearance.fromRgb(argb[i] & 0xFFFFFF);
        return line;
    }

    private void settingsChanged() {
        settings.save(storage);
        String id = settings.publicationNoticeId();
        setStatus(id.isEmpty() ? LocalizedText.Message.empty()
                        : LocalizedText.Message.of(id, settings.publicationNotice()),
                "settings.pub.saved".equals(id) ? MenuPage.Tone.GOOD : MenuPage.Tone.WARNING);
        session.settingsChanged();
    }

    /**
     * True while a text field is focused (LAN invite, chat, display name, port, master URL), so
     * the engine holds back its global keyboard shortcuts while the player types.
     */
    @Override
    public boolean capturesTextInput() {
        if (session == null) {
            return false;
        }
        // The access form claims the keyboard only while its password field is edited; the
        // claim hides the arrows from the form's own navigation.
        if (codeEditor != null) return true;
        if (accessView != null) return accessView.isEditingText();
        return switch (session.state()) {
            case LOBBY -> invites != null && invites.isEditingText() || lobby != null && lobby.isEditingText();
            case IDLE -> namePrompt != null || inviteEditor != null
                    || (settingsView != null && settingsView.isEditingText())
                    || (poolEditor != null && poolEditor.isEditingText());
            case PASSWORD_REQUIRED -> true;
            case BROWSING -> false;
            case CONNECTING, RACING -> false;
        };
    }

    /**
     * Menu feedback. Title-entry scenes open without a loaded game, so there is no sound driver
     * whose effect IDs the cues could play; views still report them so their actions are testable.
     */
    private void cue(MenuCue cue) {
    }

    @Override
    public void resumed(SceneContext ctx, RunEndReason reason) {
        context = ctx;
        session.setChatPreferenceSource(ctx::censorMultiplayerProfanity, ctx::multiplayerChatDisabled);
        session.flushPendingPublications();
        // Polling here launches the next run (the round after the lobby level, the lobby level
        // after a round) before the screen fades back in, so the hand-over stays black.
        if (session.lobbyRunEnded(reason)) {
            session.poll();
            syncViews();
            return;
        }
        if (session.state() == RaceSession.State.RACING) {
            session.runEnded();
            if (reason == RunEndReason.LOAD_FAILED && lobby != null) {
                lobby.showStatus(LocalizedText.Message.of("menu.status.round_load_failed",
                        "The round could not be loaded"));
            }
            session.poll();
            return;
        }
        TimeAttackRuntime ended = runtime;
        runtime = null;
        // A solo arena restarts by leaving and launching the same race again.
        if (ended != null && ended.consumeRelaunchRequested() && lastSoloRequest != null
                && reason == RunEndReason.LEFT) {
            launch(ctx, lastSoloRequest);
            return;
        }
        // A solo arena leaves on its own once its finish has been shown.
        boolean finished = ended != null && ended.consumeLastRunFinished();
        switch (reason) {
            case ACT_COMPLETED -> setStatus(LocalizedText.Message.of("menu.status.run_complete", "Run complete"),
                    MenuPage.Tone.GOOD);
            case LEFT -> {
                if (finished) setStatus(LocalizedText.Message.of("menu.status.run_complete", "Run complete"),
                        MenuPage.Tone.GOOD);
                else setStatus(LocalizedText.Message.empty(), MenuPage.Tone.WARNING);
            }
            case ABORTED -> setStatus(LocalizedText.Message.empty(), MenuPage.Tone.WARNING);
            case LOAD_FAILED -> setStatus(LocalizedText.Message.of("menu.status.route_load_failed",
                    "The route could not be loaded"), MenuPage.Tone.WARNING);
        }
        if (state != null) {
            state.refreshGhostSummary();
        }
    }

    @Override
    public void exit(SceneContext ctx) {
        clearEditors();
        joinInvite = "";
        if (invites != null) invites.close();
        if (browser != null) {
            browser.deactivate();
        }
        if (session != null) {
            session.close();
        }
    }

    @Override
    public void draw(SceneContext ctx, SceneCanvas canvas) {
        if (accessView != null) { accessView.draw(canvas); return; }
        if (codeEditor != null) { codeEditor.draw(canvas); return; }
        if (session.state() == RaceSession.State.PASSWORD_REQUIRED) {
            if (passwordEditor != null) passwordEditor.draw(canvas);
            else drawConnecting(canvas);
            return;
        }
        if (invites != null && invites.isOpen()) { invites.draw(canvas); return; }
        switch (session.state()) {
            case CONNECTING -> {
                drawConnecting(canvas);
                return;
            }
            case BROWSING -> {
                if (browser != null) browser.draw(canvas);
                else drawConnecting(canvas);
                return;
            }
            case LOBBY, RACING -> {
                if (lobby == null) drawConnecting(canvas);
                else if (!session.lobbyRunActive()) lobby.draw(canvas);
                else if (session.lobbyMenuShown()) lobby.draw(new OverLevelCanvas(canvas));
                else drawPlayHint(canvas);
                return;
            }
            case IDLE, PASSWORD_REQUIRED -> { }
        }
        if (namePrompt != null && state != null) {
            namePrompt.withTitle(t("menu.prompt.choose_name.title", "CHOOSE YOUR NAME"))
                    .withPrompt(t("menu.prompt.choose_name.body", "Other racers see it. Any script works."));
            namePrompt.draw(canvas);
            return;
        }
        if (settingsView != null) {
            settingsView.draw(canvas);
            return;
        }
        if (poolEditor != null) {
            poolEditor.draw(canvas);
            return;
        }
        if (inviteEditor != null) {
            inviteEditor.draw(canvas);
            return;
        }
        drawMenu(canvas);
    }

    /** The lobby level with the menu hidden: only a reminder of how to bring it back. */
    private void drawPlayHint(SceneCanvas canvas) {
        String key = keys.start();
        java.util.List<MenuPage.Hint> hint = java.util.List.of(MenuPage.hint(key, t("menu.hint.lobby_menu", "Lobby menu")));
        int width = MenuPage.hintsWidth(canvas, hint);
        int x = canvas.width() - 8 - width;
        canvas.fill(x - 4, 205, width + 8, 15, 0xC002081C);
        MenuPage.hints(canvas, x, 207, hint, MenuPage.TEXT);
    }

    private void drawConnecting(SceneCanvas canvas) {
        if (reader.draw(canvas)) return;
        String sub = t("menu.connecting", "Connecting");
        MenuPage.page(canvas, t("menu.title", "TIME ATTACK"), null, sub);
        int width = canvas.width();
        MenuPage.notice(canvas, MenuPage.Tone.INFO, session.status(), 14, MenuPage.bodyTop(sub) + 6, width - 28, lang());
        MenuPage.footerWithDetails(canvas, keys, "", MenuPage.TEXT,
                java.util.List.of(MenuPage.hint(keys.back(), t("common.cancel", "Cancel"))), messages);
    }

    /** Field rows that fit above the button, the Settings row and the status line. */
    private static final int MENU_FIELD_ROWS = 8;
    private int menuFirst;

    private void drawMenu(SceneCanvas canvas) {
        if (reader.draw(canvas)) return;
        int width = canvas.width();
        String title = t("menu.title", "TIME ATTACK");
        if (state == null) {
            String emptySub = t("menu.subtitle.empty", "Race a route against your best");
            MenuPage.page(canvas, title, null, emptySub);
            int y = MenuPage.bodyTop(emptySub) + 6;
            MenuPage.icon(canvas, MenuPage.Tone.INFO, 14, y + 3);
            String heading = t("menu.empty.heading", "No games to race yet");
            LocalizedText.drawBody(canvas, heading, 24, y, MenuPage.TEXT);
            MenuPage.paragraph(canvas, t("menu.empty.body", "Add your games from the title screen, then come back."),
                    24, y + LocalizedText.bodyHeight(heading) + 2, width - 38, 3, MenuPage.MUTED, lang());
            MenuPage.footerWithDetails(canvas, keys, "", MenuPage.TEXT,
                    java.util.List.of(MenuPage.hint(keys.back(), t("menu.hint.title", "Title"))), messages);
            return;
        }
        String sub = subtitle();
        MenuPage.page(canvas, title, MenuPage.gameName(state.currentGameId()), sub);
        int menuTop = MenuPage.bodyTop(sub) - 2;
        java.util.List<TimeAttackMenuState.Row> rows = state.visibleRows();
        java.util.List<String> labels = new java.util.ArrayList<>();
        for (TimeAttackMenuState.Row row : rows) labels.add(label(row));
        if (joining()) labels.add(t("menu.row.invite", "Invite"));
        int valueX = MenuPage.MARGIN + 6 + MenuPage.labelColumn(canvas, labels);
        int rowH = MenuPage.rowHeight(labels.toArray(String[]::new));
        String action = switch (state.mode()) {
            case SOLO -> t("menu.action.start_run", "START RUN");
            case HOST_LAN -> t("menu.action.create_lan", "CREATE LAN ROOM");
            case JOIN_LAN -> t("menu.action.join_lan", "JOIN LAN ROOM");
            case BROWSE -> t("menu.action.browse_rooms", "BROWSE ROOMS");
        };
        int buttonH = MenuPage.buttonHeight(action);
        int gap = rowH > MenuPage.ROW_H ? 2 : 3;
        int fixedBelow = (joining() ? rowH : 0) + gap + buttonH + gap + rowH + gap + rowH;
        int visibleFields = Math.max(1, Math.min(MENU_FIELD_ROWS, (MenuPage.FOOTER_Y - 1 - menuTop - fixedBelow) / rowH));
        int y = menuTop;
        int index = 0;
        menuFirst = MenuPage.scrollFirst(menuFirst, focus, rows.size(), visibleFields);
        for (TimeAttackMenuState.Row row : rows) {
            if (index >= menuFirst && index < menuFirst + visibleFields) {
                String displayed = value(row);
                MenuPage.field(canvas, y, rowH, valueX, label(row), displayed, MenuPage.TEXT, focus == index, true);
                if (focus == index) MenuPage.fieldBadges(canvas, y, rowH, valueX, displayed,
                        state.focusBadges(row, messages));
                y += rowH;
            }
            index++;
        }
        MenuPage.scrollbar(canvas, width - MenuPage.MARGIN - 3, menuTop, Math.min(rows.size(), visibleFields)
                * rowH, menuFirst, visibleFields, rows.size());
        if (joining()) {
            boolean set = !joinInvite.isBlank();
            String inviteVal = set ? "   " + t("menu.value.invite_entered", "Entered")
                    : t("menu.value.invite_not_entered", "Not entered");
            int x = MenuPage.field(canvas, y, rowH, valueX, t("menu.row.invite", "Invite"), inviteVal,
                    set ? MenuPage.TEXT : MenuPage.DIM, focus == index, false);
            if (set) MenuPage.lock(canvas, x, y + Math.max(3, (rowH - 8) / 2), MenuPage.CYAN);
            y += rowH;
            index++;
        }
        y += gap;
        MenuPage.button(canvas, MenuPage.MARGIN, y, width - 2 * MenuPage.MARGIN, action, focus == index, true);
        y += buttonH + gap;
        index++;
        MenuPage.action(canvas, y, rowH, t("menu.row.settings", "Settings"), focus == index, true);
        y += rowH + gap;
        String activeStatus = currentStatus();
        int lines = Math.max(1, (MenuPage.FOOTER_Y - 1 - y) / rowH);
        if (!activeStatus.isEmpty()) {
            MenuPage.icon(canvas, statusTone, 14, y + Math.max(3, (rowH - 7) / 2));
            MenuPage.paragraph(canvas, activeStatus, 24, y, width - 38, lines, MenuPage.colour(statusTone), lang());
        } else {
            String summary = state.bestExists()
                    ? t("menu.ghost.summary_saved", Map.of("count", state.importCount()),
                            "Best ghost saved   Imported ghosts: " + state.importCount())
                    : t("menu.ghost.summary_none", Map.of("count", state.importCount()),
                            "No best ghost yet   Imported ghosts: " + state.importCount());
            LocalizedText.drawBody(canvas, LocalizedText.fitBody(canvas, summary, width - 28, lang()), 14, y,
                    MenuPage.DIM);
        }
        MenuPage.footerWithDetails(canvas, keys, "", MenuPage.TEXT, menuHints(rows), messages);
    }

    /** A field row's value as the menu shows it (the details page repeats it). */
    private String value(TimeAttackMenuState.Row row) {
        return switch (row) {
            case GAME -> MenuPage.gameName(state.currentGameId());
            case ZONE -> state.currentTrack() == null ? t("menu.value.no_tracks", "No tracks")
                    : "ARENAS".equals(state.currentZoneName()) ? t("common.arenas", "Arenas")
                    : MenuPage.words(state.currentZoneName());
            case TRACK -> state.currentTrack() == null ? t("menu.value.no_tracks", "No tracks")
                    : MenuPage.words(state.currentTrack().label());
            case CHARACTER -> state.currentCharacter() == null ? t("common.none", "None")
                    : MenuPage.words(state.currentCharacter().toUpperCase(java.util.Locale.ROOT));
            case MODE -> switch (state.mode()) {
                case SOLO -> t("mode.solo", "Solo");
                case HOST_LAN -> t("mode.host_lan", "Host a LAN room");
                case JOIN_LAN -> t("mode.join_lan", "Join a LAN room");
                case BROWSE -> t("mode.browse", "Browse online rooms");
            };
            case POLICY -> {
                if (state.characterPolicy().equals("OPEN")) yield t("menu.value.any_character", "Any character");
                String ch = MenuPage.words(state.currentCharacter().toUpperCase(java.util.Locale.ROOT));
                yield t("menu.value.only_character", Map.of("character", ch), "Only " + ch);
            }
            case WINDOW -> {
                int mins = state.windowSeconds() / 60;
                yield t("common.minutes_count", Map.of("count", mins), mins + (mins == 1 ? " minute" : " minutes"));
            }
            case POOL -> state.currentPoolName().isEmpty() ? t("common.default", "Default") : state.currentPoolName();
            case RACE_MODE, MONITORS, CUTOFF, START_IN, LAPS, ITEMS -> state.settingValue(row, messages);
        };
    }

    /** The page's subtitle for the chosen mode. */
    private String subtitle() {
        return switch (state.mode()) {
            case SOLO -> t("menu.subtitle.solo", "Race the route against your best ghost");
            case HOST_LAN -> settings.masterAddress().isPresent()
                    ? t("menu.subtitle.host_lan_master", "The master can list a public room")
                    : t("menu.subtitle.host_lan", "Open a room for players on your network");
            case JOIN_LAN -> t("menu.subtitle.join_lan", "Join a room with the host's LAN invite");
            case BROWSE -> t("menu.subtitle.browse", "Find rooms on the master server");
        };
    }

    private String label(TimeAttackMenuState.Row row) {
        return switch (row) {
            case GAME -> t("menu.row.game", "Game");
            case ZONE -> t("menu.row.zone", "Zone");
            case TRACK -> t("menu.row.track", "Track");
            case CHARACTER -> t("menu.row.character", "Character");
            case MODE -> t("menu.row.mode", "Mode");
            case POLICY -> t("menu.row.policy", "Characters");
            case WINDOW -> t("menu.row.window", "Round length");
            case POOL -> t("menu.row.pool", "Vote pool");
            case RACE_MODE, MONITORS, CUTOFF, START_IN, LAPS, ITEMS -> TimeAttackMenuState.settingLabel(row, messages);
        };
    }

    /** What the keys do on the focused row (accept on a field row moves to the next row). */
    private java.util.List<MenuPage.Hint> menuHints(List<TimeAttackMenuState.Row> fields) {
        String confirm = keys.confirm();
        java.util.List<MenuPage.Hint> hints = new java.util.ArrayList<>();
        hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.choose", "Choose")));
        int go = fields.size() + (joining() ? 1 : 0);
        if (focus < fields.size()) {
            boolean pool = fields.get(focus) == TimeAttackMenuState.Row.POOL;
            hints.add(MenuPage.hint(MenuPage.ARROWS_LR,
                    pool ? t("menu.hint.pool", "Pool") : t("common.change", "Change")));
            hints.add(MenuPage.hint(confirm,
                    pool ? t("menu.hint.edit_pools", "Edit pools") : t("common.next", "Next")));
        } else if (focus < go) {
            hints.add(MenuPage.hint(confirm, t("menu.hint.edit_invite", "Edit invite")));
        } else if (focus == go) {
            hints.add(MenuPage.hint(confirm, switch (state.mode()) {
                case SOLO -> t("menu.hint.start", "Start");
                case HOST_LAN -> t("menu.hint.create", "Create");
                case JOIN_LAN -> t("menu.hint.join", "Join");
                case BROWSE -> t("menu.hint.browse", "Browse");
            }));
        } else {
            hints.add(MenuPage.hint(confirm, t("common.open", "Open")));
        }
        hints.add(MenuPage.hint(keys.back(), t("menu.hint.title", "Title")));
        return hints;
    }

    private boolean joining() {
        return state != null && state.mode() == TimeAttackMenuState.Mode.JOIN_LAN;
    }

    /** The run being played, or null while the menu is shown (tests). */
    TimeAttackRuntime activeRuntime() {
        return runtime;
    }

    /** The scene's multiplayer session (tests). */
    RaceSession raceSession() {
        return session;
    }

    /** The keys the pages name this tick (tests). */
    MenuPage.Keys keysForTest() {
        return keys;
    }

    /** True while the settings page is open (tests). */
    boolean isShowingSettings() {
        return settingsView != null;
    }

    /** The menu's status line (tests). */
    String status() {
        return currentStatus();
    }

    /** True while the first-run name prompt is shown (tests). */
    boolean isPromptingForName() {
        return namePrompt != null;
    }

    /** The scene's settings (tests). */
    TimeAttackSettings settings() {
        return settings;
    }

    /** The details page for the menu, the connecting page and the no-game page: their complete text. */
    private FullTextReader.Text detailsText() {
        String title = t("menu.title", "TIME ATTACK");
        if (session.state() == RaceSession.State.CONNECTING) {
            return FullTextReader.Text.of(title, t("menu.connecting", "Connecting"))
                    .field(t("menu.details.connection", "Connection"), session.status());
        }
        if (state == null) {
            return FullTextReader.Text.of(title, t("menu.subtitle.empty", "Race a route against your best"))
                    .line(t("menu.empty.details", "No game ROM is available."))
                    .line(t("menu.empty.body", "Add your games from the title screen, then come back."))
                    .field(t("common.status", "Status"), currentStatus());
        }
        FullTextReader.Text text = FullTextReader.Text.of(title, subtitle());
        for (TimeAttackMenuState.Row row : state.visibleRows()) text.field(label(row), value(row));
        if (joining()) text.field(t("menu.row.invite", "Invite"), joinInvite.isBlank()
                ? t("menu.value.invite_not_entered", "Not entered")
                : t("menu.value.invite_entered_details", "Entered (hidden; select Invite to change it)"));
        text.field(t("menu.details.best_ghost", "Best ghost"), state.bestExists()
                ? t("menu.details.best_saved", "Saved") : t("menu.details.best_none", "None yet"));
        text.field(t("menu.details.imported_ghosts", "Imported ghosts"), Integer.toString(state.importCount()));
        text.field(t("common.status", "Status"), currentStatus());
        text.field(t("menu.details.connection", "Connection"), session.status());
        return text;
    }

    List<String> detailsVisibleLines() { return reader.visibleLines(); }

    int detailsFirstLine() { return reader.firstVisibleLine(); }

    /**
     * Rooms, LAN and the master server run on the JDK HTTP and WebSocket client, which Android's
     * runtime does not provide. Only a runtime positively identified as Android (ART reports the
     * Dalvik VM name) races solo; every other runtime, including desktop native images, keeps
     * every online mode. An isolated session has no network, so it races solo too.
     */
    static boolean onlineRacingSupported() {
        return !isolated() && onlineRacingSupported(System.getProperty("java.vm.name"));
    }

    static boolean onlineRacingSupported(String vmName) {
        return !"Dalvik".equals(vmName);
    }
}
