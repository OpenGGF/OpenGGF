package com.openggf.game;

import com.openggf.configuration.ConfigurationPersistence;
import com.openggf.configuration.HubPreference;
import com.openggf.configuration.SonicConfigurationService;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

final class TitleGameLibrary {
    enum Filter { ALL, SONIC, MODS }
    static final int COLUMNS = 4;
    static final int VISIBLE_ROWS = 3;
    private static final int RECENT_SLOTS = 3;

    private final SonicConfigurationService config;
    private final LinkedHashSet<String> kept;
    private final LinkedHashSet<String> recent;
    private final LinkedHashSet<String> installed;
    private List<MasterTitleEntry> catalog = List.of();
    private List<MasterTitleEntry> allGames = List.of();
    private List<MasterTitleEntry> orderedMods = List.of();
    private Filter filter = Filter.ALL;
    private boolean keepFocused;
    private int selected;
    private boolean tabs;

    TitleGameLibrary(SonicConfigurationService config) {
        this.config = config;
        kept = read(HubPreference.KEPT_MOD_GAMES);
        recent = read(HubPreference.RECENT_MOD_GAMES);
        installed = read(HubPreference.MOD_CARD_INSTALL_ORDER);
    }

    private LinkedHashSet<String> read(HubPreference key) {
        var ids = new LinkedHashSet<>(List.of(key.read(config).split(",")));
        ids.remove("");
        return ids;
    }

    void catalog(List<MasterTitleEntry> all) {
        catalog = all.stream().filter(card -> !(card instanceof MasterTitleEntry.Suspended)).toList();
        rememberInstallOrder();
        orderCards();
        selected = Math.clamp(selected, 0, Math.max(0, filtered().size() - 1));
    }

    static boolean isMod(MasterTitleEntry entry) {
        return entry instanceof MasterTitleEntry.ModCard;
    }

    private void rememberInstallOrder() {
        var next = new LinkedHashSet<>(installed);
        catalog.stream().filter(TitleGameLibrary::isMod).map(MasterTitleEntry::gameId).forEach(next::add);
        if (next.equals(installed)) return;
        installed.addAll(next);
        try {
            ConfigurationPersistence.apply(config, Map.of(),
                    Map.of(HubPreference.MOD_CARD_INSTALL_ORDER, String.join(",", installed)));
        } catch (IOException error) {
            java.util.logging.Logger.getLogger(TitleGameLibrary.class.getName())
                    .warning("Could not save mod card installation order: " + error.getMessage());
        }
    }

    private void orderCards() {
        var byId = new java.util.HashMap<String, MasterTitleEntry>();
        catalog.stream().filter(TitleGameLibrary::isMod).forEach(card -> byId.put(card.gameId(), card));
        var ids = new LinkedHashSet<>(recent);
        ids.addAll(installed);
        orderedMods = ids.stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
        var ordered = new ArrayList<>(stock());
        ordered.addAll(orderedMods);
        allGames = List.copyOf(ordered);
    }

    private List<MasterTitleEntry> stock() {
        return catalog.stream().filter(card -> !isMod(card)).toList();
    }

    List<MasterTitleEntry> shelf() {
        var stock = stock();
        var shelf = new ArrayList<>(stock);
        orderedMods.stream().filter(this::kept).forEach(shelf::add);
        int slots = Math.max(0, RECENT_SLOTS - (shelf.size() - stock.size()));
        orderedMods.stream().filter(card -> recent.contains(card.gameId()) && !kept(card))
                .limit(slots).forEach(shelf::add);
        if (shelf.size() < catalog.size()) shelf.add(new MasterTitleEntry.Library(catalog.size()));
        return List.copyOf(shelf);
    }

    List<MasterTitleEntry> filtered() {
        return switch (filter) {
            case ALL -> allGames;
            case SONIC -> stock();
            case MODS -> orderedMods;
        };
    }

    void open(String preferred) {
        keepFocused = false;
        filter = Filter.ALL;
        tabs = false;
        List<MasterTitleEntry> cards = filtered();
        selected = Math.clamp(cards.size() > 20 ? 5 : 1, 0, Math.max(0, cards.size() - 1));
        for (int i = 0; i < cards.size(); i++) {
            if (cards.get(i).gameId().equals(preferred)) { selected = i; break; }
        }
    }

    Filter filter() { return filter; }
    boolean tabs() { return tabs; }
    boolean keepFocused() { return keepFocused; }

    void focusKeepAction() {
        if (!isMod(selected())) return;
        tabs = false;
        keepFocused = !keepFocused;
    }

    int index() { return selected; }
    int firstRow() { return Math.max(0, selected / COLUMNS - VISIBLE_ROWS + 1); }
    MasterTitleEntry find(String id) {
        return catalog.stream().filter(card -> card.gameId().equals(id)).findFirst().orElse(null);
    }

    MasterTitleEntry.ModGame firstGameForOwner(String owner) {
        return catalog.stream().filter(MasterTitleEntry.ModGame.class::isInstance)
                .map(MasterTitleEntry.ModGame.class::cast).filter(card -> card.owner().equals(owner))
                .findFirst().orElse(null);
    }

    boolean hasMods() { return catalog.stream().anyMatch(TitleGameLibrary::isMod); }
    MasterTitleEntry selected() { return filtered().isEmpty() ? null : filtered().get(selected); }

    void filter(Filter value) {
        keepFocused = false;
        filter = value;
        selected = 0;
        tabs = true;
    }

    void select(int index) {
        keepFocused = false;
        selected = Math.clamp(index, 0, Math.max(0, filtered().size() - 1));
        tabs = false;
    }

    void page(int direction) {
        select(selected + direction * VISIBLE_ROWS * COLUMNS);
    }

    void horizontal(int direction) {
        if (keepFocused) return;
        if (tabs) {
            filter(Filter.values()[Math.clamp(filter.ordinal() + direction, 0, Filter.values().length - 1)]);
        } else if (selected / COLUMNS == (selected + direction) / COLUMNS) {
            select(selected + direction);
        }
    }

    void vertical(int direction) {
        if (keepFocused) {
            if (direction < 0) keepFocused = false;
            return;
        }
        if (direction < 0 && selected < COLUMNS) tabs = true;
        else if (tabs) {
            if (direction > 0) tabs = false;
        } else if (selected / COLUMNS + direction <= (filtered().size() - 1) / COLUMNS) {
            select(selected + direction * COLUMNS);
        } else if (direction > 0 && isMod(selected())) {
            keepFocused = true;
        }
    }

    boolean kept(MasterTitleEntry card) { return kept.contains(card.gameId()); }

    void toggleKept(MasterTitleEntry card) throws IOException {
        var next = new LinkedHashSet<>(kept);
        if (!next.remove(card.gameId())) next.add(card.gameId());
        ConfigurationPersistence.apply(config, Map.of(), Map.of(HubPreference.KEPT_MOD_GAMES, String.join(",", next)));
        kept.clear();
        kept.addAll(next);
    }

    void rememberPlayed(MasterTitleEntry card) throws IOException {
        if (!isMod(card)) return;
        var next = new LinkedHashSet<String>();
        next.add(card.gameId());
        recent.stream().filter(id -> find(id) != null).forEach(next::add);
        ConfigurationPersistence.apply(config, Map.of(), Map.of(HubPreference.RECENT_MOD_GAMES, String.join(",", next)));
        recent.clear();
        recent.addAll(next);
        orderCards();
    }
}
