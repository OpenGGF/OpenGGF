package com.openggf.game.coop;

import com.openggf.control.CoopDevices;
import com.openggf.control.InputHandler;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameId;
import com.openggf.game.internal.TeamPreview;
import java.util.concurrent.CompletableFuture;
import java.util.HashMap;
import java.util.Map;
import com.openggf.game.dataselect.NativeDataSelectLaunchFlow;
import com.openggf.graphics.PixelFont;
import com.openggf.i18n.UiMessages;

import java.util.ArrayList;
import java.util.List;

import static com.openggf.control.CoopDevices.*;
import static com.openggf.game.MenuChrome.*;

/** A place belongs to the device that joined it, independent of the platform's pad order. */
public final class CoopLobby {
    public record Choice(CharacterKey character, String label, String look, GameId donor) {
        public Choice(CharacterKey character, String label) { this(character, label, null, null); }

        CoopSession.Seat seat() { return new CoopSession.Seat(character.persisted(), look, donor); }
    }
    private final GameId game;
    private final Map<CharacterKey, CompletableFuture<CoopPortrait>> portraits = new HashMap<>();

    public void loadPortraits(TeamPreview.SpriteLoader loader,
                              com.openggf.configuration.SonicConfigurationService config,
                              com.openggf.data.RomImageCatalogue catalogue) {
        for (var choice : characters) {
            portraits.put(choice.character(), CompletableFuture.supplyAsync(() -> {
                try {
                    return loader.load(config, catalogue, choice.character().persisted());
                } catch (java.io.IOException e) {
                    throw new java.util.concurrent.CompletionException(e);
                }
            }).exceptionally(error -> {
                java.util.logging.Logger.getLogger(CoopLobby.class.getName()).warning("No lobby picture: " + error);
                return null;
            }));
        }
    }

    private static final float[][] COLOURS = {CYAN, AMBER, RED, GREEN};
    private final CoopDevices input = new CoopDevices();
    private final String title;
    private final List<Choice> characters;
    private final List<Integer> owners = new ArrayList<>();
    private final int[] selection = new int[4];
    private final boolean[] ready = new boolean[4];
    private boolean followFirst;
    private boolean closed;
    private CoopSession result;

    public CoopLobby(String game, String title) {
        this(GameId.fromCode(game), title, NativeDataSelectLaunchFlow.stockCharacters(game).stream()
                .map(id -> new Choice(CharacterKey.builtin(id), text(id))).toList());
    }

    /** The character library can supply its own admitted keys and display names here. */
    public CoopLobby(GameId game, String title, List<Choice> characters) {
        this.game = game;
        this.title = title;
        this.characters = List.copyOf(characters);
        if (characters.isEmpty()) throw new IllegalArgumentException("Empty co-op cast");
    }

    public boolean closed() { return closed; }
    public List<Integer> devices() { return List.copyOf(owners); }
    public CoopSession result() { return result; }
    private static String text(String key) { return UiMessages.text("coop." + key); }

    public void update(InputHandler handler) {
        if (closed) return;
        var buttons = input.sample(handler);
        for (int i = owners.size() - 1; i >= 0; i--) if (!buttons.containsKey(owners.get(i))) remove(i);
        boolean launchable = canStart();
        for (var entry : buttons.entrySet()) {
            int device = entry.getKey(), edge = entry.getValue();
            if (edge == 0) continue;
            int seat = owners.indexOf(device);
            if ((edge & BACK) != 0) {
                if (seat < 0) { if (owners.isEmpty()) closed = true; }
                else if (ready[seat]) ready[seat] = false;
                else remove(seat);
                return;
            }
            if (seat < 0) {
                if ((edge & (ACCEPT | START)) != 0 && owners.size() < 4) {
                    selection[owners.size()] = owners.size() % characters.size();
                    owners.add(device);
                }
                continue;
            }
            if (seat == 0 && (edge & (UP | DOWN)) != 0) followFirst = !followFirst;
            if ((edge & (LEFT | RIGHT)) != 0 && characters.size() > 1) {
                selection[seat] = Math.floorMod(selection[seat] + ((edge & LEFT) != 0 ? -1 : 1), characters.size());
                ready[seat] = false;
            } else if ((edge & (ACCEPT | START)) != 0) {
                if (launchable && canStart() && seat == 0 && (edge & START) != 0) {
                    var cast = new ArrayList<CoopSession.Seat>();
                    for (int i = 0; i < owners.size(); i++) cast.add(characters.get(selection[i]).seat());
                    result = CoopSession.campaign(game, cast,
                            followFirst ? CoopLaunch.CameraRule.P1 : CoopLaunch.CameraRule.PACE, false);
                    closed = true;
                    return;
                }
                ready[seat] = true;
            }
        }
    }

    private boolean canStart() {
        if (owners.size() < 2) return false;
        for (int i = 0; i < owners.size(); i++) if (!ready[i]) return false;
        return true;
    }

    private void remove(int slot) {
        owners.remove(slot);
        for (int i = slot; i < owners.size(); i++) {
            selection[i] = selection[i + 1];
            ready[i] = false;
        }
        ready[owners.size()] = false;
    }

    private static void centred(PixelFont font, String label, int mid, int y, int maxWidth, float[] colour) {
        String visible = fitCompact(label, maxWidth);
        compact(font, visible, mid - compactWidth(visible) / 2, y, colour);
    }

    public void draw(PixelFont font, int width, int frame) {
        background(font, width);
        header(font, width, text("title"), title);
        int w = Math.min(width - 16, 480), x = (width - w) / 2;
        int card = (w - 6) / 2;
        int waiting = 0;
        for (int i = 0; i < 4; i++) {
            int left = x + (i % 2) * (card + 6), y = 32 + (i / 2) * 55;
            panel(font, left, y, card, 51);
            boolean present = i < owners.size();
            var colour = present ? COLOURS[i] : DIM;
            outline(font, left, y, card, 51, colour, 1f, 1);
            tag(font, left + 4, y + 4, "P" + (i + 1), colour);
            if (!present) {
                compact(font, text("join"), left + 8, y + 19, MUTED);
                if (input.sampled()) compact(font, fitCompact(text("pad") + " / " + input.action(KEYS_ONE)
                        + " / " + input.action(KEYS_TWO), card - 14), left + 8, y + 33, TEXT);
                continue;
            }
            if (!ready[i]) waiting++;
            int owner = owners.get(i);
            var choice = characters.get(selection[i]);
            var future = portraits.get(choice.character());
            var picture = future == null ? null : future.getNow(null);
            if (picture != null) picture.draw(font, left + 40, y + 25, ready[i], frame);
            int mid = left + 61 + (card - 63) / 2;
            String name = fitCompact(choice.label(), card - 86);
            compact(font, name, mid - compactWidth(name) / 2, y + 6, WHITE);
            if (characters.size() > 1 && !ready[i]) {
                icon(font, Icon.LEFT, left + 61, y + 6, colour);
                icon(font, Icon.RIGHT, left + card - 11, y + 6, colour);
            }
            String status = text(ready[i] ? "ready" : "choose");
            if (ready[i]) {
                int size = labelWidth(status);
                fill(font, mid - size / 2 - 5, y + 16, size + 10, 13, GREEN);
                label(font, status, mid - size / 2, y + 18, INK);
            } else tag(font, mid - tagWidth(status) / 2, y + 18, status, colour);
            String device = owner >= 0 ? text("pad") + " " + (owner + 1) : input.action(owner);
            centred(font, device, mid, y + 31, card - 66, TEXT);
            if (owner < 0) centred(font, input.directions(owner), mid, y + 41, card - 66, MUTED);
        }
        String camera = text(followFirst ? "p1" : "pace");
        compact(font, "P1  " + text("camera"), x + 2, 143, TEXT);
        int cx = x + w - compactWidth(camera) - 16;
        icon(font, Icon.UP, cx - 14, 143, CYAN);
        compact(font, camera, cx, 143, CYAN);
        icon(font, Icon.DOWN, x + w - 10, 143, CYAN);
        compact(font, text(followFirst ? "stay" : "lead"), x + 2, 154, MUTED);
        String play = canStart() ? "P1   " + text("press") + " " + input.start(owners.getFirst()) + " " + text("play")
                : waiting > 0 ? waiting + " " + text("choosing") : text("wait");
        button(font, x, 167, w, 20, play, canStart(), canStart(), frame);
        String note = text("note");
        compact(font, note, (width - compactWidth(note)) / 2, 193, MUTED);
        var hints = new ArrayList<com.openggf.game.MenuChrome.Hint>();
        hints.add(leftRight(text("character")));
        if (width >= 390 || input.confirm().length() < 6) hints.add(hint(ARROWS_UD, "P1 " + text("camera")));
        hints.add(hint(input.confirm(), text("confirm")));
        hints.add(hint(input.back(), text("back")));
        footer(font, width, "", hints, input.style() != null);
    }
}
