package com.openggf.tools.nativeimage;

import com.openggf.editor.persistence.EditorSaveEnvelope;
import com.openggf.editor.persistence.EditorSaveEnvelopeV3;
import com.openggf.editor.persistence.EditorSavePayloadV1;
import com.openggf.game.AnimationFamilies;
import com.openggf.game.DonorCapabilities;
import com.openggf.game.dataselect.PreviewCacheFiles;
import com.openggf.game.recording.DesyncLiteFrame;
import com.openggf.game.recording.HostedMediaIdentity;
import com.openggf.game.save.SaveEnvelope;
import com.openggf.game.sonic1.dataselect.S1DataSelectImageManifest;
import com.openggf.game.sonic2.dataselect.S2DataSelectImageManifest;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.RoomPassword;
import com.openggf.stageplay.StageplayDocument;
import com.openggf.stageplay.StageplayGround;
import com.openggf.stageplay.StageplayTimeline;
import com.openggf.stageplay.route.StageplayRouteProtocol;
import com.openggf.stageplay.runtime.StageplayObjectInspection;
import com.openggf.tools.modsdk.ArtConverter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Jackson binds these engine records through reflection, independently of the mod surface.
 * Follow their components on the build JVM, including elements inside lists and maps.
 * Map/tree-only stores (settings, mod preferences, slot payloads) need no bean registration.
 */
public final class NativeJsonMetadata {
    private NativeJsonMetadata() {}

    public static Set<Class<?>> types() throws ClassNotFoundException {
        Set<Class<?>> types = new LinkedHashSet<>();
        for (Class<?> root : List.of(
                SaveEnvelope.class, EditorSaveEnvelope.class, EditorSaveEnvelopeV3.class, EditorSavePayloadV1.class,
                PreviewCacheFiles.Manifest.class, S1DataSelectImageManifest.class, S2DataSelectImageManifest.class,
                DesyncLiteFrame.class, HostedMediaIdentity.class, AnimationFamilies.Binding.class,
                DonorCapabilities.NativeFramePose.class, ControlMessage.class,
                StageplayDocument.class, StageplayTimeline.Frame.class, StageplayObjectInspection.class,
                StageplayGround.Report.class, StageplayGround.Caveat.class, StageplayRouteProtocol.Envelope.class,
                ArtConverter.Manifest.class)) {
            include(root, types);
        }
        // Private file and wire formats stay private. Fail preparation if a root moves.
        for (String name : List.of(
                "editor.project.EditorProjectStore$Envelope",
                "editor.project.NativeEditorProjectPackage$Envelope",
                "editor.project.EditorProjectState",
                "editor.project.EditorProjectLevel$LayoutSize",
                "game.recording.UserRecordingJson$ManifestDto",
                "stageplay.route.StageplayRouteProtocol$Response")) {
            include(Class.forName("com.openggf." + name, false, NativeJsonMetadata.class.getClassLoader()), types);
        }
        return types;
    }

    private static void include(Type value, Set<Class<?>> types) {
        if (value instanceof ParameterizedType container) {
            for (Type argument : container.getActualTypeArguments()) include(argument, types);
            return;
        }
        if (!(value instanceof Class<?> type)) throw new IllegalStateException("Unresolved JSON type " + value);
        while (type.isArray()) type = type.getComponentType();
        // ControlJsonCodec provides a dedicated serializer and deserializer for room passwords.
        if (type == RoomPassword.class || !type.getName().startsWith("com.openggf.") || !types.add(type)) return;
        if (type.isRecord()) {
            for (var component : type.getRecordComponents()) include(component.getGenericType(), types);
        } else if (type.isSealed()) {
            for (var variant : type.getPermittedSubclasses()) include(variant, types);
        } else if (!type.isEnum()) {
            throw new IllegalStateException("Expected a JSON record, enum or sealed interface: " + type.getName());
        }
    }
}
