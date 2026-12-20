package openggf.timeattack.mp;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.ui.NameFont;
import com.openggf.mods.ui.CompactFont;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.ChatMode;
import openggf.timeattack.ui.LocalizedText;
import openggf.timeattack.ui.MenuCue;
import openggf.timeattack.ui.MenuPage;
import openggf.timeattack.ui.FullTextReader;
import openggf.timeattack.ui.ViewInput;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * The master-server room browser, drawn as a Time Attack scene view: room pages refresh every
 * two seconds (and on request), every listed room stays reachable, and rooms are created as
 * relay or direct. List replies arrive on a network thread and are only published to the view
 * during {@link #update}, so drawing never changes what the player is pointing at.
 */
public final class ServerBrowserView {
    private static final int VISIBLE_ROOMS = 4;
    private static final long REFRESH_INTERVAL_MILLIS = 2000;

    private enum Focus { ROOMS, CREATE, CODE, REFRESH, PAGE }

    /** What the browser asks its owner to do. */
    public interface Actions {
        void join(ControlMessage.RoomSummary room);

        void create(String routing);

        default void joinCode() { }

        void back();
    }

    private record RefreshResult(ControlMessage.RoomListResult result, Throwable error) {
    }

    private final RoomDirectory directory;
    private final String gameId;
    private final ChatMode requestedChatMode;
    private final Actions actions;
    private final Consumer<MenuCue> cues;
    private final LongSupplier clockMillis;
    private final ModMessages messages;
    private final AtomicReference<RefreshResult> pendingRefresh = new AtomicReference<>();
    private volatile boolean active = true;
    private final FullTextReader reader;
    private Focus focus = Focus.ROOMS;
    private List<ControlMessage.RoomSummary> rooms = List.of();
    private LocalizedText.Message status;
    private boolean showingRoomStatus;
    private boolean loadingStatus = true;
    private boolean problemStatus;
    private boolean ownerReport;
    private boolean refreshInFlight;
    private int selected;
    private boolean selectedRoomClosed;
    private int page;
    private int totalPages;
    private String createRouting = "RELAY";
    private long lastRefreshAt = Long.MIN_VALUE;
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();

    public ServerBrowserView(RoomDirectory directory, String gameId, Actions actions,
                             Consumer<MenuCue> cues, LongSupplier clockMillis) {
        this(directory, gameId, actions, cues, clockMillis, ChatMode.FULL_CHAT, null);
    }

    public ServerBrowserView(RoomDirectory directory, String gameId, Actions actions,
                             Consumer<MenuCue> cues, LongSupplier clockMillis, ChatMode requestedChatMode) {
        this(directory, gameId, actions, cues, clockMillis, requestedChatMode, null);
    }

    public ServerBrowserView(RoomDirectory directory, String gameId, Actions actions,
                             Consumer<MenuCue> cues, LongSupplier clockMillis, ChatMode requestedChatMode,
                             ModMessages messages) {
        this.requestedChatMode = Objects.requireNonNull(requestedChatMode, "requestedChatMode");
        this.directory = Objects.requireNonNull(directory, "directory");
        this.gameId = Objects.requireNonNull(gameId, "gameId");
        this.actions = Objects.requireNonNull(actions, "actions");
        this.cues = Objects.requireNonNull(cues, "cues");
        this.clockMillis = Objects.requireNonNull(clockMillis, "clockMillis");
        this.messages = messages;
        this.reader = new FullTextReader(messages);
        this.status = LocalizedText.Message.of("browser.loading", "Loading rooms...");
        refresh(clockMillis.getAsLong());
    }

    private String t(String id, String fallback) { return messages == null ? fallback : messages.text(id); }

    private String t(String id, Map<String, ?> args, String fallback) {
        return messages == null ? fallback : messages.text(id, args);
    }

    private String lang() { return messages == null ? "en" : messages.languageTag(); }

    public void update(ViewInput input) {
        keys = MenuPage.Keys.of(input, keys);
        if (!active) {
            return;
        }
        applyPendingRefresh();
        long now = clockMillis.getAsLong();
        if (!directory.isOpen()) {
            ownerReport = false;
            loadingStatus = false;
            problemStatus = true;
            showingRoomStatus = false;
            status = LocalizedText.Message.of("browser.status.master_lost", "Master connection lost");
        } else if (lastRefreshAt == Long.MIN_VALUE || now - lastRefreshAt >= REFRESH_INTERVAL_MILLIS) {
            refresh(now);
        }
        if (reader.handle(input, this::detailsText)) return;
        if (input.back()) {
            deactivate();
            cues.accept(MenuCue.CANCEL);
            actions.back();
            return;
        }
        Focus beforeFocus = focus;
        int beforeSelected = selected;
        int beforePage = page;
        String beforeRouting = createRouting;
        if (input.up()) move(-1);
        if (input.down()) move(1);
        int delta = input.left() ? -1 : input.right() ? 1 : 0;
        if (delta != 0) {
            if (focus == Focus.CREATE) createRouting = createRouting.equals("RELAY") ? "DIRECT" : "RELAY";
            else changePage(delta, now);
        }
        if (beforeFocus != focus || beforeSelected != selected || beforePage != page
                || !beforeRouting.equals(createRouting)) {
            if (selectedRoomClosed) {
                selectedRoomClosed = false;
                problemStatus = false;
                loadingStatus = false;
                showingRoomStatus = true;
                status = roomStatusMessage();
            }
            dropReport();
            cues.accept(MenuCue.NAVIGATE);
        }
        if (input.keyPressed(SceneKeys.R)) manualRefresh(now);
        if (input.keyPressed(SceneKeys.J)) {
            dropReport();
            actions.joinCode();
            cues.accept(MenuCue.CONFIRM);
            return;
        }
        if (input.keyPressed(SceneKeys.C)) {
            dropReport();
            actions.create(createRouting);
            cues.accept(MenuCue.CONFIRM);
            return;
        }
        if (input.accept()) {
            switch (focus) {
                case ROOMS -> {
                    List<ControlMessage.RoomSummary> snapshot = rooms;
                    if (selected < snapshot.size()) {
                        dropReport();
                        actions.join(snapshot.get(selected));
                        cues.accept(MenuCue.CONFIRM);
                    } else {
                        cues.accept(MenuCue.ERROR);
                    }
                }
                case CREATE -> {
                    dropReport();
                    actions.create(createRouting);
                    cues.accept(MenuCue.CONFIRM);
                }
                case CODE -> { dropReport(); actions.joinCode(); cues.accept(MenuCue.CONFIRM); }
                case REFRESH -> manualRefresh(now);
                case PAGE -> {
                    int previousPage = page;
                    changePage(1, now);
                    if (previousPage != page) cues.accept(MenuCue.NAVIGATE);
                }
            }
        }
    }

    /** Stops publishing replies: a late list result can no longer change a closed browser. */
    public void deactivate() {
        active = false;
        pendingRefresh.set(null);
    }

    /**
     * A status line from the owner (a failed join or create). It stays, even over an empty room
     * list and through refreshes, until the player moves, refreshes, joins or creates.
     */
    public void showStatus(String message) {
        if (message != null && !message.isBlank()) {
            showStatus(LocalizedText.Message.literal(message));
        }
    }

    /** Deferred status line from the owner so it follows live language switches. */
    public void showStatus(LocalizedText.Message message) {
        if (message != null && !message.isEmpty()) {
            status = message;
            loadingStatus = false;
            problemStatus = true;
            ownerReport = true;
            showingRoomStatus = false;
        }
    }

    /** The player acted: the owner's report gives way to the browser's own status. */
    private void dropReport() {
        if (!ownerReport) return;
        ownerReport = false;
        problemStatus = false;
        loadingStatus = false;
        showingRoomStatus = true;
        status = roomStatusMessage();
    }

    private void manualRefresh(long now) {
        if (!directory.isOpen()) {
            cues.accept(MenuCue.ERROR);
            return;
        }
        if (refreshInFlight) return;
        dropReport();
        refresh(now);
        cues.accept(MenuCue.CONFIRM);
    }

    private void move(int delta) {
        int count = rooms.size();
        int current = focus == Focus.ROOMS ? Math.min(selected, Math.max(0, count - 1))
                : count + focus.ordinal() - 1;
        int next = Math.floorMod(current + delta, count + 4);
        if (next < count) {
            focus = Focus.ROOMS;
            selected = next;
        } else {
            focus = Focus.values()[next - count + 1];
        }
    }

    private void changePage(int delta, long now) {
        int next = Math.clamp(page + delta, 0, Math.max(0, totalPages - 1));
        if (next != page && !refreshInFlight) {
            page = next;
            selected = 0;
            rooms = List.of();
            status = LocalizedText.Message.of("browser.loading", "Loading rooms...");
            loadingStatus = true;
            problemStatus = false;
            showingRoomStatus = false;
            refresh(now);
        }
    }

    public void draw(SceneCanvas canvas) {
        if (reader.draw(canvas)) return;
        int width = canvas.width();
        String subtitle = t("browser.subtitle", "Rooms listed on your master server");
        MenuPage.page(canvas, t("browser.title", "ROOMS"), MenuPage.gameName(gameId), subtitle);
        List<ControlMessage.RoomSummary> snapshot = rooms;
        int top = MenuPage.bodyTop(canvas, subtitle) - 2;
        int visibleRooms = top > MenuPage.BODY_TOP - 2 ? Math.max(2, VISIBLE_ROOMS - 1) : VISIBLE_ROOMS;
        int first = selected / visibleRooms * visibleRooms;
        if (snapshot.isEmpty()) {
            MenuPage.icon(canvas, MenuPage.Tone.INFO, MenuPage.MARGIN + 6, top + 6);
            String heading = loadingStatus ? t("browser.loading_heading", "Loading rooms")
                    : t("browser.empty_heading", "No rooms yet");
            LocalizedText.drawBody(canvas, heading, MenuPage.MARGIN + 16, top + 3, MenuPage.TEXT);
            if (!loadingStatus) MenuPage.paragraph(canvas,
                    t("browser.empty_body", "Create one below, or refresh in a moment."),
                    MenuPage.MARGIN + 16, top + 3 + LocalizedText.bodyHeight(canvas, heading), width - 40, 2, MenuPage.DIM, lang());
        }
        boolean mixedModes = snapshot.stream().map(ControlMessage.RoomSummary::mode).distinct().count() > 1;
        String officialTag = t("badge.official", "OFFICIAL");
        String sharedTimes = RoomAccessView.sharedTimes(messages);
        for (int i = first; i < Math.min(snapshot.size(), first + visibleRooms); i++) {
            int y = top + (i - first) * CARD_PITCH;
            ControlMessage.RoomSummary room = snapshot.get(i);
            boolean focused = focus == Focus.ROOMS && i == selected;
            int cardWidth = width - 2 * MenuPage.MARGIN;
            if (focused) MenuPage.focus(canvas, MenuPage.MARGIN, y, cardWidth, CARD_PITCH - 2);
            else canvas.fill(MenuPage.MARGIN, y, cardWidth, CARD_PITCH - 2, 0xC0091A4A);
            String count = room.playerCount() + "/" + room.maxPlayers();
            int countX = width - MenuPage.MARGIN - 6 - CompactFont.width(count, 1);
            boolean competition = "COMPETITION".equals(room.mode());
            String mode = competition ? t("mode.competition_caps", "COMPETITION")
                    : t("mode.time_attack_caps", "TIME ATTACK");
            int modeWidth = mixedModes || focused ? MenuPage.tagWidth(canvas, mode) + 6 : 0;
            boolean official = OfficialRooms.isOfficial(room.roomId());
            int officialWidth = official ? MenuPage.tagWidth(canvas, officialTag) + 6 : 0;
            NameFont.draw(canvas, NameFont.fit(room.name(),
                            countX - 8 - MenuPage.MARGIN - 6 - modeWidth - officialWidth),
                    MenuPage.MARGIN + 6, y, focused ? MenuPage.TEXT : MenuPage.MUTED);
            if (modeWidth > 0) MenuPage.tag(canvas, countX - modeWidth, y + 1, mode,
                    competition ? MenuPage.CYAN : MenuPage.DIM);
            if (official) MenuPage.tag(canvas, countX - modeWidth - officialWidth, y + 1, officialTag, MenuPage.GOLD);
            CompactFont.draw(canvas, count, countX, y + 4, 1, MenuPage.TEXT);
            int x = MenuPage.MARGIN + 6;
            String track = MultiplayerHudRenderer.trackLabel(trackKey(room));
            String routingTag = routingCaps(room.routing());
            String chat = chatCaps(room.chatMode());
            String verification = RoomAccessView.verificationFact(room.verified(), messages);
            int timesColour = room.verified() ? MenuPage.GREEN : MenuPage.AMBER;
            int factRoom = cardWidth - 12;
            boolean chatFits = factsWidth(canvas, List.of(track, routingTag, chat, sharedTimes, verification)) <= factRoom;
            boolean sharedFits = chatFits
                    || factsWidth(canvas, List.of(track, routingTag, sharedTimes, verification)) <= factRoom;
            x = fact(canvas, x, y + 13, track, MenuPage.TEXT);
            x = fact(canvas, x, y + 13, routingTag, MenuPage.CYAN);
            if (chatFits) x = fact(canvas, x, y + 13, chat, MenuPage.DIM);
            if (sharedFits) x = fact(canvas, x, y + 13, sharedTimes, timesColour);
            fact(canvas, x, y + 13, verification, timesColour);
        }
        int pages = Math.max(1, totalPages);
        if (pages > 1 || snapshot.size() > visibleRooms) {
            MenuPage.scrollbar(canvas, width - MenuPage.MARGIN + 3, top, visibleRooms * CARD_PITCH - 2, first,
                    visibleRooms, Math.max(snapshot.size(), visibleRooms));
        }
        int statusY = top + visibleRooms * CARD_PITCH;
        String statusText = status.resolve(messages);
        if (ownerReport || !statusText.isEmpty() && !snapshot.isEmpty() && !showingRoomStatus
                || problemStatus) {
            MenuPage.Tone tone = problemStatus ? MenuPage.Tone.WARNING : MenuPage.Tone.INFO;
            MenuPage.icon(canvas, tone, MenuPage.MARGIN + 6, statusY + 3);
            String fittedStatus = LocalizedText.fitBody(canvas, statusText, width - 2 * MenuPage.MARGIN - 18, lang());
            LocalizedText.drawBody(canvas, fittedStatus, MenuPage.MARGIN + 16, statusY,
                    tone == MenuPage.Tone.INFO ? MenuPage.DIM : MenuPage.AMBER);
        }
        int y = statusY + NameFont.LINE_HEIGHT + 1;
        String createLbl = t("browser.row.create", "Create room");
        String pageLbl = t("common.page", "Page");
        int valueX = MenuPage.MARGIN + 6 + MenuPage.labelColumn(canvas, List.of(createLbl, pageLbl));
        rowField(canvas, y, valueX, Focus.CREATE, createLbl, createLabel());
        y += ACTION_PITCH;
        rowAction(canvas, y, Focus.CODE, t("browser.row.join_code", "Join by code"));
        y += ACTION_PITCH;
        rowAction(canvas, y, Focus.REFRESH, t("browser.row.refresh", "Refresh rooms"));
        y += ACTION_PITCH;
        rowField(canvas, y, valueX, Focus.PAGE, pageLbl,
                t("common.page_of", Map.of("page", page + 1, "total", pages), (page + 1) + " of " + pages));
        List<MenuPage.Hint> hints = new ArrayList<>();
        hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.choose", "Choose")));
        switch (focus) {
            case ROOMS -> { if (!snapshot.isEmpty()) hints.add(MenuPage.hint(keys.confirm(), t("menu.hint.join", "Join"))); }
            case CREATE -> hints.add(MenuPage.hint(keys.confirm(), t("menu.hint.create", "Create")));
            case CODE -> hints.add(MenuPage.hint(keys.confirm(), t("browser.hint.enter_code", "Enter code")));
            case REFRESH -> hints.add(MenuPage.hint(keys.confirm(), t("browser.hint.refresh", "Refresh")));
            case PAGE -> hints.add(MenuPage.hint(MenuPage.ARROWS_LR, pageLbl));
        }
        if (!keys.pad()) {
            hints.add(MenuPage.shortcut("J", t("browser.hint.code", "Code")));
            hints.add(MenuPage.shortcut("R", t("browser.hint.refresh", "Refresh")));
        }
        hints.add(MenuPage.hint(keys.back(), t("common.back", "Back")));
        MenuPage.footerWithDetails(canvas, keys, "", MenuPage.TEXT, hints, messages);
    }

    private static final int CARD_PITCH = 23;
    private static final int ACTION_PITCH = 12;

    private String routingLabel(String routing) {
        if ("RELAY".equals(routing)) return t("routing.relay", "Relay");
        if ("DIRECT".equals(routing)) return t("routing.direct", "Direct");
        return MenuPage.words(routing);
    }

    private String routingCaps(String routing) {
        if ("RELAY".equals(routing)) return t("routing.caps.relay", "RELAY");
        if ("DIRECT".equals(routing)) return t("routing.caps.direct", "DIRECT");
        return routing;
    }

    String createLabel() {
        ChatMode chat = "RELAY".equals(createRouting) ? requestedChatMode.intersect(ChatMode.QUICK_CHAT)
                : requestedChatMode;
        String routing = routingLabel(createRouting);
        String chatPart = switch (chat) {
            case OFF -> t("browser.create_chat_off", "chat off");
            case QUICK_CHAT -> t("browser.create_chat_quick", "quick chat");
            case FULL_CHAT -> t("browser.create_chat_full", "full chat");
        };
        return t("browser.create_label", Map.of("routing", routing, "chat", chatPart), routing + ", " + chatPart);
    }

    /** A compact capital fact with a dot after it; returns where the next one starts. */
    private static int fact(SceneCanvas canvas, int x, int y, String text, int argb) {
        if (x > MenuPage.MARGIN + 6) {
            canvas.fill(x, y + 3, 2, 2, MenuPage.FAINT);
            x += 6;
        }
        LocalizedText.drawCompact(canvas, text, x, y, argb);
        return x + LocalizedText.compactWidth(canvas, text) + 5;
    }

    /** Pixels {@link #fact} needs for {@code facts} in a row, dots included. */
    private static int factsWidth(SceneCanvas canvas, List<String> facts) {
        int width = 0;
        for (String fact : facts) width += (width > 0 ? 6 : 0) + LocalizedText.compactWidth(canvas, fact) + 5;
        return width - 5;
    }

    /** The room's track as a protocol key: arenas are {@code game:arena:N}. */
    private static String trackKey(ControlMessage.RoomSummary room) {
        return RaceLobbyView.trackKey(room.gameId(), room.trackKind(), room.zone(), room.act());
    }

    private void rowAction(SceneCanvas canvas, int y, Focus item, String label) {
        MenuPage.action(canvas, y, label, focus == item, true);
    }

    private void rowField(SceneCanvas canvas, int y, int valueX, Focus item, String label, String value) {
        MenuPage.field(canvas, y, valueX, label, value, MenuPage.TEXT, focus == item, true);
    }

    /** The page's complete text: the selected room's facts and every action's value, whole. */
    private FullTextReader.Text detailsText() {
        FullTextReader.Text text = FullTextReader.Text.of(t("browser.title", "ROOMS"),
                        t("browser.subtitle", "Rooms listed on your master server"))
                .field(t("menu.row.game", "Game"), MenuPage.gameName(gameId))
                .field(t("common.status", "Status"), status.resolve(messages));
        if (rooms.isEmpty()) text.line(loadingStatus ? t("browser.loading", "Loading rooms...")
                : t("browser.empty_details", "No rooms yet. Create one below, or refresh in a moment."));
        if (selected < rooms.size()) {
            ControlMessage.RoomSummary room = rooms.get(selected);
            text.section(t("browser.details.section_selected", "Selected room"))
                    .field(t("settings.row.name", "Name"), room.name());
            if (OfficialRooms.isOfficial(room.roomId())) {
                text.field(t("browser.details.host", "Host"),
                        t("browser.details.official_host", "None: an official room the server runs. Rounds start on their own."));
            }
            text.field(t("menu.row.mode", "Mode"), "COMPETITION".equals(room.mode())
                            ? t("mode.competition", "Competition") : t("mode.time_attack", "Time Attack"))
                    .field(t("menu.row.track", "Track"), MenuPage.words(MultiplayerHudRenderer.trackLabel(trackKey(room))))
                    .field(t("browser.details.players", "Players"),
                            t("common.count_of", Map.of("count", room.playerCount(), "total", room.maxPlayers()),
                                    room.playerCount() + " of " + room.maxPlayers()))
                    .field(t("browser.details.routing", "Routing"), routingLabel(room.routing()))
                    .field(t("browser.details.chat", "Chat"), chatLabel(room.chatMode()))
                    .field(t("browser.details.results", "Results"), RoomAccessView.timesSharedFull(room.verified(), messages));
            if ("RELAY".equals(room.routing())) {
                text.field(t("browser.details.checks", "Checks"), RoomAccessView.spotCheck(messages));
            } else if ("DIRECT".equals(room.routing())) {
                text.field(t("browser.details.address", "Address"),
                        t("browser.details.direct_ip_note", "You can see the host's IP address when joining."));
            }
        }
        int pages = Math.max(1, totalPages);
        return text.section(t("browser.details.section_actions", "Actions"))
                .field(t("browser.row.create", "Create room"), createLabel())
                .field(t("common.page", "Page"),
                        t("common.page_of", Map.of("page", page + 1, "total", pages), (page + 1) + " of " + pages));
    }

    List<String> detailsVisibleLines() { return reader.visibleLines(); }

    int detailsFirstLine() { return reader.firstVisibleLine(); }

    private String chatLabel(String value) {
        ChatMode mode = ChatMode.parse(value);
        if (mode == null) return "?";
        if (messages == null) return mode.label();
        return switch (mode) {
            case FULL_CHAT -> messages.text("chat_mode.full_chat");
            case QUICK_CHAT -> messages.text("chat_mode.quick_chat");
            case OFF -> messages.text("chat_mode.off");
        };
    }

    private String chatCaps(String value) {
        ChatMode mode = ChatMode.parse(value);
        if (mode == null) return "?";
        if (messages == null) return mode.label().toUpperCase(java.util.Locale.ROOT);
        return switch (mode) {
            case FULL_CHAT -> messages.text("chat_mode.caps.full_chat");
            case QUICK_CHAT -> messages.text("chat_mode.caps.quick_chat");
            case OFF -> messages.text("chat_mode.caps.off");
        };
    }

    private void refresh(long now) {
        if (refreshInFlight || !directory.isOpen()) {
            return;
        }
        refreshInFlight = true;
        lastRefreshAt = now;
        directory.listRooms(gameId, page).whenComplete((result, error) -> {
            // Publish one immutable result; only update() may change visible state.
            if (active) pendingRefresh.set(new RefreshResult(result, error));
        });
    }

    private void applyPendingRefresh() {
        RefreshResult completion = pendingRefresh.getAndSet(null);
        if (completion == null) return;
        refreshInFlight = false;
        if (completion.error() != null) {
            if (!ownerReport) {
                status = LocalizedText.Message.of("browser.status.list_unavailable", "Room list unavailable");
                loadingStatus = false;
                problemStatus = true;
                showingRoomStatus = false;
            }
            cues.accept(MenuCue.ERROR);
            return;
        }
        String selectedId = selected < rooms.size() ? rooms.get(selected).roomId() : null;
        ControlMessage.RoomListResult result = completion.result();
        rooms = List.copyOf(result.rooms());
        int matched = -1;
        for (int i = 0; i < rooms.size(); i++) {
            if (rooms.get(i).roomId().equals(selectedId)) {
                matched = i;
                break;
            }
        }
        selected = matched >= 0 ? matched : Math.min(selected, Math.max(0, rooms.size() - 1));
        if (selectedId != null && matched < 0 && focus == Focus.ROOMS) {
            focus = Focus.REFRESH;
            selectedRoomClosed = true;
        } else if (rooms.isEmpty() && focus == Focus.ROOMS) {
            focus = Focus.CREATE;
        }
        totalPages = result.totalPages();
        if (!ownerReport) {
            loadingStatus = false;
            problemStatus = selectedRoomClosed;
            showingRoomStatus = !selectedRoomClosed;
            status = selectedRoomClosed
                    ? LocalizedText.Message.of("browser.status.selected_closed", "Selected room closed")
                    : roomStatusMessage();
        }
    }

    private LocalizedText.Message roomStatusMessage() {
        return rooms.isEmpty()
                ? LocalizedText.Message.of("browser.status.no_rooms", "No rooms found")
                : LocalizedText.Message.of("browser.status.page",
                        Map.of("page", page + 1, "total", Math.max(1, totalPages)),
                        "Page " + (page + 1) + "/" + Math.max(1, totalPages));
    }
}
