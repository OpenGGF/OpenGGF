package com.openggf.game.sonic3k.debug;

import com.openggf.camera.Camera;
import com.openggf.control.PlayerInputState;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameServices;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.internal.LevelDebugPlacementProvider;
import com.openggf.game.sonic3k.Sonic3kCheatFlags;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.control.InputActionMasks.*;

public final class Sonic3kLevelDebugPlacement implements LevelDebugPlacementProvider {
    // DebugOffs and Sprite_Listing3/K (sonic3k.asm:200402-200436), locked-on image.
    private static final int DEBUG_LISTS = 0x92CAA;
    private static final int S3KL_OBJECTS = 0x94EA2;
    private static final int SKL_OBJECTS = 0x952A2;
    private static final int LIST_ZONES = 24;
    // loc_92AA0 (sonic3k.asm:200194-200197), sub_92AD4 (sonic3k.asm:200214-200244).
    private static final CursorMotion MOTION = new CursorMotion(12, 1, 15, 1, 255, 4);
    private final Sonic3kCheatFlags cheats;
    private Rom cachedRom;
    private int cachedList = -1;
    private List<Entry> cached = List.of();

    public Sonic3kLevelDebugPlacement(Sonic3kCheatFlags cheats) {
        this.cheats = cheats;
    }

    @Override public CursorMotion cursorMotion() { return MOTION; }
    @Override public int cursorTop(Camera camera) { return camera.getMinY(); }
    @Override public int cursorBottom(Camera camera) { return (short) (camera.getMaxYTarget() + 223); }
    @Override public boolean restoresVerticalBounds() { return false; }

    @Override
    public boolean canArmWithA(LevelDebugPlacement placement) {
        return cheats.isDebugCheatEntered();
    }

    @Override
    public void onLevelLoad(LevelDebugPlacement placement, PlayerInputState input) {
        // LoadLevel (sonic3k.asm:7667-7671).
        if (canArmWithA(placement) && (input.actionHeldMask() & ACTION_A) != 0) {
            placement.enableCheat();
        }
    }

    @Override
    public boolean canEnter(LevelManager level, AbstractPlayableSprite player,
                            PlayerInputState input, boolean cheatEnabled) {
        // Sonic_Control (sonic3k.asm:21983-21997). C+B selects the animation debugger.
        // loc_122BE (sonic3k.asm:24479-24486) and loc_12390 (sonic3k.asm:24558-24565) use B alone.
        return cheatEnabled && (input.actionPressedMask() & ACTION_B) != 0
                && (player.isHurt() || player.getDead() || (input.actionHeldMask() & ACTION_C) == 0);
    }

    @Override
    public List<Entry> entries(LevelManager level) {
        int zone = level.getRomZoneId();
        int act = level.getCurrentAct();
        if (zone < 0 || zone >= LIST_ZONES || act < 0 || act > 1) return List.of();
        int index = zone * 2 + act;
        try {
            Rom rom = GameServices.rom().getRom();
            if (rom != cachedRom || index != cachedList) {
                cached = decode(RomByteReader.fromRom(rom), zone, index);
                cachedRom = rom;
                cachedList = index;
            }
            return cached;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read Sonic 3 & Knuckles debug catalogue", e);
        }
    }

    private List<Entry> decode(RomByteReader rom, int zone, int index) {
        boolean firstSet = S3kZoneSet.forZone(zone) == S3kZoneSet.S3KL;
        int objects = firstSet ? S3KL_OBJECTS : SKL_OBJECTS;
        int objectCount = firstSet ? 256 : 185;
        Map<Integer, Integer> idsByRoutine = new HashMap<>();
        for (int i = 0; i < objectCount; i++) {
            idsByRoutine.putIfAbsent(rom.readU32BE(objects + i * 4), i);
        }
        int list = DEBUG_LISTS + rom.readS16BE(DEBUG_LISTS + index * 2);
        int count = rom.readU16BE(list);
        var entries = new ArrayList<Entry>(count);
        for (int i = 0; i < count; i++) {
            int row = list + 2 + i * 10;
            int routine = rom.readU32BE(row) & 0xFFFFFF;
            int frame = rom.readU8(row);
            int subtype = rom.readU8(row + 4);
            // All locked-on debug routines have an ID in their zone's Sprite_Listing table.
            int id = idsByRoutine.get(routine);
            Preview preview;
            if (id == Sonic3kObjectIds.RING || id == Sonic3kObjectIds.PATH_SWAP) {
                preview = (level, x, y, flipX, flipY) -> level.getRingManager().drawRingFrameAt(x, y, frame);
            } else {
                preview = LevelDebugPlacementProvider.objectPreview(
                        Sonic3kObjectRegistry.staticPlacementPreview(new ObjectSpawn(0, 0, id, subtype, 0, false, 0)));
            }
            // loc_92BB2 (sonic3k.asm:200308-200329) gives placed monitors subtype 9.
            entries.add(new Entry(id, id == Sonic3kObjectIds.MONITOR ? 9 : subtype, preview));
        }
        return List.copyOf(entries);
    }

    @Override
    public void initializeCursor(LevelManager level, AbstractPlayableSprite player) {
        // loc_92A38 (sonic3k.asm:200165-200181).
        var camera = player.currentCamera();
        int mask = camera.screenYWrapValue();
        NativePositionOps.writeYPosPreserveSubpixel(player, (short) (player.getCentreY() & mask));
        camera.setY((short) (camera.getY() & mask));
        camera.setScrollLocked(false);
        if (player.isInWater()) {
            player.setInWater(false);
            if (player.getDrowningController() != null) player.getDrowningController().reset();
        }
        player.setAnimationId(player.resolveAnimationId(CanonicalAnimation.WALK));
    }

    @Override
    public void resetPlayer(AbstractPlayableSprite player) {
        // loc_92C0C and sub_92C54 (sonic3k.asm:200335-200380).
        // FixBugs=0 still gets d0=0 from the single-player lives HUD.
        player.setDead(false);
        player.setDeathCountdown(0);
        player.clearDrowningDeathState();
        player.setHurt(false);
        player.setObjectRoutineOverride(null);
        player.setObjectControlled(false);
        player.setObjectMappingFrameControl(false);
        player.setOnObject(false);
        player.setPushing(false);
        player.setSpindash(false);
        player.setSpindashCounter((short) 0);
        player.setPinballMode(false);
        player.setPinballSpeedLock(false);
        player.setRollingFlagPreserveRadii(false);
        player.setRollingJump(false);
        player.setRenderFlips(player.getRenderHFlip(), false);
        player.applyCustomRadii(9, 19);
        player.setAir(true);
        player.setXSpeed((short) 0);
        player.setYSpeed((short) 0);
        player.setGSpeed((short) 0);
        player.setSubpixelRaw(0, 0);
        player.setForcedAnimationId(-1);
        player.setAnimationId(player.resolveAnimationId(CanonicalAnimation.WALK));
        player.setAnimationFrameIndex(0);
    }
}
