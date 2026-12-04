package com.openggf.game.rewind.schema;

import java.util.Objects;

/**
 * Serializes a zone-event handler's mutable state via the rewind schema
 * system, replacing hand-counted byte layouts in
 * {@code Sonic3kLevelEventManager.captureExtra()}.
 *
 * <p>Handlers must annotate structural fields (services, managers, level
 * references, immutable tables) with {@code @RewindTransient}; every
 * remaining field must have a codec or the schema rejects the class at
 * first capture. Scalar-only by design: a handler whose schema produces
 * opaque values (e.g. String fields) needs explicit codec/policy work
 * before conversion.
 */
public final class ZoneEventSchemaSidecar {
    private static final Object[] EMPTY_OPAQUE = new Object[0];
    private static final ClassValue<Integer> FIXED_SCALAR_BYTES = new ClassValue<>() {
        @Override
        protected Integer computeValue(Class<?> type) {
            RewindClassSchema schema = RewindSchemaRegistry.schemaFor(type);
            if (!schema.unsupportedFields().isEmpty()) {
                return -1;
            }
            int total = 0;
            for (RewindFieldPlan plan : schema.capturedFields()) {
                Class<?> fieldType = plan.field().getType();
                if (fieldType.isPrimitive()) {
                    RewindScalarTag tag = RewindScalarTag.forType(fieldType);
                    if (tag == null) return -1;
                    total += scalarSizeBytes(tag);
                } else if (fieldType.isEnum()) {
                    total += Integer.BYTES;
                } else {
                    return -1;
                }
            }
            return total;
        }
    };

    private static int scalarSizeBytes(RewindScalarTag tag) {
        return switch (tag) {
            case BOOLEAN, BYTE -> 1;
            case CHAR, SHORT -> Short.BYTES;
            case INT, FLOAT -> Integer.BYTES;
            case LONG, DOUBLE -> Long.BYTES;
        };
    }

    private ZoneEventSchemaSidecar() {
    }

    public static byte[] capture(Object handler) {
        Objects.requireNonNull(handler, "handler");
        RewindObjectStateBlob blob = CompactFieldCapturer.capture(handler);
        if (blob.opaqueValuesShared().length != 0) {
            throw new IllegalStateException("Zone-event sidecar for "
                    + handler.getClass().getName()
                    + " produced opaque values; scalar-only fields required");
        }
        return blob.scalarDataShared();
    }

    public static void restore(Object handler, byte[] bytes) {
        Objects.requireNonNull(handler, "handler");
        Objects.requireNonNull(bytes, "bytes");
        int fixed = FIXED_SCALAR_BYTES.get(handler.getClass());
        int expectedLength = fixed >= 0 ? fixed : capture(handler).length;
        if (bytes.length != expectedLength) {
            throw new IllegalArgumentException("Zone-event sidecar for "
                    + handler.getClass().getName()
                    + " expected " + expectedLength + " scalar bytes but got " + bytes.length);
        }
        restoreWithoutLengthPrecheck(handler, bytes);
    }

    /**
     * Restores a sidecar whose scalar byte width can legitimately vary with
     * captured state, such as handlers with non-final arrays. Callers must
     * roll back the target on failure if partial restore side effects matter.
     */
    public static void restoreVariableLength(Object handler, byte[] bytes) {
        Objects.requireNonNull(handler, "handler");
        Objects.requireNonNull(bytes, "bytes");
        restoreWithoutLengthPrecheck(handler, bytes);
    }

    public static boolean hasValidVariableLengthPayload(Class<?> handlerType, byte[] bytes) {
        Objects.requireNonNull(handlerType, "handlerType");
        Objects.requireNonNull(bytes, "bytes");
        RewindClassSchema schema = RewindSchemaRegistry.schemaFor(handlerType);
        if (!schema.unsupportedFields().isEmpty()) {
            return false;
        }
        RewindStateBuffer.Reader reader = RewindStateBuffer.sharedReader(bytes);
        try {
            for (RewindFieldPlan plan : schema.capturedFields()) {
                skipScalarField(reader, plan.field());
            }
            return reader.remaining() == 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void restoreWithoutLengthPrecheck(Object handler, byte[] bytes) {
        RewindClassSchema schema = RewindSchemaRegistry.schemaFor(handler.getClass());
        CompactFieldCapturer.restore(handler,
                RewindObjectStateBlob.owned(schema.schemaId(), handler.getClass(), bytes, EMPTY_OPAQUE));
        validateNoNullEnumFields(handler, schema);
    }

    private static void skipScalarField(RewindStateBuffer.Reader reader, java.lang.reflect.Field field) {
        Class<?> type = field.getType();
        if (type.isPrimitive()) {
            skipScalar(reader, RewindScalarTag.forType(type));
            return;
        }
        if (type.isEnum()) {
            reader.readInt();
            return;
        }
        if (type.isArray()) {
            skipArray(reader, type.getComponentType());
            return;
        }
        RewindScalarTag scalarTag = RewindScalarTag.forType(type);
        if (scalarTag != null) {
            if (reader.readBoolean()) {
                skipScalar(reader, scalarTag);
            }
            return;
        }
        throw new IllegalArgumentException("Unsupported variable-length zone-event field type: " + field);
    }

    private static void skipArray(RewindStateBuffer.Reader reader, Class<?> componentType) {
        int length = reader.readInt();
        if (length < 0) {
            return;
        }
        for (int i = 0; i < length; i++) {
            if (!componentType.isPrimitive() && !reader.readBoolean()) {
                continue;
            }
            if (componentType.isEnum()) {
                reader.readInt();
            } else {
                skipScalar(reader, RewindScalarTag.forType(componentType));
            }
        }
    }

    private static void skipScalar(RewindStateBuffer.Reader reader, RewindScalarTag tag) {
        if (tag == null) {
            throw new IllegalArgumentException("Unsupported variable-length zone-event scalar type");
        }
        switch (tag) {
            case BOOLEAN, BYTE -> reader.readByte();
            case CHAR, SHORT -> reader.readShort();
            case INT, FLOAT -> reader.readInt();
            case LONG, DOUBLE -> reader.readLong();
        }
    }

    private static void validateNoNullEnumFields(Object handler, RewindClassSchema schema) {
        for (RewindFieldPlan plan : schema.capturedFields()) {
            if (!plan.field().getType().isEnum()) {
                continue;
            }
            try {
                if (plan.field().get(handler) == null) {
                    throw new IllegalArgumentException("Zone-event sidecar for "
                            + handler.getClass().getName()
                            + " restored null enum field " + plan.field().getName());
                }
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Cannot inspect rewind enum field " + plan.field(), e);
            }
        }
    }
}
