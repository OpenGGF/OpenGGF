package com.openggf.game.sonic3k.objects;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.SpawnCoordinateRewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.io.IOException;
import java.util.List;

/**
 * S3K boss explosion child (ROM: Obj_BossExplosion1/2).
 * Established callers retain their existing audio choice. Big Arm uses the
 * native-init factory because Obj_BossExplosion1 owns sfx_Explode (0xB4) on
 * the child's first own entry.
 *
 * ROM animation format: Animate_RawNoSSTMultiDelay — (delay, frame) pairs.
 * AniRaw_BossExplosion (sonic3k.asm:176967):
 *   dc.b 0,0, 0,1, 1,1, 2,2, 3,3, 4,4, 5,4, $F4
 * $F4 = end (calls Go_Delete_Sprite via $34 callback).
 */
public class S3kBossExplosionChild extends AbstractObjectInstance
        implements SpawnCoordinateRewindRecreatable, RomWorldPositionedObject,
        com.openggf.game.internal.HostedEncounterEntry.Burst {
    private int rawCursor;
    private int mappingFrame;
    private int rawTimer;
    private boolean nativeInitSfx;
    private boolean nativeInitSfxPlayed;
    private boolean pendingDelete;
    private boolean nativeLevelRepeatOffset;
    private transient Rom rawRom;
    private transient RomByteReader rawReader;

    S3kBossExplosionChild() {
        this(0, 0);
    }

    public S3kBossExplosionChild(int x, int y) {
        super(new ObjectSpawn(x, y, 0, 0, 0, false, 0), "S3kBossExplosion");
    }

    public static S3kBossExplosionChild createWithNativeInitSfx(int x, int y) {
        S3kBossExplosionChild child = new S3kBossExplosionChild(x, y);
        child.nativeInitSfx = true;
        return child;
    }

    /** Obj_BossExplosionOffset participates in native world rebasing; Explosion1 does not. */
    public void setNativeLevelRepeatOffset(boolean enabled) { nativeLevelRepeatOffset = enabled; }

    /** Native word-position writes performed after CreateChild6_Simple succeeds. */
    public void writeNativePositionWords(int x, int y) {
        updateDynamicSpawn(x & 0xFFFF, y & 0xFFFF);
    }

    /** ROM sub_83E90 positions an already allocated explosion before its first dispatch. */
    public void setSpawnPosition(int x, int y) {
        updateDynamicSpawn(x & 0xFFFF, y & 0xFFFF);
    }

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        // Obj_BossExplosion1 (sonic3k.asm:176920-176929) sets render_flags bit 2
        // via SetUp_ObjAttributes (sonic3k.asm:176992-177005).
        writeNativePositionWords(getX() + offsetX, getY() + offsetY);
    }

    @Override public boolean burning() { return !nativeInitSfx || nativeInitSfxPlayed; }
    @Override public void rebaseWorldX(int delta) { writeNativePositionWords(getX() + delta, getY()); }

    @Override
    public boolean isPersistent() {
        // Obj_BossExplosionAnim (sonic3k.asm:176930-176933) and
        // Obj_BossExplosionOffsetAnim (sonic3k.asm:176950-176955) both draw
        // without a range check. The raw callback owns the slot even after
        // a ship or a level repeat takes the explosion offscreen.
        return true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (pendingDelete) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (nativeLevelRepeatOffset) {
            var runtime = services().zoneRuntimeState();
            if (runtime != null) writeNativePositionWords(getX() - runtime.levelRepeatOffset(), getY());
        }
        if (nativeInitSfx && !nativeInitSfxPlayed) {
            nativeInitSfxPlayed = true;
            services().playSfx(Sonic3kSfx.EXPLODE.id);
        }
        rawTimer = (rawTimer - 1) & 0xFF;
        if ((byte) rawTimer >= 0) {
            return;
        }
        rawCursor = (rawCursor + 2) & 0xFF;
        int value = rawByte(rawCursor);
        if ((byte) value < 0) {
            // $F4 selects Go_Delete_Sprite through the native raw callback.
            rawCursor = 0;
            rawTimer = 0;
            pendingDelete = true;
            return;
        }
        mappingFrame = value;
        rawTimer = rawByte(rawCursor + 1);
    }

    private int rawByte(int offset) {
        if (rawRom == null) {
            try {
                rawRom = services().rom();
            } catch (IOException ignored) {
                // Unit harnesses may expose only the immutable ROM reader.
            }
        }
        if (rawRom != null) {
            try {
                return Byte.toUnsignedInt(rawRom.readByte(
                        Sonic3kConstants.ANI_RAW_BOSS_EXPLOSION_ADDR + offset));
            } catch (IOException ex) {
                throw new IllegalStateException("Boss explosion requires the verified S3K ROM", ex);
            }
        }
        if (rawReader == null) {
            try {
                rawReader = services().romReader();
            } catch (IOException ex) {
                throw new IllegalStateException("Boss explosion requires the verified S3K ROM", ex);
            }
            if (rawReader == null) {
                throw new IllegalStateException("Boss explosion requires the verified S3K ROM");
            }
        }
        return rawReader.readU8(Sonic3kConstants.ANI_RAW_BOSS_EXPLOSION_ADDR + offset);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) return;
        ObjectRenderManager rm = services().renderManager();
        if (rm == null) return;
        // ROM: Obj_BossExplosion1/2 share Map_BossExplosion and AniRaw_BossExplosion.
        PatternSpriteRenderer renderer = rm.getBossExplosionRenderer();
        if (renderer == null || !renderer.isReady()) return;
        renderer.drawFrameIndex(mappingFrame, getX(), getY(), false, false);
    }

    @Override
    public boolean isHighPriority() {
        // ROM: Obj_BossExplosion uses make_art_tile(ArtTile_BossExplosion2,0,1) for AIZ
        // (and make_art_tile(ArtTile_BossExplosion,0,1) for other zones) — priority bit = 1.
        return true;
    }

    @Override
    public int getPriorityBucket() {
        // ROM: ObjDat_BossExplosion dc.w 0 → sprite_priority $0000 → bucket 0
        return 0;
    }

    public int rawCursorForTest() { return rawCursor; }
    public int mappingFrameForTest() { return mappingFrame; }
    public int rawTimerForTest() { return rawTimer; }
    public boolean pendingDeleteForTest() { return pendingDelete; }
}
