package openggf.timeattack.mp;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.ui.NameFont;
import com.openggf.net.client.ClientRaceSession;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.Protocol;
import com.openggf.net.protocol.ReadyRules;
import com.openggf.net.protocol.ChatMode;
import com.openggf.net.protocol.TrackKey;
import openggf.timeattack.CompetitionHudState;
import openggf.timeattack.ProfileView;
import openggf.timeattack.ui.LocalizedText;
import openggf.timeattack.ui.MenuCue;
import openggf.timeattack.ui.MenuPage;
import openggf.timeattack.ui.FullTextReader;
import openggf.timeattack.ui.LapTimeFormat;
import openggf.timeattack.ui.TextEntry;
import openggf.timeattack.ui.ViewInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The race lobby between rounds, drawn as a Time Attack scene view: the room's players (names in
 * each player's colour, in any script), chat history and private invite actions, the
 * host's START ROUND, chat entry, PROFILE (rename and change look, announced to the room while
 * it is in the lobby), track votes (keys 1-3) and LEAVE ROOM. The network pump and the round launch belong to
 * {@link RaceSession#poll()}, which runs every tick before this view, so an open chat editor or
 * details page can never delay a round start.
 */
public final class RaceLobbyView {
    private static final int BACKGROUND = 0x101830;
    private static final int VALUE = 0xFFFFFFFF;
    private static final int DIM = 0xFF8C8C8C;

    private enum Focus { PLAYERS, HISTORY, READY, START, RESULTS, RULE, CHAT, QUICK_CHAT, CHAT_MODE, PROFILE, INVITE, LEAVE }

    /** The results pages: none, the placement table, or every row's lap splits and notes. */
    private enum ResultsPage { NONE, TABLE, DETAILS }

    private final MultiplayerRaceCoordinator coordinator;
    private final boolean host;
    private final ControlMessage.RoundConfig configuredRound;
    private Runnable inviteAction;
    private final Runnable leaveHandler;
    private final Consumer<MenuCue> cues;
    private final Supplier<ProfileView> profiles;
    private final ModMessages messages;
    private ProfileView profile;
    private Focus focus;
    private int playerPage;
    private int chatPage;
    private TextEntry editor;
    private final QuickChatChooser quickChat = new QuickChatChooser();
    private boolean details;
    /** The shown Room details lines as drawn (label and value per line), for tests. */
    private List<String> detailsShown = List.of();
    /** Room details' first shown line; {@link Integer#MAX_VALUE} opens at the newest message. */
    private int detailsScroll = Integer.MAX_VALUE;
    private int detailsTotal;
    private int detailsVisible = 1;
    /** Hints name controller buttons after a pad press. */
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();
    private LocalizedText.Message notice = LocalizedText.Message.empty();
    private Consumer<ReadyRules> readyRuleChosen = rule -> { };
    private Consumer<ChatMode> chatModeChosen = mode -> { };
    private boolean levelBehind;
    /** The Competition round's display state (lane C fills it); Time Attack rooms read it inactive. */
    private Supplier<CompetitionHudState> competition;
    private ResultsPage resultsPage = ResultsPage.NONE;
    private int resultsScroll;
    private int resultsVisible = 1;
    private int resultsTotal;
    /** An official room's clock (the master starts its rounds); null in a player's room. */
    private LongSupplier officialClock;
    /** When this client first saw a player ready between rounds, for the auto-start estimate. */
    private long officialReadySince = -1;
    /** Players on one page of the roster card, as last drawn; drawing also keeps the page within the roster. */
    private int playersPerPage = 1;

    /**
     * @param shareCode legacy invite argument; sharing uses {@link #setInviteAction(Runnable)}
     */
    public RaceLobbyView(MultiplayerRaceCoordinator coordinator, boolean host,
                         ControlMessage.RoundConfig configuredRound, String shareCode,
                         Runnable leaveHandler, Consumer<MenuCue> cues) {
        this(coordinator, host, configuredRound, shareCode, leaveHandler, cues, null);
    }

    /**
     * @param profiles opens the profile page for the PROFILE action (its SAVE writes the settings);
     *                 null hides the action
     */
    public RaceLobbyView(MultiplayerRaceCoordinator coordinator, boolean host,
                         ControlMessage.RoundConfig configuredRound, String shareCode,
                         Runnable leaveHandler, Consumer<MenuCue> cues, Supplier<ProfileView> profiles) {
        this(coordinator, host, configuredRound, shareCode, leaveHandler, cues, profiles, null);
    }

    public RaceLobbyView(MultiplayerRaceCoordinator coordinator, boolean host,
                         ControlMessage.RoundConfig configuredRound, String shareCode,
                         Runnable leaveHandler, Consumer<MenuCue> cues, Supplier<ProfileView> profiles,
                         ModMessages messages) {
        this.profiles = profiles;
        this.coordinator = Objects.requireNonNull(coordinator, "coordinator");
        this.host = host;
        this.configuredRound = Objects.requireNonNull(configuredRound, "configuredRound");
        this.leaveHandler = Objects.requireNonNull(leaveHandler, "leaveHandler");
        this.cues = Objects.requireNonNull(cues, "cues");
        this.messages = messages;
        this.focus = Focus.READY;
        this.competition = () -> coordinator.hudState().competition();
    }

    private String t(String id, String fallback) { return messages == null ? fallback : messages.text(id); }

    private String t(String id, Map<String, ?> args, String fallback) {
        return messages == null ? fallback : messages.text(id, args);
    }

    private String lang() { return messages == null ? "en" : messages.languageTag(); }

    private String chatModeText(ChatMode mode) {
        if (messages == null) return MenuPage.sentence(mode.label());
        return switch (mode) {
            case FULL_CHAT -> messages.text("chat_mode.full_chat");
            case QUICK_CHAT -> messages.text("chat_mode.quick_chat");
            case OFF -> messages.text("chat_mode.off");
        };
    }

    /** Where the view reads the Competition round's state (by default the coordinator's HUD state). */
    public void setCompetitionSource(Supplier<CompetitionHudState> source) {
        competition = Objects.requireNonNull(source, "source");
    }

    public void setInviteAction(Runnable open) {
        inviteAction = Objects.requireNonNull(open, "open");
    }

    /** Called with the owner's newly chosen ready rule (the scene saves it in the settings). */
    public void setReadyRuleListener(Consumer<ReadyRules> listener) {
        readyRuleChosen = Objects.requireNonNull(listener, "listener");
    }

    /** Saves the owner's requested mode; the display always uses the authoritative reply. */
    public void setChatModeListener(Consumer<ChatMode> listener) {
        chatModeChosen = Objects.requireNonNull(listener, "listener");
    }

    /**
     * Marks the room as official: the master starts its rounds (see {@link OfficialRooms}), so the
     * lobby shows when the next one starts instead of a host, and {@code clockMillis} times the
     * estimate from when this client saw the first player ready.
     */
    public void setOfficialRoom(LongSupplier clockMillis) {
        officialClock = Objects.requireNonNull(clockMillis, "clockMillis");
    }

    /** The view is drawn over the lobby level: its hint says how to play once ready. */
    public void setLevelBehind(boolean behind) {
        levelBehind = behind;
    }

    /**
     * True on the lobby's own page (no chat editor, profile or details page open): only there do
     * Start and Enter toggle between the menu and the character.
     */
    public boolean isOnMainPage() {
        return profile == null && editor == null && !details && !quickChat.isOpen()
                && resultsPage == ResultsPage.NONE;
    }

    /**
     * Room details' keys on the main page: the details key (F1, or R3 on a controller) anywhere, and
     * the chat card's Tab shortcut, which works even when Enter belongs to Play.
     */
    public boolean opensDetails(ViewInput input) {
        return isOnMainPage() && (input.details() || focus == Focus.HISTORY && input.keyPressed(SceneKeys.TAB));
    }

    /** Opens Room details: from the chat card at its newest message, otherwise at the room's facts. */
    private void openDetails(boolean newest) {
        details = true;
        detailsScroll = newest ? Integer.MAX_VALUE : 0;
        cues.accept(MenuCue.CONFIRM);
    }

    private void reconcileChatMode() {
        if (!coordinator.session().chatMode().allowsText()) editor = null;
        if (!coordinator.session().chatMode().allowsQuickChat()) quickChat.close();
        if (!choices().contains(focus)) focus = Focus.READY;
    }

    public void update(ViewInput input) {
        keys = MenuPage.Keys.of(input, keys);
        reconcileChatMode();
        observeOfficialReadiness();
        if (quickChat.isOpen()) {
            quickChat.update(input, phrase -> {
                coordinator.sendQuickChat(phrase);
                cues.accept(MenuCue.CONFIRM);
            });
            return;
        }
        if (profile != null) {
            profile.update(input);
            if (profile.consumeCloseRequested()) {
                if (profile.wasSaved()) announceProfile(profile);
                profile = null;
            }
            return;
        }
        if (resultsPage != ResultsPage.NONE) {
            updateResults(input);
            return;
        }
        if (details) {
            if (input.back() || input.accept() || input.details() || input.keyPressed(SceneKeys.TAB)) {
                details = false;
                cues.accept(input.back() ? MenuCue.CANCEL : MenuCue.CONFIRM);
                return;
            }
            int step = input.up() ? -1 : input.down() ? 1 : 0;
            if (step != 0) {
                int last = Math.max(0, detailsTotal - detailsVisible);
                int current = detailsScroll == Integer.MAX_VALUE ? last : detailsScroll;
                // Opening on a message's first line may sit past the last full page; Down stays there.
                int next = Math.clamp(current + step, 0, Math.max(last, current));
                if (next != current) cues.accept(MenuCue.NAVIGATE);
                detailsScroll = next;
            }
            return;
        }
        if (editor != null) {
            switch (editor.update(input)) {
                case ACCEPTED -> {
                    String text = editor.text().strip();
                    if (!text.isEmpty()) coordinator.sendChat(text);
                    editor = null;
                    cues.accept(MenuCue.CONFIRM);
                }
                case CANCELLED -> {
                    editor = null;
                    cues.accept(MenuCue.CANCEL);
                }
                case NONE -> { }
            }
            return;
        }
        if (opensDetails(input)) {
            openDetails(focus == Focus.HISTORY);
            return;
        }
        if (inviteAction != null && input.keyPressed(SceneKeys.I)) {
            inviteAction.run();
            cues.accept(MenuCue.CONFIRM);
            return;
        }
        if (input.back()) {
            cues.accept(MenuCue.CANCEL);
            leaveHandler.run();
            return;
        }
        voteKeys(input);
        if (input.up() || input.down() || input.accept()) {
            notice = LocalizedText.Message.empty();
        }
        Focus beforeFocus = focus;
        int beforePlayers = playerPage;
        int beforeChat = chatPage;
        List<Focus> choices = choices();
        int delta = input.up() ? -1 : input.down() ? 1 : 0;
        if (delta != 0) focus = choices.get(Math.floorMod(choices.indexOf(focus) + delta, choices.size()));
        int horizontal = input.left() ? -1 : input.right() ? 1 : 0;
        if (focus == Focus.PLAYERS) playerPage = Math.clamp(playerPage + horizontal, 0,
                Math.max(0, (coordinator.session().players().size() - 1) / playersPerPage));
        if (focus == Focus.HISTORY) chatPage = Math.clamp(chatPage + horizontal, 0,
                Math.max(0, coordinator.session().chatLines().size() - 1));
        if (focus == Focus.RULE && horizontal != 0) changeReadyRule(horizontal);
        if (focus == Focus.CHAT_MODE && horizontal != 0) changeChatMode(horizontal);
        if (focus != beforeFocus || playerPage != beforePlayers || chatPage != beforeChat) {
            cues.accept(MenuCue.NAVIGATE);
        }
        if (input.accept()) {
            switch (focus) {
                case CHAT -> {
                    editor = TextEntry.text(t("lobby.chat_editor.title", "ROOM CHAT"), "", Protocol.MAX_CHAT_CHARS)
                            .withMessages(messages);
                    cues.accept(MenuCue.CONFIRM);
                }
                case QUICK_CHAT -> {
                    if (input.controllerAccept()) quickChat.openController(input.physicalInput());
                    else quickChat.open();
                    cues.accept(MenuCue.CONFIRM);
                }
                case CHAT_MODE -> changeChatMode(1);
                case PROFILE -> {
                    if (canEditProfile()) {
                        profile = profiles.get();
                        cues.accept(MenuCue.CONFIRM);
                    } else {
                        notice = LocalizedText.Message.of("lobby.notice.profile_wait",
                                "Profile changes wait for the lobby");
                        cues.accept(MenuCue.ERROR);
                    }
                }
                case LEAVE -> {
                    cues.accept(MenuCue.CANCEL);
                    leaveHandler.run();
                }
                case START -> {
                    if (canStart() && everyoneReadyEnough()) {
                        ControlMessage.RoundConfig committed = coordinator.session().nextRoundConfig();
                        coordinator.sendRoundConfigure(committed == null ? configuredRound : committed);
                        cues.accept(MenuCue.CONFIRM);
                    } else {
                        if (canStart()) notice = LocalizedText.Message.of("lobby.notice.waiting_ready",
                                "Waiting for every player to be ready");
                        cues.accept(MenuCue.ERROR);
                    }
                }
                case READY -> {
                    if (betweenRounds()) {
                        coordinator.setReady(!coordinator.session().isLocalReady());
                        cues.accept(MenuCue.CONFIRM);
                    } else {
                        cues.accept(MenuCue.ERROR);
                    }
                }
                case RULE -> changeReadyRule(1);
                case INVITE -> { inviteAction.run(); cues.accept(MenuCue.CONFIRM); }
                case HISTORY -> openDetails(true);
                case RESULTS -> {
                    resultsPage = ResultsPage.TABLE;
                    resultsScroll = 0;
                    cues.accept(MenuCue.CONFIRM);
                }
                case PLAYERS -> { }
            }
        }
    }

    private void voteKeys(ViewInput input) {
        if (coordinator.session().phase() != ClientRaceSession.Phase.VOTE) {
            return;
        }
        List<String> options = coordinator.session().voteOptions();
        for (int option = 0; option < Math.min(3, options.size()); option++) {
            if (input.keyPressed(SceneKeys.DIGIT_1 + option)) {
                coordinator.castVote(option);
                cues.accept(MenuCue.CONFIRM);
                return;
            }
        }
    }

    /** The owner steps through the ready rules; the host announces the change to everyone. */
    private void changeReadyRule(int step) {
        if (!host || !betweenRounds()) {
            cues.accept(MenuCue.ERROR);
            return;
        }
        ReadyRules[] rules = ReadyRules.values();
        ReadyRules current = ReadyRules.parse(coordinator.session().readyRule());
        int index = current == null ? 0 : current.ordinal();
        ReadyRules next = rules[Math.floorMod(index + step, rules.length)];
        coordinator.setReadyRule(next);
        readyRuleChosen.accept(next);
        cues.accept(MenuCue.NAVIGATE);
    }

    private void changeChatMode(int step) {
        if (!host || !betweenRounds()) { cues.accept(MenuCue.ERROR); return; }
        ChatMode[] modes = ChatMode.values();
        ChatMode next = modes[Math.floorMod(coordinator.session().chatMode().ordinal() + step, modes.length)];
        coordinator.setChatMode(next);
        chatModeChosen.accept(next);
        cues.accept(MenuCue.NAVIGATE);
    }

    private boolean betweenRounds() {
        ClientRaceSession.Phase phase = coordinator.session().phase();
        return phase == ClientRaceSession.Phase.LOBBY || phase == ClientRaceSession.Phase.ROUND_END
                || phase == ClientRaceSession.Phase.VOTE;
    }

    /** Mirrors the master's auto-start clock: it runs from the first ready between rounds. */
    private void observeOfficialReadiness() {
        if (officialClock == null) return;
        ClientRaceSession race = coordinator.session();
        boolean anyoneReady = betweenRounds() && race.players().stream().anyMatch(player -> race.isReady(player.slot()));
        if (!anyoneReady) officialReadySince = -1;
        else if (officialReadySince < 0) officialReadySince = officialClock.getAsLong();
    }

    /**
     * When an official room's next round starts, as this client can tell: the master starts it once
     * everyone present is ready, or {@link OfficialRooms#AUTO_START_WAIT_MILLIS} after the first ready.
     */
    private RaceLobbyScreen.Note officialStart(ClientRaceSession race) {
        if (race.phase() == ClientRaceSession.Phase.ROUND_END)
            return new RaceLobbyScreen.Note(t("lobby.official.after_results", "Next round after the results"),
                    HudTextLayout.MUTED, true);
        if (race.phase() == ClientRaceSession.Phase.VOTE)
            return new RaceLobbyScreen.Note(t("lobby.official.after_vote", "Next round after the vote"),
                    HudTextLayout.MUTED, true);
        boolean anyoneReady = race.players().stream().anyMatch(player -> race.isReady(player.slot()));
        if (!anyoneReady) return new RaceLobbyScreen.Note(t("lobby.official.ready_up", "Ready up to start"),
                HudTextLayout.MUTED, true);
        if (everyoneReadyEnough()) return new RaceLobbyScreen.Note(t("lobby.official.starting_now", "Starting now"),
                RaceLobbyScreen.READY, true);
        long now = officialClock.getAsLong();
        long since = officialReadySince < 0 ? now : officialReadySince;
        long left = Math.max(0, since + OfficialRooms.AUTO_START_WAIT_MILLIS - now);
        int secs = (int) ((left + 999) / 1000);
        return new RaceLobbyScreen.Note(left == 0 ? t("lobby.official.starting_now", "Starting now")
                : t("lobby.official.starts_in", Map.of("seconds", secs), "Starts in " + secs + " s"),
                HudTextLayout.GOLD, true);
    }

    /** The room's rule does not wait, or every present player is ready. */
    private boolean everyoneReadyEnough() {
        return !coordinator.session().readyRequired() || coordinator.session().playersNotReady().isEmpty();
    }

    private List<Focus> choices() {
        List<Focus> choices = new ArrayList<>(List.of(Focus.PLAYERS, Focus.HISTORY, Focus.READY));
        if (host) choices.add(Focus.START);
        if (!competition.get().placements().isEmpty()) choices.add(Focus.RESULTS);
        if (host) choices.add(Focus.RULE);
        if (coordinator.session().chatMode().allowsText()) choices.add(Focus.CHAT);
        if (coordinator.session().chatMode().allowsQuickChat()) choices.add(Focus.QUICK_CHAT);
        if (host) choices.add(Focus.CHAT_MODE);
        if (profiles != null) choices.add(Focus.PROFILE);
        if (inviteAction != null) choices.add(Focus.INVITE);
        choices.add(Focus.LEAVE);
        return choices;
    }

    /** The host accepts renames and looks only while the room is in its lobby phase. */
    private boolean canEditProfile() {
        return profiles != null && coordinator.session().phase() == ClientRaceSession.Phase.LOBBY;
    }

    /** Tells the room the saved name and look; the host answers with PlayerUpsert and PlayerLook. */
    private void announceProfile(ProfileView saved) {
        if (coordinator.session().phase() != ClientRaceSession.Phase.LOBBY) {
            notice = LocalizedText.Message.of("lobby.notice.profile_next_join",
                    "Saved; the room sees it next time you join");
            return;
        }
        String name = saved.name();
        if (name.isEmpty()) {
            // A profile without a chosen name keeps the identity-prefix name the room already has.
            int slot = coordinator.session().localSlot();
            name = coordinator.session().players().stream().filter(player -> player.slot() == slot)
                    .map(ControlMessage.PlayerInfo::displayName).findFirst().orElse("");
        }
        if (name.isEmpty()) return;
        coordinator.updateProfile(name, saved.appearance());
    }

    private boolean canStart() {
        ClientRaceSession.Phase phase = coordinator.session().phase();
        return host && (phase == ClientRaceSession.Phase.LOBBY || phase == ClientRaceSession.Phase.ROUND_END);
    }

    /** A one-line message from the session (a round that could not start), shown until the next action. */
    public void showStatus(String message) {
        notice = message == null || message.isBlank() ? LocalizedText.Message.empty()
                : LocalizedText.Message.literal(message);
    }

    /** Deferred status line so it follows live language switches. */
    public void showStatus(LocalizedText.Message message) {
        notice = message == null ? LocalizedText.Message.empty() : message;
    }

    /** True while the chat editor takes keyboard text. */
    public boolean isEditingChat() {
        return editor != null;
    }

    /** True while any field (chat, or the profile's name) takes keyboard text. */
    public boolean isEditingText() {
        return editor != null || (profile != null && profile.isEditingText());
    }

    /** True while the profile page is open (tests). */
    boolean isShowingProfile() {
        return profile != null;
    }

    /** True while the history page is open (tests). */
    boolean isShowingDetails() {
        return details;
    }

    boolean isShowingQuickChat() { return quickChat.isOpen(); }
    boolean isShowingRadialQuickChat() { return quickChat.isRadial(); }

    public void draw(SceneCanvas canvas, MenuPage.Keys sceneKeys) {
        keys = sceneKeys;
        draw(canvas);
    }

    public void draw(SceneCanvas canvas) {
        reconcileChatMode();
        if (resultsPage != ResultsPage.NONE) {
            drawResults(canvas);
            return;
        }
        if (quickChat.isOpen()) {
            canvas.clear(BACKGROUND);
            ControlMessage.RoundConfig current = coordinator.session().roundConfig();
            if (current == null) current = configuredRound;
            quickChat.draw(canvas, TimeAttackQuickChat.zoneName(current.gameId(),
                    current.zone(), current.act(), messages), keys.back(), messages);
            return;
        }
        if (profile != null) {
            profile.draw(canvas, keys);
            return;
        }
        if (editor != null) {
            editor.draw(canvas, keys);
            return;
        }
        if (details) {
            drawDetails(canvas);
            return;
        }
        // Over the lobby level only the cards are drawn, so the level stays in view around them.
        if (!(canvas instanceof openggf.timeattack.ui.OverLevelCanvas)) canvas.clear(BACKGROUND);
        RaceLobbyScreen.draw(canvas, screen(canvas.width(), canvas.height()));
    }

    /** The main page as measured cards (tests read its text). */
    RaceLobbyScreen.Screen screen(int width, int height) {
        ClientRaceSession race = coordinator.session();
        ControlMessage.RoomDescriptor room = race.room();
        List<ControlMessage.PlayerInfo> players = race.players();
        List<RaceLobbyScreen.Player> rows = new ArrayList<>();
        String hostBadge = t("badge.host", "HOST");
        String newBadge = t("badge.new_player", "NEW");
        for (int i = 0; i < players.size(); i++) {
            ControlMessage.PlayerInfo player = players.get(i);
            String character = player.character() == null ? "?"
                    : player.character().toUpperCase(java.util.Locale.ROOT);
            boolean isHostBadge = i == 0 && officialClock == null;
            String badge = isHostBadge ? hostBadge : player.newPlayer() ? newBadge : "";
            rows.add(new RaceLobbyScreen.Player(player.displayName(), nameColour(player.slot()),
                    race.isReady(player.slot()), player.slot() == race.localSlot(),
                    badge, character, isHostBadge));
        }
        RaceLobbyScreen.Secondary secondary = secondary();
        playersPerPage = RaceLobbyScreen.playersPerPage(width, height, secondary, messages);
        playerPage = Math.min(playerPage, Math.max(0, (players.size() - 1) / playersPerPage));

        List<RaceLobbyScreen.Note> status = new ArrayList<>();
        if (!choices().contains(Focus.CHAT_MODE)) {
            String chatMode = chatModeText(race.chatMode());
            status.add(new RaceLobbyScreen.Note(
                    t("lobby.status.room_chat", Map.of("mode", chatMode), "Room chat: " + chatMode),
                    HudTextLayout.ACCENT, true));
        }
        CompetitionHudState round = competition.get();
        if (round.lateJoin()) {
            status.add(new RaceLobbyScreen.Note(
                    t("lobby.status.late_join", "You joined after the start: you race the next round"),
                    HudTextLayout.GOLD, true));
        }
        status.add(readiness(race));
        if (officialClock != null && betweenRounds()) status.add(officialStart(race));
        String noticeText = notice.resolve(messages);
        if (!noticeText.isEmpty()) status.add(new RaceLobbyScreen.Note(noticeText, HudTextLayout.GOLD, true));

        boolean ready = race.isLocalReady();
        List<RaceLobbyScreen.Action> actions = new ArrayList<>();
        for (Focus item : choices()) {
            switch (item) {
                case READY -> actions.add(action(item, ready ? t("lobby.action.cancel_ready", "Cancel ready")
                        : t("lobby.action.ready_up", "Ready up"), betweenRounds()));
                case START -> {
                    boolean startable = canStart() && everyoneReadyEnough();
                    actions.add(action(item, startable ? t("lobby.action.start_round", "Start round")
                            : canStart() ? t("lobby.action.start_round_waiting", "Start round (waiting)")
                            : t("lobby.action.waiting_for_round", "Waiting for the round"), startable));
                }
                case RULE -> {
                    String ruleText = ruleSentence(race.readyRule());
                    actions.add(action(item, t("lobby.action.ready_rule", Map.of("rule", ruleText),
                            "Ready rule < " + ruleText + " >"), betweenRounds()));
                }
                case CHAT -> actions.add(action(item, t("lobby.action.chat", "Chat"), true));
                case QUICK_CHAT -> actions.add(action(item, t("lobby.action.quick_chat", "Quick chat"), true));
                case CHAT_MODE -> {
                    String modeText = chatModeText(race.chatMode());
                    actions.add(action(item, t("lobby.action.room_chat", Map.of("mode", modeText),
                            "Room chat < " + modeText + " >"), betweenRounds()));
                }
                case PROFILE -> actions.add(action(item, t("lobby.action.profile", "Name and look"), canEditProfile()));
                case INVITE -> actions.add(action(item, t("lobby.action.invite", "Room invite"), true));
                case RESULTS -> actions.add(action(item, race.phase() == ClientRaceSession.Phase.ROUND_END
                        ? t("lobby.action.results", "Results") : t("lobby.action.finish_order", "Finish order"), true));
                case LEAVE -> actions.add(action(item, t("lobby.action.leave", "Leave room"), true));
                case PLAYERS, HISTORY -> { }
            }
        }
        long readyCount = players.stream().filter(player -> race.isReady(player.slot())).count();

        List<MenuPage.Hint> hints = new ArrayList<>();
        if (race.phase() == ClientRaceSession.Phase.VOTE && !keys.pad()) {
            hints.add(MenuPage.hint("1-3", t("lobby.hint.vote", "Vote")));
        }
        hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.choose", "Choose")));
        boolean plays = levelBehind && ready;
        hints.add(MenuPage.hint(plays ? keys.select() : keys.confirm(), t("lobby.hint.select", "Select")));
        if (plays) hints.add(MenuPage.hint(keys.start(), t("lobby.hint.play", "Play")));
        hints.add(MenuPage.hint(keys.details(), t("common.details", "Details")));
        hints.add(MenuPage.hint(keys.back(), t("lobby.hint.leave", "Leave")));
        String ruleCaps = ruleLabel(race.readyRule());
        RaceLobbyScreen.Model model = new RaceLobbyScreen.Model(
                room == null ? t("lobby.connecting", "Connecting...") : room.name(), nextTrack(room), phaseLabel(),
                phaseColour(), room != null && room.verified(), rows, room == null ? 0 : room.maxPlayers(),
                playerPage, focus == Focus.PLAYERS, secondary,
                t("lobby.card.ready_rule", Map.of("rule", ruleCaps), "READY " + ruleCaps),
                readyCount + "/" + players.size(), status, actions, hints, timesLabel(room, round),
                massStarting(round) && round.massStartPhase() == CompetitionHudState.MassStartPhase.LOADING
                        ? t("hud.mp.loading", "LOADING") : "");
        return RaceLobbyScreen.layout(model, width, height, messages);
    }

    /** One sentence for who the round is waiting on; the ready boxes say which players. */
    private RaceLobbyScreen.Note readiness(ClientRaceSession race) {
        List<ControlMessage.PlayerInfo> waiting = race.playersNotReady();
        if (waiting.isEmpty() && !race.players().isEmpty())
            return new RaceLobbyScreen.Note(t("lobby.ready.everyone", "Everyone is ready"), RaceLobbyScreen.READY, true);
        if (!race.readyRequired())
            return new RaceLobbyScreen.Note(t("lobby.ready.optional", "Ready is optional"), HudTextLayout.MUTED, true);
        if (waiting.isEmpty())
            return new RaceLobbyScreen.Note(t("lobby.ready.waiting_players", "Waiting for players"), HudTextLayout.MUTED, true);
        if (waiting.stream().anyMatch(player -> player.slot() == race.localSlot())) {
            int others = waiting.size() - 1;
            return new RaceLobbyScreen.Note(waiting.size() == 1 ? t("lobby.ready.waiting_you", "Waiting for you")
                    : t("lobby.ready.waiting_you_and_others", Map.of("count", others), "Waiting: you + " + others),
                    HudTextLayout.GOLD, true);
        }
        return new RaceLobbyScreen.Note(waiting.size() == 1
                ? t("lobby.ready.waiting_one", Map.of("player", waiting.getFirst().displayName()),
                        "Waiting for " + waiting.getFirst().displayName())
                : t("lobby.ready.waiting_many", Map.of("count", waiting.size()),
                        "Waiting for " + waiting.size() + " players"), HudTextLayout.GOLD, true);
    }

    private RaceLobbyScreen.Action action(Focus item, String label, boolean enabled) {
        return new RaceLobbyScreen.Action(label, focus == item, enabled);
    }

    /** The card under the players: the vote while one runs, the last round's podium, else the chat. */
    private RaceLobbyScreen.Secondary secondary() {
        ClientRaceSession race = coordinator.session();
        boolean focused = focus == Focus.HISTORY;
        if (race.phase() == ClientRaceSession.Phase.VOTE) {
            List<String> options = race.voteOptions();
            List<ControlMessage.VoteCount> counts = race.voteCounts();
            int total = counts.stream().mapToInt(ControlMessage.VoteCount::votes).sum();
            List<RaceLobbyScreen.Row> rows = new ArrayList<>();
            for (int index = 0; index < Math.min(3, options.size()); index++) {
                String key = options.get(index);
                int votes = counts.stream().filter(count -> count.trackKey().equals(key))
                        .mapToInt(ControlMessage.VoteCount::votes).findFirst().orElse(0);
                rows.add(new RaceLobbyScreen.Choice(index + 1, MultiplayerHudRenderer.trackLabel(key), votes, total));
            }
            return new RaceLobbyScreen.Secondary(t("lobby.card.next_track", "NEXT TRACK"),
                    Math.max(0, race.voteRemainingMillis() / 1000) + "S", rows, focused, -1);
        }
        CompetitionHudState round = competition.get();
        if (round.isCompetition() && !round.placements().isEmpty()) {
            List<RaceLobbyScreen.Row> rows = new ArrayList<>();
            for (CompetitionHudState.PlacementRow row : MultiplayerHudRenderer.displayOrder(round.placements())) {
                if (rows.size() == 3) break;
                rows.add(new RaceLobbyScreen.Note(placementLine(round, row), HudTextLayout.WHITE, true));
            }
            boolean ended = race.phase() == ClientRaceSession.Phase.ROUND_END;
            return new RaceLobbyScreen.Secondary(
                    ended ? t("lobby.card.results", "RESULTS") : t("lobby.card.finish_order", "FINISH ORDER"),
                    round.unverified() ? t("badge.unverified", "UNVERIFIED") : "", rows, focused, -1,
                    round.unverified() ? HudTextLayout.AMBER : HudTextLayout.MUTED);
        }
        if (race.phase() == ClientRaceSession.Phase.ROUND_END && !race.podiumTop(3).isEmpty()) {
            List<RaceLobbyScreen.Row> rows = new ArrayList<>();
            ControlMessage.RoundConfig config = race.roundConfig();
            String policy = config == null ? null : config.characterPolicy();
            for (ControlMessage.StandingsRow row : race.podiumTop(3)) {
                rows.add(new RaceLobbyScreen.Note(HudTextLayout.standingsLine(row, policy),
                        HudTextLayout.WHITE, true));
            }
            return new RaceLobbyScreen.Secondary(t("lobby.card.results", "RESULTS"), "", rows, focused, -1);
        }
        List<String> history = visibleChatLines();
        chatPage = Math.min(chatPage, Math.max(0, history.size() - 1));
        List<RaceLobbyScreen.Row> rows = new ArrayList<>();
        for (String line : history) rows.add(chatRow(line));
        if (rows.isEmpty()) {
            rows.add(new RaceLobbyScreen.Note(race.chatDisabled()
                    ? t("lobby.chat.hidden", "Chat hidden in Settings > Gameplay")
                    : race.chatMode() == ChatMode.OFF ? t("lobby.chat.off", "Room chat is off")
                    : t("lobby.chat.empty", "No messages yet"),
                    RaceLobbyScreen.DISABLED, true));
        }
        String right = focused
                ? (keys.pad() ? t("lobby.card.chat_open", Map.of("key", keys.confirm().toUpperCase(java.util.Locale.ROOT)),
                        (keys.confirm() + ": OPEN").toUpperCase(java.util.Locale.ROOT))
                        : t("lobby.card.chat_tab_details", "TAB: DETAILS"))
                : chatPage > 0 ? t("lobby.card.chat_older", "OLDER") : "";
        return new RaceLobbyScreen.Secondary(t("lobby.card.chat", "CHAT"), right, rows,
                focused, history.isEmpty() ? -1 : chatPage);
    }

    /** A {@code name: text} chat line, with the sender coloured when exactly one player has that name. */
    private RaceLobbyScreen.Row chatRow(String line) {
        int colon = line.indexOf(": ");
        if (colon > 0) {
            String sender = line.substring(0, colon);
            List<ControlMessage.PlayerInfo> matches = coordinator.session().players().stream()
                    .filter(player -> sender.equals(player.displayName())).toList();
            int colour = matches.size() == 1 ? nameColour(matches.getFirst().slot()) : VALUE;
            return new RaceLobbyScreen.Chat(sender, colour, line.substring(colon + 2));
        }
        return new RaceLobbyScreen.Chat("", VALUE, line);
    }

    /** What happens next: the voted track, else the room's own. */
    private static String nextTrackKey(ControlMessage.RoomDescriptor room, String voted) {
        if (voted != null) return voted;
        return room == null ? null : trackKey(room.gameId(), room.trackKind(), room.zone(), room.act());
    }

    /** The protocol key of a room's or round's track (an arena's index shares the zone field). */
    static String trackKey(String gameId, String kind, int zone, int act) {
        try {
            return new TrackKey(gameId, kind == null ? "ACT" : kind, zone, act).format();
        } catch (IllegalArgumentException malformed) {
            return gameId + ":" + zone + ":" + act;
        }
    }

    /** {@code 1 Tails 0'21"50}: rank (or a dash when unfinished), name with any swap mark, and the time. */
    private String placementLine(CompetitionHudState round, CompetitionHudState.PlacementRow row) {
        String rank = row.outcome() == CompetitionHudState.Outcome.FINISHED ? Integer.toString(row.rank()) : "-";
        return rank + " " + row.name() + (row.taintedSwap() ? " *" : "") + "  "
                + MultiplayerHudRenderer.placementTime(round, row, messages);
    }

    /** A Competition mass start that has not released yet. */
    private boolean massStarting(CompetitionHudState round) {
        return round.isCompetition() && round.massStartPhase() != CompetitionHudState.MassStartPhase.RELEASED
                && coordinator.session().phase() != ClientRaceSession.Phase.ROUND_END;
    }

    private String timesLabel(ControlMessage.RoomDescriptor room, CompetitionHudState round) {
        boolean competitionRoom = round.isCompetition() || room != null && "COMPETITION".equals(room.mode());
        if (!competitionRoom) return "";
        return room != null && room.verified()
                ? t("lobby.header.comp_verified", "COMPETITION  VERIFIED")
                : t("lobby.header.comp_unverified", "COMPETITION  UNVERIFIED");
    }

    private String nextTrack(ControlMessage.RoomDescriptor room) {
        if (coordinator.session().phase() == ClientRaceSession.Phase.VOTE) {
            return t("lobby.header.next_vote", "NEXT  TRACK BY VOTE");
        }
        String key = nextTrackKey(room, coordinator.session().lastVoteResultTrackKey());
        if (key == null) return "";
        String game = key.substring(0, Math.max(0, key.indexOf(':'))).toUpperCase(java.util.Locale.ROOT);
        String track = MultiplayerHudRenderer.trackLabel(key);
        if (arenaKey(key)) {
            int laps = roomLaps();
            return t("lobby.header.next_arena", Map.of("game", game, "track", track, "laps", laps),
                    "NEXT  " + game + "  " + track + "  " + laps + " LAPS");
        }
        return t("lobby.header.next_track", Map.of("game", game, "track", track), "NEXT  " + game + "  " + track);
    }

    private static boolean arenaKey(String key) {
        return key.contains(":arena:");
    }

    /** The room's arena lap total: the next round's, else the current round's, else the room's setup. */
    private int roomLaps() {
        ControlMessage.RoundConfig config = coordinator.session().nextRoundConfig();
        if (config == null) config = coordinator.session().roundConfig();
        if (config == null) config = configuredRound;
        return config == null ? ControlMessage.RoundConfig.DEFAULT_ARENA_LAPS : config.laps();
    }

    private String phaseLabel() {
        ClientRaceSession race = coordinator.session();
        CompetitionHudState round = competition.get();
        if (round.lateJoin() && race.phase() != ClientRaceSession.Phase.ROUND_END) {
            return t("lobby.phase.next_round", "NEXT ROUND");
        }
        if (massStarting(round)) return MultiplayerHudRenderer.startLabel(round, messages);
        return switch (race.phase()) {
            case LOBBY -> t("lobby.phase.lobby", "LOBBY");
            case VOTE -> t("lobby.phase.vote", "VOTE");
            case ROUND_END -> t("lobby.phase.round_over", "ROUND OVER");
            case COUNTDOWN -> t("lobby.phase.starting", "STARTING");
            case RUNNING -> t("lobby.phase.running", "ROUND RUNNING");
        };
    }

    private int phaseColour() {
        return coordinator.session().phase() == ClientRaceSession.Phase.LOBBY && !massStarting(competition.get())
                ? HudTextLayout.ACCENT : HudTextLayout.GOLD;
    }

    private String ruleLabel(String rule) {
        ReadyRules parsed = ReadyRules.parse(rule);
        if (parsed == null) return "?";
        return switch (parsed) {
            case REQUIRED -> t("ready_rule.caps.required", "REQUIRED");
            case AUTO -> t("ready_rule.caps.auto", "AUTO");
            case DEFAULT_BY_SIZE -> t("ready_rule.caps.by_size", "BY SIZE");
        };
    }

    private String ruleSentence(String rule) {
        ReadyRules parsed = ReadyRules.parse(rule);
        if (parsed == null) return "?";
        return switch (parsed) {
            case REQUIRED -> t("ready_rule.required", "Required");
            case AUTO -> t("ready_rule.auto", "Auto");
            case DEFAULT_BY_SIZE -> t("ready_rule.by_size", "By size");
        };
    }

    /** The colour a player chose for their name ({@link com.openggf.net.identity.PlayerAppearance#nameArgb}). */
    private int nameColour(int slot) {
        return coordinator.session().appearance(slot).nameArgb();
    }

    /** A message's first line in Room details, with the sender in their colour when exactly one player has the name. */
    private void chatLine(SceneCanvas canvas, DetailLine line, int x, int y, int linePitch) {
        String text = line.text();
        int colon = text.indexOf(": ");
        if (colon > 0) {
            String sender = text.substring(0, colon);
            List<ControlMessage.PlayerInfo> matches = coordinator.session().players().stream()
                    .filter(player -> sender.equals(player.displayName())).toList();
            LocalizedText.drawBodyInRow(canvas, sender, x, y, linePitch,
                    matches.size() == 1 ? nameColour(matches.getFirst().slot()) : VALUE);
            x += LocalizedText.bodyWidth(canvas, sender);
            LocalizedText.drawBodyInRow(canvas, ":", x, y, linePitch, VALUE);
            x += NameFont.width(": ");
            text = text.substring(colon + 2);
        }
        drawDetail(canvas, text, line.shaped(), x, y, linePitch, VALUE);
    }

    /** Draws one line of a wrapped text that is {@code shaped} as a whole. */
    private static void drawDetail(SceneCanvas canvas, String text, boolean shaped, int x, int y, int linePitch, int argb) {
        int height = shaped ? LocalizedText.SHAPED_LINE : NameFont.LINE_HEIGHT;
        LocalizedText.drawBody(canvas, text, x, y + LocalizedText.rowInset(linePitch, height), argb, shaped);
    }

    private List<String> visibleChatLines() {
        ClientRaceSession race = coordinator.session();
        return race.chatDisabled() || race.chatMode() == ChatMode.OFF ? List.of() : race.chatLines();
    }

    /**
     * One line of Room details: a section caption, a room fact (its label on the first line), a player
     * (their name in their colour, with the identity tag on its first line), a chat message's first
     * line (sender coloured) or one of its continuations, or a quiet notice. Every value, name and
     * message is whole, wrapped at spaces; code points the fonts cannot draw read as {@code [U+XXXX]}.
     * {@code shaped} tells whether the whole text needs a shaped face, which all its lines then use.
     */
    record DetailLine(Kind kind, String text, int colour, String tag, boolean ready, boolean shaped) {
        enum Kind { SECTION, FACT, PLAYER, NAME_CONTINUATION, CHAT, CHAT_CONTINUATION, NOTICE, NOTICE_CONTINUATION }

        DetailLine(Kind kind, String text, int colour, String tag) {
            this(kind, text, colour, tag, false, LocalizedText.needsShaping(text));
        }

        /** Whether the line only carries on the one above it. */
        boolean continuation() {
            return switch (kind) {
                case NAME_CONTINUATION, CHAT_CONTINUATION, NOTICE_CONTINUATION -> true;
                case FACT -> tag.isEmpty();
                case SECTION, PLAYER, CHAT, NOTICE -> false;
            };
        }

        /** The line as drawn: a fact's label, then its text (the tag drawn at the right is left out). */
        String plain() { return kind == Kind.FACT ? tag + text : text; }
    }

    /** A continuation starts this far in, so it reads as part of the line above. */
    private static final int DETAIL_INDENT = 6;
    /** A notice's text starts this far in, after its icon. */
    private static final int NOTICE_INDENT = 10;

    /** The room facts' labels, which set their value column. */
    private List<String> factLabels() {
        return List.of(
                t("lobby.details.field.room", "Room"),
                t("lobby.details.field.next", "Next"),
                t("lobby.details.field.phase", "Phase"),
                t("lobby.details.field.start", "Start"),
                t("lobby.details.field.ready_rule", "Ready rule"),
                t("lobby.details.field.room_chat", "Room chat"),
                t("lobby.details.field.results", "Results"),
                t("lobby.details.field.ready", "Ready"),
                t("lobby.details.field.notice", "Notice"));
    }

    List<DetailLine> detailLines(int width) {
        int room = width - 2 * (MenuPage.MARGIN + 6) - 6;
        ClientRaceSession race = coordinator.session();
        List<DetailLine> lines = new ArrayList<>();
        lines.add(new DetailLine(DetailLine.Kind.SECTION, t("lobby.details.section_room", "Room"), 0, ""));
        int factRoom = room - MenuPage.labelColumn(factLabels());
        fact(lines, t("lobby.details.field.room", "Room"),
                race.room() == null ? t("lobby.connecting", "Connecting...") : race.room().name(), factRoom);
        fact(lines, t("lobby.details.field.next", "Next"), nextTrackWords(race.room()), factRoom);
        String phaseText = LocalizedText.compactCovers(phaseLabel()) ? MenuPage.sentence(phaseLabel()) : phaseLabel();
        fact(lines, t("lobby.details.field.phase", "Phase"), phaseText, factRoom);
        if (officialClock != null) {
            int autoSecs = (int) (OfficialRooms.AUTO_START_WAIT_MILLIS / 1000);
            fact(lines, t("lobby.details.field.start", "Start"),
                    t("lobby.details.official_start", Map.of("seconds", autoSecs),
                            "Official room: the server starts each round once everyone is ready, or "
                                    + autoSecs + " s after the first player readies"), factRoom);
        }
        fact(lines, t("lobby.details.field.ready_rule", "Ready rule"), ruleSentence(race.readyRule()), factRoom);
        fact(lines, t("lobby.details.field.room_chat", "Room chat"), chatModeText(race.chatMode()), factRoom);
        if (race.room() != null) {
            fact(lines, t("lobby.details.field.results", "Results"),
                    RoomAccessView.timesSharedFull(race.room().verified(), messages), factRoom);
        }
        fact(lines, t("lobby.details.field.ready", "Ready"), readiness(race).text(), factRoom);
        String noticeText = notice.resolve(messages);
        if (!noticeText.isEmpty()) fact(lines, t("lobby.details.field.notice", "Notice"), noticeText, factRoom);
        lines.add(new DetailLine(DetailLine.Kind.SECTION, t("lobby.details.section_players", "Players"), 0, ""));
        String newTag = t("badge.new_player", "NEW");
        String readyTag = t("badge.ready", "READY");
        for (ControlMessage.PlayerInfo player : race.players()) {
            String fingerprint = player.fingerprint() == null ? "????"
                    : player.fingerprint().substring(0, Math.min(4, player.fingerprint().length()));
            String character = player.character() == null ? "?" : player.character().toUpperCase(java.util.Locale.ROOT);
            boolean isReady = race.isReady(player.slot());
            String quietTag = "#" + fingerprint + (player.newPlayer() ? " " + newTag : "") + " " + character;
            boolean names = LocalizedText.anyNames(newTag, readyTag);
            int tagWidth = LocalizedText.compactWidth(null, quietTag, names)
                    + (isReady ? 7 + LocalizedText.compactWidth(null, readyTag, names) : 0);
            String shownName = FullTextReader.readable(player.displayName());
            List<String> name = MenuPage.wrap(shownName, Math.max(24, room - 8 - tagWidth));
            for (int i = 0; i < name.size(); i++) lines.add(new DetailLine(i == 0 ? DetailLine.Kind.PLAYER
                    : DetailLine.Kind.NAME_CONTINUATION, name.get(i), nameColour(player.slot()),
                    i == 0 ? quietTag : "", i == 0 && isReady, LocalizedText.needsShaping(shownName)));
        }
        lines.add(new DetailLine(DetailLine.Kind.SECTION, t("lobby.details.section_chat", "Chat"), 0, ""));
        List<String> history = visibleChatLines();
        if (history.isEmpty()) {
            wrapped(lines, DetailLine.Kind.NOTICE, DetailLine.Kind.NOTICE_CONTINUATION, race.chatDisabled()
                    ? t("lobby.chat.hidden", "Chat hidden in Settings > Gameplay")
                    : race.chatMode() == ChatMode.OFF ? t("lobby.chat.off", "Room chat is off")
                    : t("lobby.chat.empty", "No messages yet"), room - NOTICE_INDENT, 0, "");
        }
        for (String message : history) {
            wrapped(lines, DetailLine.Kind.CHAT, DetailLine.Kind.CHAT_CONTINUATION, FullTextReader.readable(message),
                    room - DETAIL_INDENT, VALUE, "");
        }
        if (race.phase() == ClientRaceSession.Phase.VOTE && !race.voteOptions().isEmpty()) {
            lines.add(new DetailLine(DetailLine.Kind.SECTION, t("lobby.details.section_vote", "Vote"), 0, ""));
            List<String> options = race.voteOptions();
            for (int i = 0; i < options.size(); i++) {
                fact(lines, Integer.toString(i + 1), MultiplayerHudRenderer.trackLabel(options.get(i)), factRoom);
            }
        }
        List<ControlMessage.StandingsRow> standings = race.podiumTop(race.players().size());
        if (!standings.isEmpty()) {
            lines.add(new DetailLine(DetailLine.Kind.SECTION, t("lobby.details.section_results", "Results"), 0, ""));
            ControlMessage.RoundConfig config = race.roundConfig();
            for (ControlMessage.StandingsRow row : standings) {
                for (String line : MenuPage.wrap(FullTextReader.readable(HudTextLayout.standingsLine(row,
                        config == null ? null : config.characterPolicy())), room)) {
                    lines.add(new DetailLine(DetailLine.Kind.CHAT, line, VALUE, ""));
                }
            }
        }
        return lines;
    }

    /** A labelled room fact, its value wrapped under itself after the label column. */
    private void fact(List<DetailLine> lines, String label, String value, int width) {
        if (value == null || value.isBlank()) return;
        wrapped(lines, DetailLine.Kind.FACT, DetailLine.Kind.FACT, FullTextReader.readable(value, lang()), width, 0, label);
    }

    /** Adds {@code text} wrapped to {@code width}: its first line with {@code tag}, the others as {@code continuation}. */
    private void wrapped(List<DetailLine> lines, DetailLine.Kind first, DetailLine.Kind continuation, String text,
                         int width, int colour, String tag) {
        boolean shaped = LocalizedText.needsShaping(text);
        List<String> wrapped = MenuPage.wrap(null, text, width, lang());
        for (int i = 0; i < wrapped.size(); i++) {
            lines.add(new DetailLine(i == 0 ? first : continuation, wrapped.get(i), colour, i == 0 ? tag : "", false, shaped));
        }
    }

    /** What happens next, in words ("Sonic 1, Green Hill 1"). */
    private String nextTrackWords(ControlMessage.RoomDescriptor room) {
        if (coordinator.session().phase() == ClientRaceSession.Phase.VOTE) {
            return t("lobby.details.track_by_vote", "Track by vote");
        }
        String key = nextTrackKey(room, coordinator.session().lastVoteResultTrackKey());
        if (key == null) return "";
        String game = MenuPage.gameName(key.substring(0, Math.max(0, key.indexOf(':'))));
        String track = MenuPage.words(MultiplayerHudRenderer.trackLabel(key));
        if (arenaKey(key)) {
            int laps = roomLaps();
            return t("lobby.details.next_arena", Map.of("game", game, "track", track, "laps", laps),
                    game + ", " + track + ", " + laps + " laps");
        }
        return t("lobby.details.next_act", Map.of("game", game, "track", track), game + ", " + track);
    }

    /** The lines Room details shows now, after its scroll position settles (tests). */
    List<DetailLine> shownDetailLines(int width) {
        List<DetailLine> lines = detailLines(width);
        int first = detailsFirst(lines);
        return lines.subList(first, Math.min(lines.size(), first + detailsVisible));
    }

    private int detailsFirst(List<DetailLine> lines) {
        return detailsFirst(lines, MenuPage.BODY_TOP + 1, NameFont.LINE_HEIGHT);
    }

    private int detailsFirst(List<DetailLine> lines, int top, int linePitch) {
        detailsVisible = Math.max(1, (MenuPage.FOOTER_Y - 2 - top) / linePitch);
        detailsTotal = lines.size();
        int last = Math.max(0, lines.size() - detailsVisible);
        if (detailsScroll == Integer.MAX_VALUE) {
            // Open at the newest messages, starting on a message's first line rather than mid-message.
            int first = last;
            while (first < lines.size() - 1 && lines.get(first).continuation()) first++;
            detailsScroll = first;
        }
        return Math.clamp(detailsScroll, 0, Math.max(last, Math.min(detailsScroll, lines.size() - 1)));
    }

    private void drawDetails(SceneCanvas canvas) {
        int width = canvas.width();
        String subtitle = t("lobby.details.subtitle", "The room, its players and chat");
        MenuPage.page(canvas, t("lobby.details.title", "ROOM DETAILS"),
                chatModeText(coordinator.session().chatMode()), subtitle);
        int x = MenuPage.MARGIN + 6;
        int top = MenuPage.bodyTop(subtitle) + 1;
        int y = top;
        int factX = x + MenuPage.labelColumn(canvas, factLabels());
        List<DetailLine> lines = detailLines(width);
        int linePitch = MenuPage.rowHeight(factLabels().toArray(String[]::new));
        for (DetailLine line : lines) if (line.shaped()) linePitch = LocalizedText.SHAPED_LINE;
        detailsVisible = Math.max(1, (MenuPage.FOOTER_Y - 2 - top) / linePitch);
        int first = detailsFirst(lines, top, linePitch);
        int shown = Math.min(lines.size() - first, detailsVisible);
        List<DetailLine> page = lines.subList(first, first + shown);
        detailsShown = page.stream().map(DetailLine::plain).toList();
        String readyTag = t("badge.ready", "READY");
        boolean names = LocalizedText.anyNames(readyTag, t("badge.new_player", "NEW"));
        // Compact text sits beside a name-font line on the same row.
        int compactInset = LocalizedText.rowInset(linePitch, NameFont.LINE_HEIGHT);
        for (DetailLine line : page) {
            switch (line.kind()) {
                case SECTION -> MenuPage.section(canvas, line.text(), x, y + compactInset + 3, width - 2 * x - 6);
                case FACT -> {
                    LocalizedText.drawBodyInRow(canvas, line.tag(), x, y, linePitch, MenuPage.MUTED);
                    drawDetail(canvas, line.text(), line.shaped(), factX, y, linePitch, VALUE);
                }
                case PLAYER -> {
                    String quiet = line.tag();
                    int quietW = LocalizedText.compactWidth(canvas, quiet, names);
                    int totalTagW = quietW + (line.ready() ? 7 + LocalizedText.compactWidth(canvas, readyTag, names) : 0);
                    int tagX = width - x - 6 - totalTagW;
                    drawDetail(canvas, line.text(), line.shaped(), x, y, linePitch, line.colour());
                    LocalizedText.drawCompact(canvas, quiet, tagX, y + compactInset + 4, MenuPage.DIM, names);
                    if (line.ready()) LocalizedText.drawCompact(canvas, readyTag, tagX + quietW + 7, y + compactInset + 4,
                            RaceLobbyScreen.READY, names);
                }
                case NAME_CONTINUATION -> drawDetail(canvas, line.text(), line.shaped(), x + DETAIL_INDENT, y, linePitch,
                        line.colour());
                case CHAT -> chatLine(canvas, line, x, y, linePitch);
                case CHAT_CONTINUATION -> drawDetail(canvas, line.text(), line.shaped(), x + DETAIL_INDENT, y, linePitch, VALUE);
                case NOTICE, NOTICE_CONTINUATION -> {
                    if (line.kind() == DetailLine.Kind.NOTICE) MenuPage.icon(canvas, MenuPage.Tone.INFO, x, y + compactInset + 3);
                    drawDetail(canvas, line.text(), line.shaped(), x + NOTICE_INDENT, y, linePitch, MenuPage.MUTED);
                }
            }
            y += linePitch;
        }
        MenuPage.scrollbar(canvas, width - MenuPage.MARGIN - 2, top, detailsVisible * linePitch,
                first, detailsVisible, lines.size());
        List<MenuPage.Hint> hints = new ArrayList<>();
        if (lines.size() > detailsVisible) hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.scroll", "Scroll")));
        hints.add(MenuPage.hint(keys.back(), t("common.back", "Back")));
        String position = lines.size() > detailsVisible
                ? t("common.range_of", Map.of("start", first + 1, "end", first + shown, "total", lines.size()),
                        (first + 1) + "-" + (first + shown) + " of " + lines.size()) : "";
        MenuPage.footer(canvas, position, MenuPage.DIM, hints);
    }

    // ── Results: the placement table and its lap-split details page ──────────

    private void updateResults(ViewInput input) {
        if (input.back()) {
            resultsPage = resultsPage == ResultsPage.DETAILS ? ResultsPage.TABLE : ResultsPage.NONE;
            resultsScroll = 0;
            cues.accept(MenuCue.CANCEL);
            return;
        }
        if (input.accept() || input.details()) {
            resultsPage = resultsPage == ResultsPage.TABLE ? ResultsPage.DETAILS : ResultsPage.TABLE;
            resultsScroll = 0;
            cues.accept(MenuCue.CONFIRM);
            return;
        }
        int step = input.up() ? -1 : input.down() ? 1 : 0;
        int next = Math.clamp(resultsScroll + step, 0, Math.max(0, resultsTotal - resultsVisible));
        if (next != resultsScroll) cues.accept(MenuCue.NAVIGATE);
        resultsScroll = next;
    }

    /** True while a results page is open (tests). */
    boolean isShowingResults() { return resultsPage != ResultsPage.NONE; }

    /** The shown results lines as drawn, cells joined by " | " (tests). */
    List<String> resultsVisibleLines() { return resultsShown; }

    private List<String> resultsShown = List.of();

    /** Width of a time column: every ROM clock and Time Attack time is seven tabular cells. */
    private static int timeColumn() { return com.openggf.mods.ui.CompactFont.width("0'00\"00", 1); }

    /** Width of the state column: its widest value. */
    private static int stateColumn() { return com.openggf.mods.ui.CompactFont.width("UNVERIFIED", 1); }

    private static final int COLUMN_GAP = 8;
    private static final int HEADER_ROW = 11;

    private void drawResults(SceneCanvas canvas) {
        int width = canvas.width();
        CompetitionHudState round = competition.get();
        boolean arena = round.isArena();
        boolean ended = coordinator.session().phase() == ClientRaceSession.Phase.ROUND_END;
        String title = resultsPage == ResultsPage.DETAILS
                ? (arena ? t("results.title.lap_splits", "LAP SPLITS") : t("results.title.notes", "RESULT NOTES"))
                : (ended ? t("results.title.results", "RESULTS") : t("results.title.finish_order", "FINISH ORDER"));
        String subtitle = roundTrackWords(round);
        if (round.unverified()) MenuPage.page(canvas, title, t("badge.unverified", "UNVERIFIED"), MenuPage.AMBER, subtitle);
        else MenuPage.page(canvas, title, ended ? null : t("badge.live", "LIVE"), subtitle);
        int bodyTop = MenuPage.bodyTop(subtitle) + 1;
        List<CompetitionHudState.PlacementRow> rows = MultiplayerHudRenderer.displayOrder(round.placements());
        if (resultsPage == ResultsPage.TABLE) drawTable(canvas, round, rows, bodyTop);
        else drawSplits(canvas, round, rows, bodyTop);
        List<MenuPage.Hint> hints = new ArrayList<>();
        if (resultsTotal > resultsVisible) hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.scroll", "Scroll")));
        hints.add(MenuPage.hint(keys.confirm(), resultsPage == ResultsPage.TABLE
                ? (arena ? t("results.hint.splits", "Splits") : t("results.hint.notes", "Notes"))
                : t("results.hint.table", "Table")));
        hints.add(MenuPage.hint(keys.back(), t("common.back", "Back")));
        int endRow = Math.min(resultsTotal, resultsScroll + resultsVisible);
        String position = resultsTotal > resultsVisible
                ? t("common.range_of", Map.of("start", resultsScroll + 1, "end", endRow, "total", resultsTotal),
                        (resultsScroll + 1) + "-" + endRow + " of " + resultsTotal) : "";
        MenuPage.footer(canvas, position, MenuPage.DIM, hints);
    }

    /** The round's track in words ("Azure Lake, 5 laps"), from the round's configuration. */
    private String roundTrackWords(CompetitionHudState round) {
        ControlMessage.RoundConfig config = coordinator.session().roundConfig();
        if (config == null) config = configuredRound;
        String key = trackKey(config.gameId(), config.trackKind(), config.zone(), config.act());
        String words = MenuPage.words(MultiplayerHudRenderer.trackLabel(key));
        if (round.isArena() && round.lapCount() > 0) {
            return t("results.subtitle.arena", Map.of("track", words, "laps", round.lapCount()),
                    words + ", " + round.lapCount() + " laps");
        }
        return words;
    }

    private void drawTable(SceneCanvas canvas, CompetitionHudState round, List<CompetitionHudState.PlacementRow> rows, int tableTop) {
        int width = canvas.width();
        int x = MenuPage.MARGIN + 6;
        int right = width - MenuPage.MARGIN - 6;
        String colName = t("results.col.name", "NAME");
        String colTotal = t("results.col.total", "TOTAL");
        String colBest = t("results.col.best", "BEST");
        String colState = t("results.col.state", "STATE");
        String badgeVerified = t("badge.verified", "VERIFIED");
        String badgePending = t("badge.pending", "PENDING");
        String badgeUnverified = t("badge.unverified", "UNVERIFIED");
        String badgeDnf = t("badge.dnf", "DNF");
        String badgeDns = t("badge.dns", "DNS");
        String[] states = {badgeVerified, badgePending, badgeUnverified, badgeDnf, badgeDns};
        String[] headers = round.isArena() ? new String[] {colName, colTotal, colBest, colState}
                : new String[] {colName, colTotal, colState};
        boolean stateNames = LocalizedText.anyNames(states);
        boolean headerNames = LocalizedText.anyNames(headers);
        int stateW = Math.max(stateColumn(), LocalizedText.compactWidth(canvas, colState, headerNames));
        for (String state : states) stateW = Math.max(stateW, LocalizedText.compactWidth(canvas, state, stateNames));
        int stateX = right - stateW;
        int bestX = !round.isArena() ? stateX : stateX - COLUMN_GAP
                - Math.max(timeColumn(), LocalizedText.compactWidth(canvas, colBest, headerNames));
        int totalX = bestX - COLUMN_GAP - Math.max(timeColumn(), LocalizedText.compactWidth(canvas, colTotal, headerNames));
        int characterX = totalX - COLUMN_GAP - 5;
        int nameX = x + com.openggf.mods.ui.CompactFont.width("00", 1) + 4;
        // The headings, then a rule under the lowest letter of any of them.
        int above = 0;
        int below = 0;
        for (String header : headers) {
            int[] covered = LocalizedText.compactRows(header, headerNames);
            above = Math.max(above, covered[0]);
            below = Math.max(below, covered[1]);
        }
        int headerY = tableTop + Math.max(1, above - 2);
        LocalizedText.drawCompact(canvas, "#", x, headerY, MenuPage.DIM);
        LocalizedText.drawCompact(canvas, LocalizedText.fitCompact(canvas, colName, characterX - 6 - nameX, lang(), headerNames),
                nameX, headerY, MenuPage.DIM, headerNames);
        LocalizedText.drawCompact(canvas, colTotal, totalX, headerY, MenuPage.DIM, headerNames);
        if (round.isArena()) LocalizedText.drawCompact(canvas, colBest, bestX, headerY, MenuPage.DIM, headerNames);
        LocalizedText.drawCompact(canvas, colState, stateX, headerY, MenuPage.DIM, headerNames);
        canvas.fill(x, headerY + below + 1, right - x, 1, 0xFF24418A);
        int y = headerY + below + 3;
        int rowPitch = MenuPage.rowHeight(states);
        resultsVisible = Math.max(1, (MenuPage.FOOTER_Y - 2 - y) / rowPitch);
        resultsTotal = rows.size();
        resultsScroll = Math.clamp(resultsScroll, 0, Math.max(0, resultsTotal - resultsVisible));
        List<String> shown = new ArrayList<>();
        int localSlot = coordinator.session().localSlot();
        int rowsTop = y;
        for (int i = resultsScroll; i < Math.min(rows.size(), resultsScroll + resultsVisible); i++) {
            CompetitionHudState.PlacementRow row = rows.get(i);
            boolean finished = row.outcome() == CompetitionHudState.Outcome.FINISHED;
            if (row.slot() >= 0 && row.slot() == localSlot) {
                canvas.fill(MenuPage.MARGIN + 2, y, width - 2 * MenuPage.MARGIN - 4, rowPitch, 0x26FFFFFF);
            }
            String rank = finished ? Integer.toString(row.rank()) : "-";
            String character = row.character().isEmpty() ? "?" : row.character().substring(0, 1)
                    .toUpperCase(java.util.Locale.ROOT);
            String total = finished ? MultiplayerHudRenderer.placementTime(round, row, messages) : "--";
            String best = row.bestLapFrames() > 0 ? LapTimeFormat.lap(row.bestLapFrames()) : "--";
            String state = finished ? switch (row.verifyState()) {
                case VERIFIED -> badgeVerified;
                case PENDING -> badgePending;
                case UNVERIFIED -> badgeUnverified;
            } : (row.outcome() == CompetitionHudState.Outcome.DNF ? badgeDnf : badgeDns);
            int stateColour = !finished ? row.outcome() == CompetitionHudState.Outcome.DNF ? MenuPage.RED : MenuPage.DIM
                    : switch (row.verifyState()) {
                        case VERIFIED -> MenuPage.GREEN;
                        case PENDING -> MenuPage.DIM;
                        case UNVERIFIED -> MenuPage.AMBER;
                    };
            int compactY = y + resultCapitals(rowPitch);
            com.openggf.mods.ui.CompactFont.draw(canvas, rank, x, compactY, 1, finished ? MenuPage.TEXT : MenuPage.DIM);
            int markWidth = row.taintedSwap() ? com.openggf.mods.ui.CompactFont.width("*", 1) + 3 : 0;
            String name = LocalizedText.fitBody(canvas, FullTextReader.readable(row.name()),
                    Math.max(12, characterX - 6 - nameX - markWidth), lang());
            LocalizedText.drawCompact(canvas, name, nameX, compactY, row.slot() >= 0 ? nameColour(row.slot()) : VALUE, true);
            if (row.taintedSwap()) com.openggf.mods.ui.CompactFont.draw(canvas, "*",
                    nameX + LocalizedText.bodyWidth(canvas, name) + 3,
                    compactY, 1, MenuPage.DIM);
            com.openggf.mods.ui.CompactFont.draw(canvas, character, characterX, compactY, 1, MenuPage.MUTED);
            HudTextLayout.compact(canvas, total, totalX, compactY, finished ? MenuPage.TEXT : MenuPage.DIM);
            if (round.isArena()) HudTextLayout.compact(canvas, best, bestX, compactY, MenuPage.MUTED);
            LocalizedText.drawCompact(canvas, state, stateX, compactY, stateColour, stateNames);
            shown.add(String.join(" | ", rank, row.name() + (row.taintedSwap() ? " *" : ""), character, total,
                    round.isArena() ? best : "", state));
            y += rowPitch;
        }
        MenuPage.scrollbar(canvas, width - MenuPage.MARGIN - 2, rowsTop,
                resultsVisible * rowPitch, resultsScroll, resultsVisible, resultsTotal);
        resultsShown = List.copyOf(shown);
    }

    /** Rows from the top of a results row to its capitals. */
    private static int resultCapitals(int rowPitch) { return rowPitch > NameFont.LINE_HEIGHT ? 4 : 2; }

    /** A racer's line, their laps, or a note under them ({@code shaped} as in {@link DetailLine}). */
    private record SplitLine(CompetitionHudState.PlacementRow row, String text, boolean laps, boolean shaped, int start) {
        SplitLine(CompetitionHudState.PlacementRow row, String text, boolean laps, boolean shaped) {
            this(row, text, laps, shaped, 0);
        }
        SplitLine(CompetitionHudState.PlacementRow row, String text, boolean laps) {
            this(row, text, laps, LocalizedText.needsShaping(text));
        }
    }

    private void drawSplits(SceneCanvas canvas, CompetitionHudState round, List<CompetitionHudState.PlacementRow> rows, int splitsTop) {
        int width = canvas.width();
        int x = MenuPage.MARGIN + 6;
        int right = width - MenuPage.MARGIN - 6;
        int perLine = Math.max(1, (right - x - DETAIL_INDENT
                - com.openggf.mods.ui.CompactFont.width("00", 1) + 2) / (timeColumn() + 6));
        List<SplitLine> lines = new ArrayList<>();
        boolean tainted = false;
        for (CompetitionHudState.PlacementRow row : rows) {
            lines.add(new SplitLine(row, "", false));
            if (round.isArena()) {
                for (int lap = 0; lap < row.lapFrames().size(); lap += perLine) {
                    lines.add(new SplitLine(row, "", true, false, lap));
                }
            }
            if (!row.reason().isBlank()) {
                String outcomeLabel = row.outcome() == CompetitionHudState.Outcome.DNF ? t("badge.dnf", "DNF")
                        : row.outcome() == CompetitionHudState.Outcome.DNS ? t("badge.dns", "DNS")
                        : row.outcome().name();
                lines.add(new SplitLine(null, outcomeLabel + ": " + row.reason(), false));
            }
            if (row.taintedSwap()) {
                lines.add(new SplitLine(null, t("results.note.swap_moved", "* A teleport swap moved this run"), false));
                tainted = true;
            }
        }
        if (tainted) lines.add(new SplitLine(null, t("results.note.swap_footnote",
                "* The swap exchanged this racer's position with a rival's, so the time is not the racer's alone"), false));
        List<SplitLine> wrapped = new ArrayList<>();
        for (SplitLine line : lines) {
            if (line.row() != null) wrapped.add(line);
            else for (String part : MenuPage.wrap(canvas, line.text(), right - x - 6, lang())) {
                wrapped.add(new SplitLine(null, part, false, line.shaped()));
            }
        }
        int y = splitsTop;
        int splitPitch = NameFont.LINE_HEIGHT;
        for (SplitLine line : wrapped) if (line.shaped()) splitPitch = LocalizedText.SHAPED_LINE;
        resultsVisible = Math.max(1, (MenuPage.FOOTER_Y - 2 - y) / splitPitch);
        resultsTotal = wrapped.size();
        resultsScroll = Math.clamp(resultsScroll, 0, Math.max(0, resultsTotal - resultsVisible));
        List<String> shown = new ArrayList<>();
        for (int i = resultsScroll; i < Math.min(wrapped.size(), resultsScroll + resultsVisible); i++) {
            SplitLine line = wrapped.get(i);
            int compactY = y + resultCapitals(splitPitch);
            if (line.row() == null) {
                drawDetail(canvas, line.text(), line.shaped(), x + DETAIL_INDENT, y - 1, splitPitch, MenuPage.DIM);
                shown.add(line.text());
            } else if (!line.laps()) {
                CompetitionHudState.PlacementRow row = line.row();
                boolean finished = row.outcome() == CompetitionHudState.Outcome.FINISHED;
                String rank = finished ? Integer.toString(row.rank()) : "-";
                String total = MultiplayerHudRenderer.placementTime(round, row, messages);
                String character = MenuPage.sentence(row.character());
                int totalX = right - HudTextLayout.compactWidth(total, false);
                int characterWidth = NameFont.width(character);
                com.openggf.mods.ui.CompactFont.draw(canvas, rank, x, compactY, 1, MenuPage.TEXT);
                int nameX = x + com.openggf.mods.ui.CompactFont.width("00", 1) + 4;
                String name = LocalizedText.fitBody(canvas, FullTextReader.readable(row.name())
                        + (row.taintedSwap() ? " *" : ""), totalX - 8 - characterWidth - 6 - nameX, lang());
                LocalizedText.drawCompact(canvas, name, nameX, compactY, row.slot() >= 0 ? nameColour(row.slot()) : VALUE, true);
                LocalizedText.drawCompact(canvas, character, nameX + LocalizedText.bodyWidth(canvas, name) + 6, compactY,
                        MenuPage.MUTED, true);
                HudTextLayout.compact(canvas, total, totalX, compactY, finished ? MenuPage.TEXT : MenuPage.DIM);
                shown.add(rank + " | " + row.name() + " | " + character + " | " + total);
            } else {
                CompetitionHudState.PlacementRow row = line.row();
                int lapX = x + DETAIL_INDENT + com.openggf.mods.ui.CompactFont.width("00", 1) + 4;
                int bestIndex = row.lapFrames().indexOf(row.lapFrames().stream().min(Integer::compare).orElse(-1));
                List<String> laps = new ArrayList<>();
                for (int lap = line.start(); lap < Math.min(line.start() + perLine, row.lapFrames().size()); lap++) {
                    String time = LapTimeFormat.lap(row.lapFrames().get(lap));
                    HudTextLayout.compact(canvas, time, lapX, compactY, lap == bestIndex ? MenuPage.GOLD : MenuPage.MUTED);
                    lapX += timeColumn() + 6;
                    laps.add(time);
                }
                shown.add("  " + String.join(" ", laps));
            }
            y += splitPitch;
        }
        MenuPage.scrollbar(canvas, width - MenuPage.MARGIN - 2, splitsTop,
                resultsVisible * splitPitch, resultsScroll, resultsVisible, resultsTotal);
        resultsShown = List.copyOf(shown);
    }

    /** The shown Room details lines as drawn: a fact's label then its text (tests read the whole page). */
    List<String> detailsVisibleLines() { return detailsShown; }

    int detailsFirstLine() { return detailsScroll == Integer.MAX_VALUE ? 0 : detailsScroll; }

}
