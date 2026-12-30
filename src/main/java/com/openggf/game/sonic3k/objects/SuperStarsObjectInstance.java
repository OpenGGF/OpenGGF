package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.internal.HostedEncounterEntry;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableMutatorPresentation;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.playable.SuperState;

import java.util.List;

/** The fixed Super_stars slot, with the separate Doomsday flight routine. */
public sealed class SuperStarsObjectInstance extends AbstractObjectInstance
        implements SpawnRewindRecreatable, HostedEncounterEntry.CarriedEffect permits DdzSuperStarsObjectInstance {
    private static final int FRAME_COUNT = 6;

    private boolean initialized;
    private boolean drawing;
    private boolean burstActive;
    private boolean holdPosition;
    private boolean highPriority;
    private int x;
    private int y;
    private int frame;
    private int timer;

    public SuperStarsObjectInstance(ObjectSpawn spawn) {
        this(spawn, "SuperStars");
    }

    SuperStarsObjectInstance(ObjectSpawn spawn, String name) {
        super(spawn, name);
        frame = isDoomsday() ? FRAME_COUNT : 0;
    }

    private boolean isDoomsday() {
        // Spawn-based rewind restores the exact concrete class for each routine.
        return this instanceof DdzSuperStarsObjectInstance;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity entity) {
        drawing = false;
        if (isDoomsday() && !initialized) {
            // loc_8242A (sonic3k.asm:174601-174609) starts at frame 6 and returns after the art upload.
            initialized = true;
            return;
        }
        if (!(entity instanceof AbstractPlayableSprite player)) return;
        if (isDoomsday()) {
            updateDoomsday(player);
        } else {
            updateBurst(player);
        }
    }

    private void updateBurst(AbstractPlayableSprite player) {
        if (!initialized) {
            // Obj_SuperSonicKnux_Stars (sonic3k.asm:34353-34371) latches the art-word priority bit.
            highPriority = player.isHighPriority();
            initialized = true;
        }

        var form = player.getSuperStateController();
        // Kill_Character (sonic3k.asm:21172-21190) clears ground_vel and leaves the native
        // Super flag alone. The engine clears the form on death, so retain an existing
        // burst through the death fall. loc_60DE (sonic3k.asm:7649-7652) clears the slot on reload.
        if ((!player.getDead() && !player.isSuperSonic()) || form.isHyperFormActive()) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (!burstActive) {
            // loc_19200 (sonic3k.asm:34405-34423) checks control and signed ground velocity
            // only when starting a burst. TRANSFORMING covers the initial $81 control write.
            if (player.getDead() || form.getState() == SuperState.TRANSFORMING
                    || hasNativeObjectControl(player)
                    || Math.abs(player.getGSpeed()) < 0x800) {
                holdPosition = false;
                return;
            }
            frame = 0;
            burstActive = true;
            anchorTo(player);
        } else {
            // loc_191B6 (sonic3k.asm:34378-34402) leaves a blank pass at the end of each
            // burst. Repeated bursts at speed hold their new origin until an idle pass.
            if (advanceAnimation()) {
                frame = 0;
                burstActive = false;
                holdPosition = true;
                return;
            }
            if (!holdPosition) anchorTo(player);
        }
        drawing = true;
    }

    /** The native object_control byte tested by loc_19200 (sonic3k.asm:34405-34407). */
    private static boolean hasNativeObjectControl(AbstractPlayableSprite player) {
        return player.isObjectControlled()
                || PlayableSpriteInternalAccess.objectOwnsMappingFrame(player)
                || player.isObjectControlSuppressesMovement();
    }

    private void updateDoomsday(AbstractPlayableSprite player) {
        // loc_82452 (sonic3k.asm:174612-174634) leaves the slot and timer intact when the flag is zero.
        if (!player.isSuperSonic()) return;
        x = (x - DdzObjectSupport.wrapOffset(services()) - 8) & 0xFFFF;
        if (advanceAnimation()) {
            frame = 0;
            anchorTo(player);
        }
        drawing = true;
    }

    private boolean advanceAnimation() {
        timer = (byte) (timer - 1);
        if (timer >= 0) return false;
        timer = 1;
        return ++frame >= FRAME_COUNT;
    }

    private void anchorTo(AbstractPlayableSprite player) {
        x = player.getCentreX() & 0xFFFF;
        y = player.getCentreY() & 0xFFFF;
    }

    @Override public int getX() { return x; }
    @Override public int getY() { return y; }
    @Override public boolean isHighPriority() { return isDoomsday() || highPriority; } // ObjDat3_8321A: DDZ sets art bit 15.
    @Override public int getPriorityBucket() { return RenderPriority.fromS3kWord(0x80); }
    @Override public boolean isPersistent() { return true; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        PlayableMutatorPresentation.drawCommands(services().playerQuery().mainPlayerOrNull(),
                SpritePresentation.Part.ATTACHED_EFFECT, commands, this::appendNative);
    }

    private void appendNative(List<GLCommand> commands) {
        if (!drawing || isDestroyed()) return;
        var renderManager = getRenderManager();
        if (!isDoomsday() && renderManager != null
                && Sonic3kObjectArtProvider.of(renderManager.getArtProvider()) instanceof Sonic3kObjectArtProvider provider) {
            // The port uses a ROM-backed sheet for the raw shield-tile DMA, shared with DDZ.
            provider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.DDZ_SUPER_STARS);
        }
        var renderer = getRenderer(Sonic3kObjectArtKeys.DDZ_SUPER_STARS);
        if (renderer != null) renderer.drawFrameIndex(frame, x, y, false, false);
    }

    @Override public void rebaseWorldX(int delta) { x += delta; }

    int mappingFrame() { return frame; }
    boolean isDrawing() { return drawing; }
}
