package slaytherobotnik.core;

import com.openggf.mods.ModMessages;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A translatable message reference (catalog ID plus named arguments), resolved against
 * {@link ModMessages} at draw time so language changes take effect on the next frame.
 * Nested {@code Msg} values inside {@code args} are resolved first.
 */
public record Msg(String id, Map<String, Object> args) {
    /** An empty message (draws nothing). */
    public static Msg empty() {
        return new Msg("", Map.of());
    }

    /** A catalog message with no arguments. */
    public static Msg of(String id) {
        return new Msg(id, Map.of());
    }

    /** A catalog message with one named argument. */
    public static Msg of(String id, String key, Object value) {
        return new Msg(id, Map.of(key, value));
    }

    /** A catalog message with two named arguments. */
    public static Msg of(String id, String k1, Object v1, String k2, Object v2) {
        return new Msg(id, Map.of(k1, v1, k2, v2));
    }

    /** A catalog message with three named arguments. */
    public static Msg of(String id, String k1, Object v1, String k2, Object v2, String k3, Object v3) {
        return new Msg(id, Map.of(k1, v1, k2, v2, k3, v3));
    }

    /** A catalog message with named arguments. */
    public static Msg of(String id, Map<String, ?> args) {
        Map<String, Object> copy = new LinkedHashMap<>();
        args.forEach(copy::put);
        return new Msg(id, Map.copyOf(copy));
    }

    /**
     * A language-neutral literal string (such as a bare damage number {@code "12"} or
     * {@code "+5"}). Never use this for player-facing words.
     */
    public static Msg literal(String text) {
        return new Msg(null, Map.of("text", text == null ? "" : text));
    }

    /** True when this is the empty message. */
    public boolean isEmpty() {
        return id != null && id.isEmpty();
    }

    /** Resolves this message in the active language. */
    public String resolve(ModMessages messages) {
        if (id == null) {
            Object raw = args.get("text");
            return raw == null ? "" : raw.toString();
        }
        if (id.isEmpty()) {
            return "";
        }
        if (messages == null) {
            return id;
        }
        if (args.isEmpty()) {
            return messages.text(id);
        }
        Map<String, Object> resolved = new LinkedHashMap<>(args.size());
        for (Map.Entry<String, Object> entry : args.entrySet()) {
            Object val = entry.getValue();
            resolved.put(entry.getKey(), val instanceof Msg nested ? nested.resolve(messages) : val);
        }
        return messages.text(id, resolved);
    }
}
