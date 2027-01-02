package com.openggf.game.coop;

import com.openggf.control.CoopDevices;
import com.openggf.control.InputHandler;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameId;
import com.openggf.game.MenuStyle;
import com.openggf.game.workshop.WorkshopLaunch;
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
    private final Map<Choice, CoopPortrait> designs = new HashMap<>();

    public void loadPortraits(TeamPreview.SpriteLoader loader,
                              com.openggf.configuration.SonicConfigurationService config,
                              com.openggf.data.RomImageCatalogue catalogue) {
        for (var choice : characters) {
            if (portraits.containsKey(choice.character())) continue;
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
    private final List<CoopStartChoice> starts;
    private int startIndex;
    private String refusal;

    public void addStarts(List<CoopStartChoice> choices) {
        if (choices.stream().anyMatch(choice -> choice.game() != game || choice.contentDigest() == null))
            throw new IllegalArgumentException("Expected player-made levels for the selected game");
        starts.addAll(choices);
    }

    public void refuseStart(String reason) {
        result = null;
        closed = false;
        refusal = java.util.Objects.requireNonNull(reason);
    }

    private CoopStartPicker picker;
    private CoopStartPicker.Memory memory = new CoopStartPicker.Memory();

    public void rememberStarts(CoopStartPicker.Memory choices) {
        memory = choices;
        startIndex = memory.index(game, starts);
    }

    void changeStart(int direction) {
        int next = Math.floorMod(startIndex + direction, starts.size());
        if (next != startIndex) refusal = null;
        startIndex = next;
    }

    public CoopLobby(String game, String title) {
        this(GameId.fromCode(game), title, stockChoices(game));
    }

    public static List<Choice> stockChoices(String game) {
        return NativeDataSelectLaunchFlow.stockCharacters(game).stream()
                .map(id -> new Choice(CharacterKey.builtin(id), switch (id) {
                    case "sonic" -> UiMessages.text("coop.sonic");
                    case "tails" -> UiMessages.text("coop.tails");
                    case "knuckles" -> UiMessages.text("coop.knuckles");
                    default -> id;
                })).toList();
    }

    /** The character library can supply its own admitted keys and display names here. */
    public CoopLobby(GameId game, String title, List<Choice> characters) {
        this.game = game;
        starts = new ArrayList<>(CoopStartChoice.stock(game));
        this.title = title;
        this.characters = List.copyOf(characters);
        if (characters.isEmpty()) throw new IllegalArgumentException("Empty co-op cast");
    }

    /** Pictures are optional. Joining and readying never wait for a disc check. */
    public boolean portraitsReady() {
        return !portraits.isEmpty() && portraits.values().stream().allMatch(p -> p.getNow(null) != null);
    }

    public boolean closed() { return closed; }
    public List<Integer> devices() { return List.copyOf(owners); }
    /** Local HUD labels in the same order as the device assignments. */
    public List<String> names() {
        var names = new ArrayList<String>();
        for (int i = 0; i < owners.size(); i++) {
            var choice = characters.get(selection[i]);
            names.add(choice.look() == null ? "" : choice.label());
        }
        return List.copyOf(names);
    }

    public CoopSession result() { return result; }

    public void update(InputHandler handler) {
        if (closed) return;
        var buttons = input.sample(handler);
        for (int i = owners.size() - 1; i >= 0; i--) if (!buttons.containsKey(owners.get(i))) remove(i);
        if (picker != null) {
            int edge = buttons.get(owners.getFirst());
            if ((edge & BACK) != 0) picker = null;
            else if ((edge & (ACCEPT | START)) != 0) {
                changeStart(starts.indexOf(picker.current()) - startIndex);
                memory.remember(picker.current());
                picker = null;
            } else picker.move(edge);
            return;
        }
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
            if (seat == 0 && ready[0] && (edge & (LEFT | RIGHT)) != 0) {
                picker = new CoopStartPicker(starts, starts.get(startIndex));
                return;
            }
            if ((edge & (LEFT | RIGHT)) != 0 && characters.size() > 1) {
                selection[seat] = Math.floorMod(selection[seat] + ((edge & LEFT) != 0 ? -1 : 1), characters.size());
                ready[seat] = false;
            } else if ((edge & (ACCEPT | START)) != 0) {
                if (launchable && canStart() && seat == 0 && (edge & START) != 0) {
                    var cast = new ArrayList<CoopSession.Seat>();
                    for (int i = 0; i < owners.size(); i++) cast.add(characters.get(selection[i]).seat());
                    result = CoopSession.campaign(game, starts.get(startIndex).start(), cast,
                            followFirst ? CoopSession.CameraRule.P1 : CoopSession.CameraRule.PACE);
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
        if (slot == 0) picker = null;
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
        if (picker != null) {
            picker.draw(font, width, frame, title, input);
            return;
        }
        background(font, width);
        header(font, width, UiMessages.text("coop.title"), title);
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
                compact(font, MenuStyle.marquee(UiMessages.text("coop.join"),
                        card - 16, MenuStyle.COMPACT, frame / 6), left + 8, y + 22, MUTED);
                if (input.sampled()) {
                    String keys = String.join(" / ", UiMessages.text("coop.pad"), input.action(KEYS_ONE), input.action(KEYS_TWO));
                    // Keep both keyboard choices legible, even with a long name for the pad.
                    if (compactWidth(keys) > card - 16) keys = keys.replace(" / ", "/");
                    compact(font, MenuStyle.marquee(keys, card - 16, MenuStyle.COMPACT, frame / 6),
                            left + 8, y + 36, TEXT);
                }
                continue;
            }
            if (!ready[i]) waiting++;
            int owner = owners.get(i);
            var choice = characters.get(selection[i]);
            var future = portraits.get(choice.character());
            var stock = future == null ? null : future.getNow(null);
            var picture = stock == null || choice.look() == null ? stock
                    : designs.computeIfAbsent(choice, c -> WorkshopLaunch.read(c.seat())
                    .map(recipe -> stock.dressed(game, recipe)).orElse(stock));
            if (picture != null) picture.draw(font, left + 40, y + 25, ready[i], frame);
            else if (future != null && !future.isDone()) {
                for (int dot = 0; dot < 3; dot++)
                    fill(font, left + 32 + dot * 6, y + 24, 3, 3, frame / 12 % 3 == dot ? colour : DIM);
            }
            int mid = left + 61 + (card - 63) / 2;
            String name = fitCompact(choice.label(), card - 86);
            compact(font, name, mid - compactWidth(name) / 2, y + 6, WHITE);
            if (characters.size() > 1 && !ready[i]) {
                icon(font, Icon.LEFT, left + 61, y + 6, colour);
                icon(font, Icon.RIGHT, left + card - 11, y + 6, colour);
            }
            String status = ready[i] ? UiMessages.text("coop.ready") : UiMessages.text("coop.choose");
            if (ready[i]) {
                int size = labelWidth(status);
                fill(font, mid - size / 2 - 5, y + 16, size + 10, 13, GREEN);
                label(font, status, mid - size / 2, y + 18, INK);
            } else tag(font, mid - tagWidth(status) / 2, y + 18, status, colour);
            String device = owner >= 0 ? UiMessages.text("coop.pad") + " " + (owner + 1) : input.action(owner);
            centred(font, device, mid, y + 31, card - 66, TEXT);
            if (owner < 0) centred(font, input.directions(owner, UiMessages.text("coop.arrows")), mid, y + 41, card - 66, MUTED);
        }
        String camera = followFirst ? UiMessages.text("coop.p1") : UiMessages.text("coop.pace");
        compact(font, "P1  " + UiMessages.text("coop.camera"), x + 2, 143, TEXT);
        int cx = x + w - compactWidth(camera) - 16;
        icon(font, Icon.UP, cx - 14, 143, CYAN);
        compact(font, camera, cx, 143, CYAN);
        icon(font, Icon.DOWN, x + w - 10, 143, CYAN);
        if (ready[0] || startIndex != 0) {
            String prompt = "P1  " + UiMessages.text("coop.pick.level");
            compact(font, prompt, x + 2, 155, TEXT);
            var choice = starts.get(startIndex);
            int space = w - compactWidth(prompt) - 40;
            String value = MenuStyle.marquee(choice.label(), space,
                    MenuStyle.COMPACT, frame / 6);
            int begin = x + w - compactWidth(value) - 16;
            if (ready[0]) {
                icon(font, Icon.LEFT, begin - 14, 155, GOLD);
                icon(font, Icon.RIGHT, x + w - 10, 155, GOLD);
            }
            compact(font, value, begin, 155, choice.contentDigest() == null ? GOLD : GREEN);
        } else compact(font, (followFirst ? UiMessages.text("coop.stay") : UiMessages.text("coop.lead")), x + 2, 154, MUTED);
        String play = canStart() ? "P1   " + UiMessages.text("coop.press") + " " + input.start(owners.getFirst()) + " " + UiMessages.text("coop.play")
                : waiting > 0 ? waiting + " " + UiMessages.text("coop.choosing") : UiMessages.text("coop.wait");
        button(font, x, 167, w, 20, play, canStart(), canStart(), frame);
        String note = refusal == null ? UiMessages.text("coop.note") : refusal;
        centred(font, MenuStyle.marquee(note, w, MenuStyle.COMPACT, frame / 6), width / 2, 193, w, refusal == null ? MUTED : AMBER);
        var hints = new ArrayList<com.openggf.game.MenuChrome.Hint>();
        hints.add(leftRight(ready[0] ? "P1 " + UiMessages.text("coop.pick.level") : UiMessages.text("coop.character")));
        if (width >= 390 || input.confirm().length() < 6) hints.add(hint(ARROWS_UD, "P1 " + UiMessages.text("coop.camera")));
        hints.add(hint(input.confirm(), UiMessages.text("coop.confirm")));
        hints.add(hint(input.back(), UiMessages.text("coop.back")));
        footer(font, width, "", hints, input.style() != null);
    }
}
