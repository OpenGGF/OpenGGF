package com.openggf.game.workshop;

import com.openggf.game.CharacterKey;
import com.openggf.game.ModKeySyntax;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** A frozen choice of an existing playable and a local look. It carries no ROM data or executable behaviour. */
public record CharacterRecipe(String name, Moves moves, List<Pack> packs, Map<Slot, Part> parts,
                              List<Integer> colors, List<Ink> inks) {
    public static final int BASE = -1;
    public static final int NAME_LIMIT = 24;
    static final String RIG = "s2.duo.v1";
    static final String FIT = "classic";
    private static final String SHEET = "s2.rev01";
    private static final String BUILTIN = "builtin";
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9.-]{0,31}");
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");

    public enum Moves {
        SONIC(CharacterKey.SONIC), TAILS(CharacterKey.TAILS), KNUCKLES(CharacterKey.KNUCKLES);
        private final CharacterKey character;
        Moves(CharacterKey character) { this.character = character; }
        public CharacterKey character() { return character; }
        String id() { return character.persisted() + ".v1"; }
        static Moves from(String id) {
            for (var move : values()) if (move.id().equals(id)) return move;
            throw new IllegalArgumentException("Unknown move set");
        }
    }

    public enum Slot {
        HEAD("head"), BODY("body"), SHOES("shoes"), NECK("neck");
        final String id;
        Slot(String id) { this.id = id; }
        static Slot from(String id) {
            for (var slot : values()) if (slot.id.equals(id)) return slot;
            throw new IllegalArgumentException("Unknown attachment");
        }
    }

    // Character files pin a canonical three-part version with 16-bit components.
    private static final Pattern VERSION = Pattern.compile("(0|[1-9][0-9]{0,4})[.](0|[1-9][0-9]{0,4})[.](0|[1-9][0-9]{0,4})");

    public record Pack(String id, String version, String sha256) {
        public Pack {
            ModKeySyntax.requireManifestId(id);
            require(!id.equals(BUILTIN) && !id.equals("openggf"));
            var parts = VERSION.matcher(version);
            require(parts.matches());
            for (int i = 1; i <= parts.groupCount(); i++) require(Integer.parseInt(parts.group(i)) <= 65535);
            require(HASH.matcher(sha256).matches());
        }
    }

    public record Part(String source, String id) {
        public Part {
            Objects.requireNonNull(source);
            require(ID.matcher(id).matches());
        }
    }

    public record Ink(Slot slot, int source, int swatch) {
        public Ink {
            Objects.requireNonNull(slot);
            require(source >= 1 && source <= 15 && swatch >= 1 && swatch <= 15);
        }
    }

    public CharacterRecipe {
        require(!name.isBlank() && name.codePointCount(0, name.length()) <= NAME_LIMIT
                && name.getBytes(StandardCharsets.UTF_8).length <= 72
                && Normalizer.isNormalized(name, Normalizer.Form.NFC)
                && name.codePoints().noneMatch(CharacterRecipe::unsafe));
        Objects.requireNonNull(moves);
        require(colors.size() == 15 && parts.size() == Slot.values().length && packs.size() <= 2 && inks.size() <= 60);
        colors = List.copyOf(colors);
        for (int color : colors) require(color >= BASE && color <= 511);
        parts = Map.copyOf(parts);
        packs = packs.stream().sorted(Comparator.comparing(Pack::id)).toList();
        Set<String> pins = new HashSet<>();
        for (Pack pack : packs) require(pins.add(pack.id()));
        Set<String> used = new HashSet<>();
        for (Slot slot : Slot.values()) {
            Part part = parts.get(slot);
            require(part != null);
            if (pins.contains(part.source())) {
                used.add(part.source());
            } else if (part.source().equals(BUILTIN)) {
                require(switch (slot) {
                    case SHOES -> part.id().equals("comet");
                    case HEAD -> part.id().equals("lynx") || part.id().equals("rook");
                    case NECK -> part.id().equals("none") || part.id().equals("scarf");
                    case BODY -> part.id().equals("jacket");
                });
            } else {
                require(slot != Slot.NECK && java.util.Arrays.stream(Moves.values())
                        .anyMatch(move -> part.equals(baseBody(move))));
            }
        }
        require(used.equals(pins));
        inks = inks.stream().sorted(Comparator.comparing(Ink::slot).thenComparingInt(Ink::source)).toList();
        Ink previous = null;
        for (Ink ink : inks) {
            require(previous == null || previous.slot() != ink.slot() || previous.source() != ink.source());
            previous = ink;
        }
    }

    private static boolean unsafe(int codepoint) {
        return switch (Character.getType(codepoint)) {
            case Character.CONTROL, Character.FORMAT, Character.SURROGATE,
                    Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> true;
            default -> false;
        };
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid character recipe");
    }

    // The v1 sheet identifies the default part in a saved file, independent of the host.
    private static Part baseBody(Moves moves) {
        return new Part(moves == Moves.KNUCKLES ? "s3k" : SHEET, moves.character().persisted());
    }

    private static Map<Slot, Part> baseParts(Moves moves) {
        Part body = baseBody(moves);
        return Map.of(Slot.HEAD, body, Slot.BODY, body, Slot.SHOES, body, Slot.NECK, new Part(BUILTIN, "none"));
    }

    public static CharacterRecipe create(String name, Moves moves) {
        return new CharacterRecipe(name, moves, List.of(), baseParts(moves), Collections.nCopies(15, BASE), List.of());
    }

    /** The first editor preserves unsupported details on save. It never pretends to draw them. */
    public boolean hasUnavailableParts() {
        if (!packs.isEmpty() || !inks.isEmpty()) return true;
        for (Slot slot : Slot.values()) {
            if (!parts.get(slot).equals(baseParts(moves).get(slot)) && equipped(slot) == null) return true;
        }
        return false;
    }

    public String equipped(Slot slot) {
        Part part = parts.get(slot);
        if (!part.source().equals(BUILTIN) || part.id().equals("none")) return null;
        return part.id();
    }

    public CharacterRecipe wearing(Slot slot, String id) {
        var changed = new java.util.EnumMap<>(parts);
        changed.put(slot, id == null ? baseParts(moves).get(slot) : new Part(BUILTIN, id));
        var used = packs.stream().filter(pin -> changed.values().stream()
                .anyMatch(part -> part.source().equals(pin.id()))).toList();
        return new CharacterRecipe(name, moves, used, changed, colors,
                inks.stream().filter(ink -> ink.slot() != slot).toList());
    }

    public CharacterRecipe renamed(String name) {
        return new CharacterRecipe(name, moves, packs, parts, colors, inks);
    }

    public CharacterRecipe movingLike(Moves choice) {
        var changed = new java.util.EnumMap<>(parts);
        // An imported outfit can mix source sheets. Preserve those references verbatim.
        if (hasUnavailableParts()) return new CharacterRecipe(name, choice, packs, parts, colors, inks);
        var previous = baseParts(moves);
        baseParts(choice).forEach((slot, part) -> changed.replace(slot, previous.get(slot), part));
        return new CharacterRecipe(name, choice, packs, changed, colors, inks);
    }

    /** A palette has fifteen editable slots. Zero is always transparent. */
    public CharacterRecipe painted(int index, int color) {
        if (index < 1 || index > 15) throw new IllegalArgumentException("Invalid swatch");
        var edited = new ArrayList<>(colors);
        edited.set(index - 1, color);
        return new CharacterRecipe(name, moves, packs, parts, edited, inks);
    }
}
