package com.openggf;

import com.openggf.game.GameMode;
import com.openggf.game.ZoneKey;
import com.openggf.game.ZoneRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSession;
import com.openggf.mods.code.ModZoneRegistry;
import com.openggf.mods.runtime.OwnerBoundGamePatch;

/** Resolves only foreground content. Installed characters, art and other tweaks have no claim. */
public final class ModPresence {
    private ModPresence() { }

    public static String name(GameLoop loop, GameMode mode, WorldSession world, ZoneRegistry zones) {
        var enabled = ModSubsystem.current().processCatalog().effective().orderedEnabled();
        if (enabled.isEmpty()) return null;
        String owner = owner(loop, mode, world, zones);
        if (owner == null) return null;
        for (var descriptor : enabled) {
            if (owner.equals(descriptor.manifest().id())) return descriptor.manifest().name();
        }
        return null;
    }

    private static String owner(GameLoop loop, GameMode mode, WorldSession world, ZoneRegistry zones) {
        if (mode == GameMode.MOD_SCENE || loop.hostedRuns.isActive() || loop.modSceneActBridge.ownsAct()) {
            String scene = loop.modSceneHost.ownerModId();
            if (scene != null) return scene;
        }
        if (world == null) return null;
        if (world.getDataSource() instanceof ModAssetDataSource source) return source.ownerModId();
        if (zones == null) return null;
        if (zones instanceof ModZoneRegistry registered
                && registered.zoneKey(world.getCurrentZone()) instanceof ZoneKey.Mod mod) {
            return mod.ownerModId();
        }
        String replacement = OwnerBoundGamePatch.levelOwner(world.getGameModule(), world.getCurrentLevel());
        if (replacement != null) return replacement;
        var gameplay = SessionManager.getCurrentGameplayMode();
        return gameplay != null && gameplay.getWorldSession() == world && gameplay.isGameplayRuntimeReady()
                ? gameplay.controllerOwner() : null;
    }
}
