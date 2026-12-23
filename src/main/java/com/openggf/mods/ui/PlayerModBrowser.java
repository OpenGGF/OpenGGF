package com.openggf.mods.ui;

import com.openggf.game.preview.TitlePreviewProvider.Image;
import com.openggf.mods.catalogue.CatalogueClient;
import com.openggf.mods.ui.ModManagerScreen.Feedback;
import com.openggf.mods.ui.ModManagerScreen.MenuInput;
import com.openggf.mods.ui.ModManagerScreen.TextSink;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Discover for the isolated player. Selections stay within the source that supplied the cards. */
public final class PlayerModBrowser implements AutoCloseable {
    public enum Result { NONE, CLOSE, OPTIONS, LOCATE, MANAGE, RELOAD }

    /** Only signed display fields or the build's bundled index enter the browser. */
    public record Card(String id, String name, String version, String authors, String description,
                       String baseGame, Offer offer) { }
    public record Offer(long bytes, boolean includesCode, boolean installed, boolean update) { }

    private final ModDiscoverScreen shelf;
    private final ModCatalogueScreen webZone;
    private MenuInput previous = MenuInput.NEUTRAL;

    public PlayerModBrowser(List<Card> cards, String selected) {
        if (cards.isEmpty()) throw new IllegalArgumentException("Empty shelf");
        shelf = new ModDiscoverScreen(cards.stream()
                .map(card -> new ModDiscoverScreen.Listing(-1, card, null)).toList(), selected);
        webZone = null;
    }

    public PlayerModBrowser(CatalogueClient client, Map<String, Boolean> games, Set<String> installed,
                            boolean workerAvailable) {
        if (!client.usesWorker()) throw new IllegalArgumentException("Expected an isolated catalogue");
        shelf = null;
        webZone = new ModCatalogueScreen(client, false, games, installed, workerAvailable);
    }

    public String selectedId() { return shelf == null ? webZone.selectedId() : shelf.selected().card().id(); }
    public boolean marketplace() { return shelf != null && shelf.selected().card().offer() != null; }
    public void resetInput() { previous = MenuInput.NEUTRAL; }
    public String selectedGame() { return shelf.selected().card().baseGame(); }
    public Image screenshot() { return webZone == null ? null : webZone.screenshot(); }
    @Override public void close() { if (webZone != null) webZone.close(); }

    private Object state() { return shelf == null ? webZone.feedbackState() : shelf.feedbackState(); }

    public Result update(MenuInput input, Map<String, Boolean> games, Consumer<Feedback> feedback) {
        var before = state();
        int dx = input.menuRight() && !previous.menuRight() ? 1 : input.menuLeft() && !previous.menuLeft() ? -1 : 0;
        int dy = input.menuDown() && !previous.menuDown() ? 1 : input.menuUp() && !previous.menuUp() ? -1 : 0;
        boolean accept = input.menuAccept() && !previous.menuAccept();
        boolean details = input.menuDetails() && !previous.menuDetails();
        boolean back = input.pointerBack() || input.escape() && !previous.escape() || input.menuBack() && !previous.menuBack();
        previous = input;
        Result result;
        if (shelf != null) {
            result = switch (shelf.update(input, dx, dy, accept, details, back, games)) {
                case MANAGE -> Result.OPTIONS;
                case CLOSE -> Result.CLOSE;
                case LOCATE -> Result.LOCATE;
                case NONE -> Result.NONE;
            };
        } else {
            var change = webZone.update(input, dx, dy, accept, details, back);
            if (change == ModCatalogueScreen.Result.ERROR) {
                feedback.accept(Feedback.ERROR);
                return Result.NONE;
            }
            result = switch (change) {
                case CLOSE -> Result.CLOSE;
                case MANAGE -> Result.MANAGE;
                case RELOAD -> Result.RELOAD;
                case BUNDLED -> throw new IllegalStateException("Separate bundled shelf");
                case NONE, ERROR -> Result.NONE;
            };
        }
        if (result != Result.LOCATE && (result != Result.NONE || !before.equals(state()))) {
            feedback.accept(back ? Feedback.CANCEL : accept || input.pointerClick() ? Feedback.CONFIRM : Feedback.NAVIGATE);
        }
        return result;
    }

    public void render(TextSink text, Map<String, Boolean> games, int ticks) {
        text.begin();
        try {
            if (shelf != null) shelf.render(text, games, previous, ticks);
            else webZone.render(text, previous, ticks);
        } finally {
            text.end();
        }
    }
}
