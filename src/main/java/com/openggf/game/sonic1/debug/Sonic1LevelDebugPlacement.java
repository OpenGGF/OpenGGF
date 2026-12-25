package com.openggf.game.sonic1.debug;

import com.openggf.camera.Camera;
import com.openggf.control.PlayerInputState;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.GameServices;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.internal.LevelDebugPlacementProvider;
import com.openggf.game.sonic1.Sonic1RomProfile;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.game.sonic1.objects.Sonic1ObjectRegistry;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import static com.openggf.control.InputActionMasks.ACTION_A;
import static com.openggf.control.InputActionMasks.ACTION_B;

public final class Sonic1LevelDebugPlacement implements LevelDebugPlacementProvider {
    // DebugList (_incObj/DebugMode.asm:371-389), verified in both retail revisions.
    private static final int REV00_LISTS = 0x1D16E;
    private static final int REV01_LISTS = 0x1D93A;
    private static final int LEVEL_LISTS = 7;
    // Debug_Init (_incObj/DebugMode.asm:104-114) uses speed 1 with FixBugs=0.
    // Debug_Control (_incObj/DebugMode.asm:141-178) resets it to 15 on a neutral frame.
    private static final CursorMotion MOTION = new CursorMotion(12, 1, 15, 1, 255, 4);
    private Rom cachedRom;
    private int cachedZone = -1;
    private List<Entry> cached = List.of();

    @Override public CursorMotion cursorMotion() { return MOTION; }
    @Override public int cursorTop(Camera camera) { return 0; }
    @Override public int cursorBottom(Camera camera) { return 0x7FF; }
    // HUD_Update (_inc/HUD Update.asm:6-8) takes HudDebug (119-162) while
    // f_debugmode is set, skipping the entire timer path even outside placement.
    @Override public boolean freezesLevelTimer() { return true; }

    @Override
    public void onLevelLoad(LevelDebugPlacement placement, PlayerInputState input) {
        // Level_ChkDebug (sonic.asm:2877-2886).
        if (placement.isCheatUnlocked() && (input.actionHeldMask() & ACTION_A) != 0) {
            placement.enableCheat();
        }
    }

    @Override
    public boolean canEnter(LevelManager level, AbstractPlayableSprite player,
                            PlayerInputState input, boolean cheatEnabled) {
        // Sonic_Control (_incObj/01 Sonic.asm:51-57). FixBugs=0 omits the hurt and death gates.
        return cheatEnabled && !player.isHurt() && !player.getDead() && (input.actionPressedMask() & ACTION_B) != 0;
    }

    @Override
    public List<Entry> entries(LevelManager level) {
        int zone = level.getRomZoneId();
        if (zone < 0 || zone >= LEVEL_LISTS) return List.of();
        try {
            Rom rom = GameServices.rom().getRom();
            if (rom != cachedRom || zone != cachedZone) {
                var reader = RomByteReader.fromRom(rom);
                int table = Sonic1RomProfile.isRev00(reader) ? REV00_LISTS : REV01_LISTS;
                int list = table + reader.readS16BE(table + zone * 2);
                int count = reader.readU16BE(list);
                var entries = new ArrayList<Entry>(count);
                for (int i = 0; i < count; i++) {
                    int row = list + 2 + i * 8;
                    int id = reader.readU8(row);
                    int subtype = reader.readU8(row + 4);
                    int frame = reader.readU8(row + 5);
                    Preview preview = id == Sonic1ObjectIds.RING
                            ? (world, x, y, flipX, flipY) -> {
                                if (frame < 8) world.getRingManager().drawRingFrameAt(x, y, frame);
                            }
                            : LevelDebugPlacementProvider.objectPreview(
                                    Sonic1ObjectRegistry.staticPlacementPreview(new ObjectSpawn(0, 0, id, subtype, 0, false, 0)));
                    entries.add(new Entry(id, subtype, preview));
                }
                cached = List.copyOf(entries);
                cachedRom = rom;
                cachedZone = zone;
            }
            return cached;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read Sonic 1 debug catalogue", e);
        }
    }

    @Override
    public void initializeCursor(LevelManager level, AbstractPlayableSprite player) {
        // Debug_Init (_incObj/DebugMode.asm:20-42), FixBugs=0 preserves movement and status.
        Camera camera = player.currentCamera();
        camera.setMinYCurrent((short) 0);
        camera.setMaxYTarget((short) (0x800 - 224));
        NativePositionOps.writeYPosPreserveSubpixel(player, player.getCentreY() & 0x7FF);
        camera.setY((short) (camera.getY() & 0x7FF));
        player.setAnimationId(player.resolveAnimationId(CanonicalAnimation.WALK));
    }

    @Override
    public void resetPlayer(AbstractPlayableSprite player) {
        // Debug_ExitDebugMode (_incObj/DebugMode.asm:316-332).
        player.setAnimationId(player.resolveAnimationId(CanonicalAnimation.WALK));
        player.setSubpixelRaw(0, 0);
    }
}
