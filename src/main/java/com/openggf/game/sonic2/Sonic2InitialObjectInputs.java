package com.openggf.game.sonic2;

import com.openggf.data.RomByteReader;
import com.openggf.game.internal.NativeLevelLoadInputs;
import com.openggf.game.internal.NativeLevelLoadInputs.RegionSelection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Identities of independently prepared RunObject callbacks from the executable cartridge. */
public final class Sonic2InitialObjectInputs {
    public enum Cut { DISPATCH, PLAYABLE_ART_PUBLICATION }

    private record Callback(int id, Cut cut) { }

    private final RomByteReader rom;
    private final int dispatch;
    private final int indexBeforeFirstEntry;
    private final Map<Callback, NativeLevelLoadInputs> identities = new HashMap<>();

    public Sonic2InitialObjectInputs(RomByteReader rom, int dispatch) {
        this.rom = rom;
        this.dispatch = dispatch;
        // RunObject (s2.asm:29833-29845) selects Obj_Index-4(pc,d0.w)
        // and calls the resulting native callback with jsr (a1).
        int extension = dispatch - 2;
        if (rom.readU16BE(dispatch - 4) != 0x227B || rom.readU16BE(dispatch) != 0x4E91
                || rom.readU8(extension) != 0) {
            throw new IllegalArgumentException("Unverified S2 object dispatch");
        }
        indexBeforeFirstEntry = extension + (byte) rom.readU8(extension + 1);
    }

    public NativeLevelLoadInputs inputs(int objectId, Cut cut) {
        if (objectId < 1 || objectId > 0xFF) throw new IllegalArgumentException("Missing live S2 object ID");
        return identities.computeIfAbsent(new Callback(objectId, cut), this::resolve);
    }

    private NativeLevelLoadInputs resolve(Callback callback) {
        int indexEntry = indexBeforeFirstEntry + 4 * callback.id();
        int pointer = rom.readU32BE(indexEntry);
        if (pointer <= 0 || pointer >= rom.size() || (pointer & 1) != 0) {
            throw new IllegalArgumentException("S2 object callback does not address executable ROM");
        }
        int encodedRole = switch (callback.cut()) {
            case DISPATCH -> 0;
            case PLAYABLE_ART_PUBLICATION -> 1;
        };
        return NativeLevelLoadInputs.fromRom(rom,
                List.of(new RegionSelection(dispatch, 2), new RegionSelection(indexEntry, 4)), List.of(encodedRole));
    }
}
