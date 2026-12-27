package openggf.timeattack;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.NameFont;
import openggf.timeattack.mp.VoteTrackPools;
import openggf.timeattack.ui.LocalizedText;
import openggf.timeattack.ui.MenuCue;
import openggf.timeattack.ui.MenuPage;
import openggf.timeattack.ui.FullTextReader;
import openggf.timeattack.ui.TextEntry;
import openggf.timeattack.ui.TrackBadges;
import openggf.timeattack.ui.ViewInput;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The room owner's vote-pool editor for one game (the menu's game, so only games whose ROM is
 * available). The list page shows the built-in default pool and the saved custom pools; NEW POOL
 * and the default row start a pool from the default pool's acts. The edit page names the pool and
 * adds or removes any act of {@link TimeAttackTrackCatalog#eligibleFor} &mdash; the acts of this
 * game that end in a results tally &mdash; then saves it in {@link TimeAttackSettings}. A pool
 * holds {@value VoteTrackPools#MIN_KEYS} to {@value VotePool#MAX_ACTS} acts: rooms carry at most
 * 32 vote tracks, and a vote offers three acts other than the one just raced.
 *
 * <p>For a Competition room of Sonic 3&amp;K the edit page adds an ARENAS group under its own
 * caption: the five Competition arenas, which race in no other mode. A Time Attack room never lists
 * them, and saving keeps any arena a pool already holds rather than dropping it unseen; the room's
 * pool check then explains why that pool cannot host Time Attack.
 */
public final class VotePoolEditorView {
    private static final int VISIBLE_ROWS = 11;

    private final TimeAttackSettings settings;
    private final String gameId;
    private final Runnable changed;
    private final Consumer<MenuCue> cues;
    private final ModMessages messages;
    private final List<TimeAttackTrackCatalog.Track> eligible;
    /** The arenas the edit page lists: S3K's in a Competition room, otherwise none. */
    private final List<TimeAttackTrackCatalog.Track> arenas;
    private final List<String> gameCharacters;
    private boolean closeRequested;
    private int focus;
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();
    private int scroll;
    /** Rows of the current list the last drawn page showed; fewer in a taller script. */
    private int visibleRows = VISIBLE_ROWS;
    private LocalizedText.Message status = LocalizedText.Message.empty();
    private MenuPage.Tone statusTone = MenuPage.Tone.WARNING;
    private final FullTextReader reader;

    // Edit page state; null editing means the list page is shown.
    private String editing;
    private boolean editingNew;
    private String draftName;
    private final Set<String> draftActs = new LinkedHashSet<>();
    private TextEntry nameEditor;

    /**
     * @param gameId  the room's game; the editor lists only its acts
     * @param changed runs after a pool is saved or deleted (the owner saves the settings)
     */
    public VotePoolEditorView(TimeAttackSettings settings, String gameId, Runnable changed, Consumer<MenuCue> cues) {
        this(settings, gameId, CompetitionRoomSettings.Mode.TIME_ATTACK, changed, cues);
    }

    /** @param mode the room's race mode, which decides whether the arenas are listed */
    public VotePoolEditorView(TimeAttackSettings settings, String gameId, CompetitionRoomSettings.Mode mode,
                              Runnable changed, Consumer<MenuCue> cues) {
        this(settings, gameId, mode, changed, cues, null);
    }

    public VotePoolEditorView(TimeAttackSettings settings, String gameId, CompetitionRoomSettings.Mode mode,
                              Runnable changed, Consumer<MenuCue> cues, ModMessages messages) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.gameId = Objects.requireNonNull(gameId, "gameId");
        this.changed = Objects.requireNonNull(changed, "changed");
        this.cues = Objects.requireNonNull(cues, "cues");
        this.messages = messages;
        this.reader = new FullTextReader(messages);
        this.eligible = TimeAttackTrackCatalog.eligibleFor(gameId).stream()
                .filter(track -> track.modes().contains(Objects.requireNonNull(mode, "mode"))).toList();
        this.arenas = TimeAttackTrackCatalog.eligibleFor(gameId, mode).stream()
                .filter(track -> track.group() == TimeAttackTrackCatalog.Group.ARENAS).toList();
        Set<String> characters = new LinkedHashSet<>();
        eligible.forEach(track -> characters.addAll(track.characters()));
        this.gameCharacters = List.copyOf(characters);
    }

    private String t(String id, String fallback) { return messages == null ? fallback : messages.text(id); }

    private String t(String id, Map<String, ?> args, String fallback) {
        return messages == null ? fallback : messages.text(id, args);
    }

    private String lang() { return messages == null ? "en" : messages.languageTag(); }

    public void update(ViewInput input) {
        keys = MenuPage.Keys.of(input, keys);
        if (nameEditor != null) {
            switch (nameEditor.update(input)) {
                case ACCEPTED -> {
                    draftName = nameEditor.acceptedName();
                    nameEditor = null;
                    status = LocalizedText.Message.empty();
                    cues.accept(MenuCue.CONFIRM);
                }
                case CANCELLED -> {
                    nameEditor = null;
                    cues.accept(MenuCue.CANCEL);
                }
                case NONE -> { }
            }
            return;
        }
        if (reader.handle(input, this::detailsText)) return;
        if (editing == null) {
            updateList(input);
        } else {
            updateEdit(input);
        }
    }

    // ── List page: DEFAULT, saved pools, NEW POOL, BACK ──────────────────

    private List<String> listRows() {
        List<String> rows = new ArrayList<>();
        rows.add("DEFAULT");
        settings.votePools(gameId).forEach(pool -> rows.add("pool:" + pool.name()));
        if (settings.votePools(gameId).size() < TimeAttackSettings.MAX_VOTE_POOLS_PER_GAME) rows.add("NEW");
        rows.add("BACK");
        return rows;
    }

    private void updateList(ViewInput input) {
        if (input.back()) {
            closeRequested = true;
            cues.accept(MenuCue.CANCEL);
            return;
        }
        List<String> rows = listRows();
        moveFocus(input, rows.size());
        if (!input.accept()) return;
        String row = rows.get(focus);
        switch (row) {
            case "BACK" -> {
                closeRequested = true;
                cues.accept(MenuCue.CANCEL);
            }
            case "DEFAULT", "NEW" -> openNew();
            default -> openExisting(row.substring("pool:".length()));
        }
    }

    private void openNew() {
        editing = "";
        editingNew = true;
        draftName = freshName();
        draftActs.clear();
        for (String key : VoteTrackPools.forGame(gameId)) draftActs.add(key.substring(gameId.length() + 1));
        enterEditPage();
    }

    private void openExisting(String name) {
        VotePool pool = settings.votePool(gameId, name).orElse(null);
        if (pool == null) return;
        editing = name;
        editingNew = false;
        draftName = name;
        draftActs.clear();
        // An older pool may hold a solo-only exit act; drop it, since the editor lists no row to clear it.
        // Arenas a Time Attack page does not list are kept, as save() keeps them.
        Set<String> soloOnly = new java.util.HashSet<>();
        TimeAttackTrackCatalog.eligibleFor(gameId).stream().filter(track -> track.modes().isEmpty())
                .forEach(track -> soloOnly.add(poolText(track)));
        pool.acts().stream().filter(act -> !soloOnly.contains(act)).forEach(draftActs::add);
        enterEditPage();
    }

    private void enterEditPage() {
        focus = 0;
        scroll = 0;
        status = LocalizedText.Message.empty();
        cues.accept(MenuCue.CONFIRM);
    }

    private String freshName() {
        for (int n = 1; ; n++) {
            String name = t("pools.default_name", Map.of("number", n), "POOL " + n);
            if (settings.votePool(gameId, name).isEmpty()) return name;
        }
    }

    // ── Edit page: NAME, one row per eligible act, SAVE, DELETE, CANCEL ──

    private List<String> editRows() {
        List<String> rows = new ArrayList<>();
        rows.add("NAME");
        if (!arenas.isEmpty()) rows.add("cap:" + TimeAttackMenuState.groupName(TimeAttackTrackCatalog.Group.ACTS, messages));
        eligible.forEach(track -> rows.add("act:" + poolText(track)));
        if (!arenas.isEmpty()) {
            rows.add("cap:" + TimeAttackMenuState.groupName(TimeAttackTrackCatalog.Group.ARENAS, messages));
            arenas.forEach(track -> rows.add("act:" + poolText(track)));
        }
        rows.add("SAVE");
        if (!editingNew) rows.add("DELETE");
        rows.add("CANCEL");
        return rows;
    }

    private void updateEdit(ViewInput input) {
        if (input.back()) {
            leaveEdit();
            cues.accept(MenuCue.CANCEL);
            return;
        }
        List<String> rows = editRows();
        moveFocus(input, rows.size());
        String row = rows.get(focus);
        if (row.startsWith("act:")) {
            if (input.accept() || input.left() || input.right()) toggle(row.substring("act:".length()));
            return;
        }
        if (!input.accept()) return;
        switch (row) {
            case "NAME" -> nameEditor = TextEntry.name(t("pools.editor.name.title", "POOL NAME"), draftName)
                    .withMessages(messages)
                    .withPrompt(t("pools.editor.name.prompt", "Shown when you choose a pool for a room"));
            case "SAVE" -> save();
            case "DELETE" -> {
                settings.removeVotePool(gameId, editing);
                changed.run();
                leaveEdit();
                status = LocalizedText.Message.of("pools.status.deleted", "Pool deleted");
                statusTone = MenuPage.Tone.GOOD;
                cues.accept(MenuCue.CONFIRM);
            }
            case "CANCEL" -> {
                leaveEdit();
                cues.accept(MenuCue.CANCEL);
            }
            default -> { }
        }
    }

    /** A track as a pool stores it: {@code zone:act}, or {@code arena:N} for an arena. */
    private static String poolText(TimeAttackTrackCatalog.Track track) {
        return track.group() == TimeAttackTrackCatalog.Group.ARENAS ? "arena:" + track.zone()
                : track.zone() + ":" + track.act();
    }

    /** The listed track a pool entry names, or null. */
    private TimeAttackTrackCatalog.Track track(String text) {
        for (TimeAttackTrackCatalog.Track track : eligible) if (poolText(track).equals(text)) return track;
        for (TimeAttackTrackCatalog.Track track : arenas) if (poolText(track).equals(text)) return track;
        return null;
    }

    /** What the page counts: acts, or tracks once arenas are listed beside them. */
    private String unit() {
        return arenas.isEmpty() ? "acts" : "tracks";
    }

    private void toggle(String act) {
        if (draftActs.remove(act)) {
            status = LocalizedText.Message.empty();
            cues.accept(MenuCue.NAVIGATE);
            return;
        }
        if (draftActs.size() >= VotePool.MAX_ACTS) {
            status = arenas.isEmpty()
                    ? LocalizedText.Message.of("pools.error.max_acts", Map.of("max", VotePool.MAX_ACTS),
                            "A pool holds at most " + VotePool.MAX_ACTS + " acts (the room limit)")
                    : LocalizedText.Message.of("pools.error.max_tracks", Map.of("max", VotePool.MAX_ACTS),
                            "A pool holds at most " + VotePool.MAX_ACTS + " tracks (the room limit)");
            statusTone = MenuPage.Tone.WARNING;
            cues.accept(MenuCue.ERROR);
            return;
        }
        draftActs.add(act);
        status = LocalizedText.Message.empty();
        cues.accept(MenuCue.NAVIGATE);
    }

    private void save() {
        List<String> acts = new ArrayList<>();
        List<TimeAttackTrackCatalog.Track> order = new ArrayList<>(TimeAttackTrackCatalog.eligibleFor(gameId));
        order.addAll(TimeAttackTrackCatalog.arenas().stream().filter(arena -> arena.gameId().equals(gameId)).toList());
        order.forEach(track -> {
            String act = poolText(track);
            if (draftActs.contains(act)) acts.add(act);
        });
        if (acts.size() < VoteTrackPools.MIN_KEYS) {
            status = arenas.isEmpty()
                    ? LocalizedText.Message.of("pools.error.min_acts", Map.of("min", VoteTrackPools.MIN_KEYS),
                            "Choose at least " + VoteTrackPools.MIN_KEYS + " acts so a vote has a choice")
                    : LocalizedText.Message.of("pools.error.min_tracks", Map.of("min", VoteTrackPools.MIN_KEYS),
                            "Choose at least " + VoteTrackPools.MIN_KEYS + " tracks so a vote has a choice");
            statusTone = MenuPage.Tone.WARNING;
            cues.accept(MenuCue.ERROR);
            return;
        }
        boolean duplicate = settings.votePool(gameId, draftName).isPresent()
                && (editingNew || !draftName.equals(editing));
        if (duplicate) {
            status = LocalizedText.Message.of("pools.error.duplicate", Map.of("name", draftName),
                    "A pool named " + draftName + " already exists");
            statusTone = MenuPage.Tone.WARNING;
            cues.accept(MenuCue.ERROR);
            return;
        }
        if (editingNew && settings.votePools(gameId).size() >= TimeAttackSettings.MAX_VOTE_POOLS_PER_GAME) {
            status = LocalizedText.Message.of("pools.error.limit", Map.of("max", TimeAttackSettings.MAX_VOTE_POOLS_PER_GAME),
                    "At most " + TimeAttackSettings.MAX_VOTE_POOLS_PER_GAME + " pools per game");
            statusTone = MenuPage.Tone.WARNING;
            cues.accept(MenuCue.ERROR);
            return;
        }
        try {
            settings.putVotePool(gameId, editingNew ? null : editing, new VotePool(draftName, acts));
        } catch (IllegalArgumentException | IllegalStateException refused) {
            status = LocalizedText.Message.literal(refused.getMessage());
            statusTone = MenuPage.Tone.WARNING;
            cues.accept(MenuCue.ERROR);
            return;
        }
        changed.run();
        String saved = draftName;
        leaveEdit();
        status = LocalizedText.Message.of("pools.status.saved", Map.of("name", saved), "Saved " + saved);
        statusTone = MenuPage.Tone.GOOD;
        cues.accept(MenuCue.CONFIRM);
    }

    private void leaveEdit() {
        editing = null;
        nameEditor = null;
        focus = 0;
        scroll = 0;
        status = LocalizedText.Message.empty();
    }

    private void moveFocus(ViewInput input, int count) {
        int before = focus;
        if (input.up()) focus = Math.floorMod(focus - 1, count);
        if (input.down()) focus = (focus + 1) % count;
        focus = Math.min(focus, count - 1);
        // Captions are not focusable: the arrows step over them in the direction pressed.
        List<String> rows = editing == null ? List.of() : editRows();
        while (focus < rows.size() && rows.get(focus).startsWith("cap:")) {
            focus = Math.floorMod(focus + (input.up() ? -1 : 1), count);
        }
        if (focus != before) {
            cues.accept(MenuCue.NAVIGATE);
            if (editing == null) status = LocalizedText.Message.empty();
        }
        // A group's first row brings its caption into view.
        int top = focus > 0 && focus - 1 < rows.size() && rows.get(focus - 1).startsWith("cap:") ? focus - 1 : focus;
        if (top < scroll) scroll = top;
        if (focus >= scroll + visibleRows) scroll = focus - visibleRows + 1;
    }

    /** True once after the player leaves the editor. */
    public boolean consumeCloseRequested() {
        boolean result = closeRequested;
        closeRequested = false;
        return result;
    }

    /** True while the pool name field takes keyboard text. */
    public boolean isEditingText() {
        return nameEditor != null;
    }

    boolean isEditingPool() {
        return editing != null;
    }

    String status() {
        return status.resolve(messages);
    }

    int focusIndex() {
        return focus;
    }

    // ── Drawing ──────────────────────────────────────────────────────────

    public void draw(SceneCanvas canvas, MenuPage.Keys sceneKeys) {
        keys = sceneKeys;
        draw(canvas);
    }

    public void draw(SceneCanvas canvas) {
        if (nameEditor != null) {
            nameEditor.draw(canvas, keys);
            return;
        }
        if (reader.draw(canvas, keys)) return;
        if (editing == null) {
            drawList(canvas);
        } else {
            drawEdit(canvas);
        }
    }

    private void drawList(SceneCanvas canvas) {
        int width = canvas.width();
        String subtitle = t("pools.subtitle", "Each vote offers 3 acts from the room's pool");
        MenuPage.page(canvas, t("pools.title", "VOTE POOLS"), MenuPage.gameName(gameId), subtitle);
        List<String> rows = listRows();
        String chosen = settings.votePoolChoice(gameId);
        String hostingTag = t("pools.tag.hosting", "Hosting");
        int rowH = MenuPage.rowHeight(t("pools.action.new", "New pool"), t("common.back", "Back"));
        int firstRowY = MenuPage.bodyTop(subtitle) - 2;
        int visible = Math.max(1, Math.min(VISIBLE_ROWS, (MenuPage.FOOTER_Y - 2 - firstRowY - rowH - 10) / rowH));
        visibleRows = visible;
        int listScroll = MenuPage.scrollFirst(scroll, focus, rows.size(), visible);
        int y = firstRowY;
        for (int i = listScroll; i < rows.size() && i < listScroll + visible; i++) {
            String row = rows.get(i);
            boolean focused = i == focus;
            switch (row) {
                case "NEW" -> MenuPage.action(canvas, y, rowH, t("pools.action.new", "New pool"), focused, true);
                case "BACK" -> MenuPage.action(canvas, y, rowH, t("common.back", "Back"), focused, true);
                default -> {
                    boolean standard = row.equals("DEFAULT");
                    String name = standard ? t("common.default", "Default") : row.substring("pool:".length());
                    int count = standard ? VoteTrackPools.forGame(gameId).size()
                            : settings.votePool(gameId, name).map(pool -> pool.acts().size()).orElse(0);
                    boolean hosting = standard ? chosen.isEmpty() : name.equals(chosen);
                    String acts = t("common.acts_count", Map.of("count", count), count + " acts");
                    int tagWidth = hosting ? MenuPage.tagWidth(canvas, hostingTag) + 6 : 0;
                    int right = width - MenuPage.MARGIN - 6;
                    MenuPage.action(canvas, y, rowH, "", focused, true);
                    int actsW = LocalizedText.bodyWidth(canvas, acts);
                    String shownName = LocalizedText.fitBody(canvas, name,
                            right - MenuPage.MARGIN - 20 - tagWidth - actsW - 8, lang());
                    LocalizedText.drawBodyInRow(canvas, shownName, MenuPage.MARGIN + 14, y, rowH,
                            focused ? MenuPage.TEXT : MenuPage.MUTED);
                    LocalizedText.drawBodyInRow(canvas, acts, right - tagWidth - actsW, y, rowH, MenuPage.DIM);
                    if (hosting) MenuPage.tagInRow(canvas, right - tagWidth + 6, y, rowH, hostingTag, MenuPage.GREEN);
                }
            }
            y += rowH;
        }
        MenuPage.scrollbar(canvas, width - MenuPage.MARGIN - 3, firstRowY,
                Math.min(rows.size(), visible) * rowH, listScroll, visible, rows.size());
        String statusText = status.resolve(messages);
        String note = !statusText.isEmpty() ? statusText : t("pools.list.note",
                "A new pool starts as a copy of the default pool. The menu's Vote pool row picks the one your rooms host.");
        MenuPage.notice(canvas, statusText.isEmpty() ? MenuPage.Tone.INFO : statusTone, note, MenuPage.MARGIN + 6, y + 4,
                width - 28, lang(), Math.max(2, (MenuPage.FOOTER_Y - 2 - y - 4) / LocalizedText.bodyHeight(note)));
        String open = rows.get(focus).equals("BACK") ? t("common.back", "Back")
                : rows.get(focus).equals("NEW") ? t("pools.hint.create", "Create")
                : t("common.edit", "Edit");
        MenuPage.footerWithDetails(canvas, keys, "", MenuPage.TEXT, List.of(
                MenuPage.hint(MenuPage.ARROWS_UD, t("common.choose", "Choose")),
                MenuPage.hint(keys.confirm(), open),
                MenuPage.hint(keys.back(), t("common.back", "Back"))), messages);
    }

    private void drawEdit(SceneCanvas canvas) {
        int width = canvas.width();
        boolean tooFew = draftActs.size() < VoteTrackPools.MIN_KEYS;
        MenuPage.page(canvas, editingNew ? t("pools.title_new", "NEW POOL") : t("pools.title_edit", "EDIT POOL"),
                MenuPage.gameName(gameId), null);
        String count = arenas.isEmpty()
                ? t("pools.count.acts", Map.of("count", draftActs.size(), "max", VotePool.MAX_ACTS),
                        draftActs.size() + " of " + VotePool.MAX_ACTS + " acts")
                : t("pools.count.tracks", Map.of("count", draftActs.size(), "max", VotePool.MAX_ACTS),
                        draftActs.size() + " of " + VotePool.MAX_ACTS + " tracks");
        int countY = MenuPage.HEADER_H + (LocalizedText.needsShaping(count) ? 1 : 3);
        LocalizedText.drawBody(canvas, count, MenuPage.MARGIN + 1, countY,
                tooFew ? MenuPage.AMBER : MenuPage.MUTED);
        String statusText = status.resolve(messages);
        String note = !statusText.isEmpty() ? statusText
                : tooFew ? t("pools.choose_min", Map.of("min", VoteTrackPools.MIN_KEYS),
                        "Choose at least " + VoteTrackPools.MIN_KEYS) : "";
        if (!note.isEmpty()) {
            int x = MenuPage.MARGIN + 13 + LocalizedText.bodyWidth(canvas, count);
            MenuPage.Tone tone = statusText.isEmpty() ? MenuPage.Tone.WARNING : statusTone;
            MenuPage.icon(canvas, tone, x, MenuPage.iconTop(count, countY));
            String fittedNote = LocalizedText.fitBody(canvas, note, width - MenuPage.MARGIN - x - 10, lang());
            LocalizedText.drawBody(canvas, fittedNote, x + 10, countY, MenuPage.colour(tone));
        }
        List<String> rows = editRows();
        String nameLabel = t("settings.row.name", "Name");
        String saveLabel = t("pools.action.save", "Save pool");
        String deleteLabel = t("pools.action.delete", "Delete pool");
        String cancelLabel = t("common.cancel", "Cancel");
        int nameCol = MenuPage.MARGIN + 6 + MenuPage.labelColumn(canvas, List.of(nameLabel));
        int rowH = MenuPage.rowHeight(nameLabel, saveLabel, deleteLabel, cancelLabel);
        int firstRowY = MenuPage.bodyTop(count) - 2;
        int visible = Math.max(1, Math.min(VISIBLE_ROWS, (MenuPage.FOOTER_Y - 2 - firstRowY) / rowH));
        visibleRows = visible;
        int editScroll = MenuPage.scrollFirst(scroll, focus, rows.size(), visible);
        // Rows from a row's top to where a row of NameFont's own height starts in its middle.
        int inset = LocalizedText.rowInset(rowH, MenuPage.ROW_H);
        int y = firstRowY;
        int right = width - MenuPage.MARGIN - 8;
        for (int i = editScroll; i < rows.size() && i < editScroll + visible; i++) {
            String row = rows.get(i);
            boolean focused = i == focus;
            if (row.equals("NAME")) {
                MenuPage.field(canvas, y, rowH, nameCol, nameLabel, "", MenuPage.TEXT, focused, false);
                LocalizedText.drawBodyInRow(canvas, LocalizedText.fitBody(canvas, draftName, Math.max(0, right - nameCol),
                        lang()), nameCol, y, rowH, MenuPage.TEXT);
            } else if (row.startsWith("cap:")) {
                MenuPage.section(canvas, row.substring("cap:".length()), MenuPage.MARGIN + 6, y + inset + 4,
                        width - 2 * MenuPage.MARGIN - 12);
            } else if (row.startsWith("act:")) {
                TimeAttackTrackCatalog.Track track = track(row.substring("act:".length()));
                boolean on = draftActs.contains(poolText(track));
                if (focused) MenuPage.focus(canvas, MenuPage.MARGIN, y, width - 2 * MenuPage.MARGIN, rowH);
                MenuPage.checkbox(canvas, MenuPage.MARGIN + 6, y + inset + 3, on, on ? MenuPage.CYAN : MenuPage.FAINT);
                String only = characterNote(track);
                List<String> tags = new ArrayList<>(focused ? TrackBadges.of(track, messages) : List.of());
                if (!only.isEmpty()) tags.add(only);
                int tagsWidth = 0;
                for (String tag : tags) tagsWidth += MenuPage.tagWidth(canvas, tag) + 3;
                String label = MenuPage.words(track.label());
                int labelRoom = right - MenuPage.MARGIN - 20 - tagsWidth - 3;
                if (NameFont.width(label) > labelRoom && focused) {
                    tags.removeIf(tag -> !tag.equals(only));
                    tagsWidth = only.isEmpty() ? 0 : MenuPage.tagWidth(canvas, only) + 3;
                    labelRoom = right - MenuPage.MARGIN - 20 - tagsWidth - 3;
                }
                NameFont.draw(canvas, NameFont.fit(label, labelRoom), MenuPage.MARGIN + 20, y + inset,
                        on ? MenuPage.TEXT : MenuPage.DIM);
                int tagX = right + 3 - tagsWidth;
                for (int tIdx = 0; tIdx < tags.size(); tIdx++) {
                    String tag = tags.get(tIdx);
                    tagX += MenuPage.tagInRow(canvas, tagX, y, rowH, tag, focused && tIdx == 0 && !tag.equals(only)
                            ? MenuPage.CYAN : MenuPage.DIM) + 3;
                }
            } else {
                String label = row.equals("SAVE") ? saveLabel : row.equals("DELETE") ? deleteLabel : cancelLabel;
                MenuPage.action(canvas, y, rowH, label, focused, true);
            }
            y += rowH;
        }
        MenuPage.scrollbar(canvas, width - MenuPage.MARGIN - 3, firstRowY, visible * rowH, editScroll, visible, rows.size());
        String row = rows.get(focus);
        String action = row.startsWith("act:") ? t("pools.hint.toggle", "Toggle")
                : row.equals("NAME") ? t("pools.hint.rename", "Rename")
                : row.equals("SAVE") ? t("common.save", "Save")
                : row.equals("DELETE") ? t("common.delete", "Delete")
                : t("common.cancel", "Cancel");
        MenuPage.footerWithDetails(canvas, keys, "", MenuPage.TEXT, List.of(
                MenuPage.hint(MenuPage.ARROWS_UD, t("common.choose", "Choose")),
                MenuPage.hint(keys.confirm(), action),
                MenuPage.hint(keys.back(), t("common.cancel", "Cancel"))), messages);
    }

    /** The racers' initials ("S+T") when not every character of the game races the act (S3K routes). */
    private String characterNote(TimeAttackTrackCatalog.Track track) {
        if (track.characters().containsAll(gameCharacters)) return "";
        StringBuilder out = new StringBuilder();
        for (String character : track.characters()) {
            if (!out.isEmpty()) out.append('+');
            out.append(character.substring(0, 1).toUpperCase());
        }
        return out.toString();
    }

    /** The page's complete text: every pool, or the draft's name and every act with its state. */
    private FullTextReader.Text detailsText() {
        String hosting = settings.votePoolChoice(gameId);
        if (editing == null) {
            int defCount = VoteTrackPools.forGame(gameId).size();
            FullTextReader.Text text = FullTextReader.Text.of(t("pools.title", "VOTE POOLS"), MenuPage.gameName(gameId))
                    .line(t("pools.details.intro", Map.of("max", VotePool.MAX_ACTS),
                            "Each vote offers 3 acts from the room's pool. A pool holds at most "
                                    + VotePool.MAX_ACTS + " acts."))
                    .field(t("common.status", "Status"), status.resolve(messages))
                    .section(t("pools.details.section_pools", "Pools"))
                    .field(t("common.default", "Default"), hosting.isEmpty()
                            ? t("pools.details.acts_hosting", Map.of("count", defCount), defCount + " acts, hosting")
                            : t("common.acts_count", Map.of("count", defCount), defCount + " acts"));
            for (VotePool pool : settings.votePools(gameId)) {
                int c = pool.acts().size();
                text.field(pool.name(), pool.name().equals(hosting)
                        ? t("pools.details.acts_hosting", Map.of("count", c), c + " acts, hosting")
                        : t("common.acts_count", Map.of("count", c), c + " acts"));
            }
            return text.line(t("pools.list.note",
                    "A new pool starts as a copy of the default pool. The menu's Vote pool row picks the one your rooms host."));
        }
        FullTextReader.Text text = FullTextReader.Text.of(
                        editingNew ? t("pools.title_new", "NEW POOL") : t("pools.title_edit", "EDIT POOL"),
                        MenuPage.gameName(gameId))
                .field(t("settings.row.name", "Name"), draftName)
                .field(arenas.isEmpty() ? t("common.acts", "Acts") : t("pools.details.field_tracks", "Tracks"),
                        t("pools.details.chosen_summary", Map.of("selected", draftActs.size(),
                                        "total", eligible.size() + arenas.size(),
                                        "min", VoteTrackPools.MIN_KEYS, "max", VotePool.MAX_ACTS),
                                draftActs.size() + " of " + (eligible.size() + arenas.size())
                                        + " chosen; a pool needs at least "
                                        + VoteTrackPools.MIN_KEYS + " and holds at most " + VotePool.MAX_ACTS))
                .field(t("common.status", "Status"), status.resolve(messages))
                .section(t("common.acts", "Acts"));
        for (TimeAttackTrackCatalog.Track track : eligible) detailsRow(text, track);
        if (!arenas.isEmpty()) {
            text.section(t("common.arenas", "Arenas"));
            text.line(t("pools.details.arenas_note", Map.of("defaultLaps", arenas.getFirst().lapCount()),
                    "In rooms, arenas race in Competition mode only, over the room's lap total (1 to 9, "
                            + arenas.getFirst().lapCount() + " unless the host changes it)."));
            for (TimeAttackTrackCatalog.Track track : arenas) detailsRow(text, track);
        }
        return text;
    }

    private void detailsRow(FullTextReader.Text text, TimeAttackTrackCatalog.Track track) {
        boolean in = draftActs.contains(poolText(track));
        String value;
        if (track.characters().containsAll(gameCharacters)) {
            value = in ? t("pools.details.in_pool", "In the pool") : t("pools.details.not_in_pool", "Not in the pool");
        } else {
            String chars = String.join(", ", track.characters().stream().map(MenuPage::sentence).toList());
            value = in ? t("pools.details.in_pool_only", Map.of("characters", chars),
                    "In the pool (" + chars + " only)")
                    : t("pools.details.not_in_pool_only", Map.of("characters", chars),
                            "Not in the pool (" + chars + " only)");
        }
        text.field(MenuPage.words(track.label()), value);
    }

    List<String> detailsVisibleLines() { return reader.visibleLines(); }

    int detailsFirstLine() { return reader.firstVisibleLine(); }

}
