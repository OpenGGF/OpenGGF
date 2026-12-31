package com.openggf.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.game.rewind.RewindStateful;
import com.openggf.game.rewind.schema.RewindCodecs;
import com.openggf.game.sonic3k.events.Sonic3kZoneEvents;
import com.openggf.game.zone.ZoneRuntimeState;
import com.openggf.level.animation.AnimatedPaletteManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectAnimationState;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.util.AnimationTimer;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.JarFile;

/**
 * Prepare reflection metadata for the engine's rewind schemas, including the
 * checkpoints taken by Stageplay even with player rewind turned off. Inspect
 * the compiled engine only, before Native Image can strip unreferenced members.
 */
public final class NativeRewindMetadata {
    private static final Set<String> DISPATCH = Set.of(
            "captureRewindState", "restoreRewindState", "recreateForRewind");
    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, ObjectNode> entries = new TreeMap<>();
    private final Set<Class<?>> values = new HashSet<>();

    public static void main(String[] args) throws Exception {
        var metadata = new NativeRewindMetadata();
        try (var engine = new JarFile(args[0])) {
            for (var entry : engine.stream().toList()) {
                String path = entry.getName();
                if (path.startsWith("com/openggf/") && path.endsWith(".class")) {
                    var name = path.substring(0, path.length() - 6).replace('/', '.');
                    metadata.inspect(Class.forName(name, false, NativeRewindMetadata.class.getClassLoader()));
                }
            }
        }
        metadata.json.writeValue(Path.of(args[1]).toFile(), metadata.entries.values());
    }

    private ObjectNode entry(Class<?> type) {
        return entries.computeIfAbsent(type.getName(), name -> json.createObjectNode().put("name", name));
    }

    private void inspect(Class<?> type) throws NoSuchMethodException {
        boolean object = AbstractObjectInstance.class.isAssignableFrom(type);
        boolean recipe = RewindRecreatable.class.isAssignableFrom(type);
        if (object || recipe) {
            // Dispatch checks the declaring class, including inherited interface recipes.
            Arrays.stream(type.getDeclaredMethods()).map(m -> m.getName()).filter(DISPATCH::contains)
                    .distinct().sorted().forEach(name ->
                            entry(type).withArray("queriedMethods").addObject().put("name", name));
        }
        if (recipe && !Modifier.isAbstract(type.getModifiers())) {
            entry(type).put("allDeclaredConstructors", true);
        }
        if (object || Sonic3kZoneEvents.class.isAssignableFrom(type)
                || ZoneRuntimeState.class.isAssignableFrom(type)
                || type == ObjectAnimationState.class || type == AnimationTimer.class) {
            fields(type);
        }
        if (RewindStateful.class.isAssignableFrom(type)) {
            // GenericFieldCapturer clones the snapshot returned by the helper.
            value(type.getMethod("captureRewindStateValue").getReturnType());
            // Stateful collection values are reconstructed by their no-argument constructor.
            noArgConstructor(type);
        }
        // PaletteCycleStateCodec reads mutable primitive fields on individual cycles.
        // Stripping them yields an apparently valid empty snapshot and shifts colors on seek.
        Class<?> enclosing = type.getEnclosingClass();
        if (enclosing != null && AnimatedPaletteManager.class.isAssignableFrom(enclosing)) {
            for (var field : type.getDeclaredFields()) {
                int flags = field.getModifiers();
                if (field.getType().isPrimitive() && !Modifier.isStatic(flags) && !Modifier.isFinal(flags)) {
                    entry(type).withArray("fields").addObject().put("name", field.getName());
                }
            }
        }
    }

    private void fields(Class<?> type) {
        for (var field : type.getDeclaredFields()) {
            // The schema checks codec support before applying the transient/static policy.
            // An API-retained owner can already expose those fields to getDeclaredFields().
            value(field.getType());
            int flags = field.getModifiers();
            if (Modifier.isStatic(flags) || Modifier.isTransient(flags) || field.isSynthetic()) continue;
            // A tube or launcher keeps a separate state object for each rider. The erased
            // Map class says nothing about the fields and constructor needed to restore it.
            if ((Collection.class.isAssignableFrom(field.getType()) || Map.class.isAssignableFrom(field.getType()))
                    && field.getGenericType() instanceof ParameterizedType container
                    && RewindCodecs.codecFor(field).isPresent()) {
                for (var argument : container.getActualTypeArguments()) {
                    if (argument instanceof Class<?> typeArgument) value(typeArgument);
                }
            }
            entry(type).withArray("fields").addObject().put("name", field.getName());
        }
    }

    private void value(Class<?> type) {
        while (type.isArray()) type = type.getComponentType();
        if (!type.getName().startsWith("com.openggf.") || !values.add(type)) return;
        if (type.isRecord()) {
            var methods = entry(type).put("allDeclaredConstructors", true).withArray("methods");
            for (var component : type.getRecordComponents()) {
                methods.addObject().put("name", component.getName()).putArray("parameterTypes");
                value(component.getType());
            }
        } else if (type.isEnum()) {
            entry(type).withArray("methods").addObject().put("name", "values").putArray("parameterTypes");
        } else if (RewindCodecs.supportsInPlaceStateHolder(type)) {
            // A RewindStateful helper supplies its own snapshot as a field or collection value,
            // but the array codec reads its fields one by one, so those must be retained too.
            noArgConstructor(type);
            fields(type);
        }
    }

    private void noArgConstructor(Class<?> type) {
        for (var constructor : type.getDeclaredConstructors()) {
            if (constructor.getParameterCount() == 0) {
                entry(type).withArray("methods").addObject().put("name", "<init>").putArray("parameterTypes");
            }
        }
    }
}
