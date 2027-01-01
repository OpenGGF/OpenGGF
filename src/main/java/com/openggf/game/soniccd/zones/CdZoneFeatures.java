package com.openggf.game.soniccd.zones;

import com.openggf.camera.Camera;
import com.openggf.data.Rom;
import com.openggf.game.ZoneFeatureProvider;
import com.openggf.game.render.AdvancedRenderFrameState;
import com.openggf.game.render.AdvancedRenderMode;
import com.openggf.game.render.AdvancedRenderModeContext;
import com.openggf.game.render.AdvancedRenderModeController;
import com.openggf.game.soniccd.CdZone;
import com.openggf.game.soniccd.player.CdPlayerStage;
import com.openggf.graphics.GraphicsManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;

/**
 * Game-wide presentation facts the shared renderer asks a zone-feature provider for. The Mega-CD
 * water split is a palette swap from the {@code water_y} scanline (r4/main.asm:1316-1358), so the
 * waterline sits at the water level with no offset. Water itself comes from the zone fragments; the
 * player's water-current and air-countdown passes run through {@link CdPlayerStage}.
 */
public final class CdZoneFeatures implements ZoneFeatureProvider, com.openggf.game.internal.PlayerWaterCurrent,
        com.openggf.game.internal.ForegroundDescriptorOverride {
    private static final AdvancedRenderMode CCZ_FOREGROUND_SCROLL = new AdvancedRenderMode() {
        @Override public String id() { return "scd-ccz-foreground-scroll"; }

        @Override
        public void contribute(AdvancedRenderModeContext context, AdvancedRenderFrameState.Builder builder) {
            builder.enablePerLineForegroundScroll();
        }
    };

    private final CdPlayerStage playerStage;

    public CdZoneFeatures(CdPlayerStage playerStage) {
        this.playerStage = playerStage;
    }

    @Override public void initZoneFeatures(Rom rom, int zoneIndex, int actIndex, int cameraX) { }

    @Override
    public void registerAdvancedRenderModes(AdvancedRenderModeController controller, int zoneIndex, int actIndex) {
        // Every Collision Chaos variant supplies one foreground scroll word per line.
        if (zoneIndex == CdZone.COLLISION_CHAOS.ordinal()) {
            controller.register(CCZ_FOREGROUND_SCROLL);
        }
    }

    /** The level loop after the scroll ({@code StageMainLoopDraw}, src/r4/main.asm:401-402): the water currents. */
    @Override public void update(AbstractPlayableSprite player, int cameraX, int zoneIndex) {
        playerStage.afterScroll(player);
    }

    /** The bubbles slot after the player's: the air countdown (src/objects/r4/player_bubbles.asm). */
    @Override
    public void updateAfterPlayablePhysics(AbstractPlayableSprite player, int cameraX, int zoneIndex) {
        playerStage.afterPlayerSlot(player);
    }

    /**
     * {@code water_current_flag}: the player's main routine puts {@code prev_anim} back over a
     * Walk byte before animating (src/objects/player.asm:320-324).
     */
    @Override public boolean holdsPose(AbstractPlayableSprite player) {
        return playerStage.water(player).currentActive();
    }

    @Override public boolean isWaterTunnelActive() {
        return playerStage.waterCurrentActive();
    }
    /**
     * Plane A blocks a zone object drew without touching the layout (the Metallic Madness boss door's
     * {@code PlaceBlock}, r8/stage_draw_3c.asm:398-428). The tile pass draws the stage's block 0 there and the
     * layout's own tiles everywhere else.
     */
    @Override public long foregroundDescriptorRevision() {
        return playerStage.currentProfile().planeRevision();
    }

    @Override public int foregroundDescriptorAt(int sourceX, int sourceY) {
        var levels = com.openggf.game.GameServices.levelOrNull();
        if (levels == null) return 0;
        if (!playerStage.currentProfile().planeBlockCleared(sourceX, sourceY)) {
            return levels.getForegroundTileDescriptorAtWorld(sourceX, sourceY);
        }
        var level = levels.getCurrentLevel();
        if (level == null || level.getChunkCount() == 0) return 0;
        return level.getChunk(0).getPatternDesc((sourceX >> 3) & 1, (sourceY >> 3) & 1).get();
    }

    @Override public void reset() { }
    @Override public boolean hasCollisionFeatures(int zoneIndex) { return false; }
    @Override public boolean hasWater(int zoneIndex) { return false; }
    @Override public int getWaterLevel(int zoneIndex, int actIndex) { return 0; }
    @Override public void render(Camera camera, int frameCounter) { }
    @Override public int ensurePatternsCached(GraphicsManager graphicsManager, int baseIndex) { return baseIndex; }
    @Override public float getWaterlineOffset(int zoneIndex, int actIndex) { return 0.0f; }
}
