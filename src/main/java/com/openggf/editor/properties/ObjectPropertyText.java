package com.openggf.editor.properties;

import com.openggf.i18n.UiMessages;
import com.openggf.level.metadata.ObjectPropertySchema;
import com.openggf.level.metadata.ObjectPropertySchema.Field;

import java.util.Locale;
import java.util.Map;

/**
 * Catalog text for the native subtype property panel. Messages are keyed by identity, never by the
 * English label: {@code editor.object_property.<schema key>.<field id>} names a field and
 * {@code ...<field id>.v<value>} one of its choices. Every schema field and choice has a message
 * ({@code TestUiCatalogUsageGuard} checks the stock schemas); values outside the named choices stay
 * exact numbers.
 */
public final class ObjectPropertyText {
    private static final String PREFIX = "editor.object_property.";

    private ObjectPropertyText() { }

    /** The field's label in the UI language. */
    public static String label(ObjectPropertySchema schema, Field field) {
        if (field == ObjectPropertySchema.RAW) return UiMessages.text("editor.object_property.raw");
        return UiMessages.text(labelId(schema, field));
    }

    /** The field's current value from {@code subtype}, in the UI language. */
    public static String display(ObjectPropertySchema schema, Field field, int subtype) {
        int value = field.decode(subtype);
        if (field.kind() == ObjectPropertySchema.Kind.BOOLEAN)
            return UiMessages.text(value == 0 ? "editor.object_property.off" : "editor.object_property.on");
        if (field.choices().containsKey(value)) return UiMessages.text(choiceId(schema, field, value));
        if (field.kind() == ObjectPropertySchema.Kind.ENUM)
            return UiMessages.text("editor.object_property.unknown", Map.of("value", "$%02X".formatted(value)));
        return Integer.toString(value);
    }

    /** The message ID of a schema field's label. */
    public static String labelId(ObjectPropertySchema schema, Field field) {
        return PREFIX + schema.key() + "." + snake(field.id());
    }

    /** The message ID of one named choice of a schema field. */
    public static String choiceId(ObjectPropertySchema schema, Field field, int value) {
        return labelId(schema, field) + ".v" + value;
    }

    private static String snake(String id) {
        return id.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }
}
