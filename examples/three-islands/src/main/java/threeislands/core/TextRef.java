package threeislands.core;

import com.openggf.mods.ModMessages;
import java.util.Map;

/**
 * A deferred translatable message: a catalog ID, optional named ICU arguments, and an English
 * fallback used only by pure-core unit tests that run without a {@link ModMessages} host.
 */
public record TextRef(String id, Map<String, ?> args, String fallback) {
    public TextRef {
        args = args == null || args.isEmpty() ? Map.of() : Map.copyOf(args);
    }

    public static TextRef of(String id, String fallback) {
        return new TextRef(id, Map.of(), fallback);
    }

    public static TextRef of(String id, Map<String, ?> args, String fallback) {
        return new TextRef(id, args, fallback);
    }

    public String format(ModMessages messages) {
        if (messages == null) return fallback;
        return args.isEmpty() ? messages.text(id) : messages.text(id, args);
    }
}
