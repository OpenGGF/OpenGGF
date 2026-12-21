package com.openggf.mods.code;

import com.openggf.configuration.WidescreenAspect;
import com.openggf.io.WorkerAssets;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;

import java.io.IOException;
import java.util.Map;

/** The original entrypoint is created and registered only after the service has verified isolation. */
public final class WorkerRegistration {
    private WorkerRegistration() { }

    public static OwnedSceneFactory register(String owner, String game, int width, GgfMod entrypoint)
            throws IOException {
        try (var assets = WorkerAssets.empty(owner)) {
            ModContext context = new ModContext(owner, game, assets);
            entrypoint.register(context);
            ModRegistrationPlan plan = context.freeze();
            int requestedWidth = plan.requiredDisplayAspect() == null ? 0
                    : WidescreenAspect.valueOf(plan.requiredDisplayAspect()).pixelWidth();
            if (requestedWidth != width || context.titleEntry() != null || !onlyStartupScene(plan)) {
                throw new IllegalStateException("Worker requires a pure startup scene");
            }
            // Host callbacks have their own authoritative fault boundary. This one scopes
            // callbacks inside the worker and aborts them before another tick can run.
            var fault = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                    disabled -> new ModStateSaveResult.Saved(), disabled -> {});
            return new OwnedSceneFactory(owner, plan.startupScene(), fault);
        }
    }

    private static boolean onlyStartupScene(ModRegistrationPlan plan) {
        return plan.startupScene() != null && plan.standaloneModule() == null
                && plan.objectFactories().isEmpty() && plan.objectArt().isEmpty()
                && plan.preparedObjectArt().isEmpty() && plan.objectPreviewArtKeys().isEmpty()
                && plan.explicitPatches().isEmpty() && plan.zones().isEmpty() && plan.preparedZones().isEmpty()
                && plan.characters().isEmpty() && plan.romObjectArt().isEmpty() && plan.launchTeams().isEmpty()
                && plan.inputFilters().isEmpty() && plan.hudProfiles().isEmpty() && plan.serviceBundles().isEmpty()
                && plan.decodedLevelPatches().isEmpty() && plan.mutators().isEmpty() && plan.levelPlacements().isEmpty();
    }
}
