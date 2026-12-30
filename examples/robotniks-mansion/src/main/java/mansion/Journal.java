package mansion;

import com.openggf.mods.state.ModSaveCodec;
import com.openggf.mods.state.ModSaveLoadResult;

import static com.openggf.mods.state.ModSaveLoadResult.Status.*;

/**
 * The last safe landing. A step is a guest safely home or a boss phase finished.
 * Currency, doors and ordinary stickers are derived from that one monotone count.
 * Restarting a catch never charges for an upgrade a second time.
 */
final class Journal {
    static final int HOSE_PRICE = 5;
    static final int GUESTS = 3;
    static final int STICKERS = GUESTS + 4;
    Room room = Room.HALL;
    int step, secrets, foil;
    int courage = 3;
    boolean hose, inLab;

    boolean clear(Room place) { return step >= place.end; }
    boolean open(Room place) { return step >= place.first && (place != Room.DINING || hose); }
    boolean finished() { return clear(Room.DINING); }
    boolean found(Room place) { return (secrets & (1 << place.ordinal())) != 0; }
    int bolts() { return Math.min(step, HOSE_PRICE) - (hose ? HOSE_PRICE : 0); }
    boolean fitHose() {
        if (hose || bolts() < HOSE_PRICE) return false;
        hose = true;
        return true;
    }

    boolean sticker(int index) {
        return switch (index) {
            case 0 -> step >= 1;
            case 1 -> step >= 2;
            case 2 -> finished();
            default -> (secrets & (1 << (index - GUESTS))) != 0;
        };
    }

    int collected() {
        return Integer.bitCount(secrets) + Math.min(2, step) + (finished() ? 1 : 0);
    }

    Room nextRoom() {
        if (!clear(Room.HALL)) return Room.HALL;
        if (!clear(Room.CLOAK)) return Room.CLOAK;
        if (!clear(Room.TEA)) return Room.TEA;
        return Room.DINING;
    }

    /**
     * A version and stable room names keep this independent of labels, slot numbers
     * and mod release versions. Reject impossible purchases and unopened destinations.
     */
    static final class Codec implements ModSaveCodec<Journal> {
        @Override public String encode(Journal j) {
            return "Mansion/1|" + j.room.id + "|" + j.step + "|" + j.secrets + "|" + j.foil
                    + "|" + j.courage + "|" + (j.hose ? 1 : 0) + "|" + (j.inLab ? 1 : 0);
        }

        @Override public ModSaveLoadResult<Journal> decode(String text) {
            if (!text.startsWith("Mansion/") || text.length() > 256) return ModSaveLoadResult.rejected(CORRUPT);
            String[] s = text.split("[|]", -1);
            if (!s[0].equals("Mansion/1")) return ModSaveLoadResult.rejected(INCOMPATIBLE);
            if (s.length != 8) return ModSaveLoadResult.rejected(CORRUPT);
            Journal j = new Journal();
            for (Room r : Room.values()) if (s[1].equals(r.id)) j.room = r;
            try {
                j.step = Integer.parseInt(s[2]);
                j.secrets = Integer.parseInt(s[3]);
                j.foil = Integer.parseInt(s[4]);
                j.courage = Integer.parseInt(s[5]);
                j.hose = s[6].equals("1");
                j.inLab = s[7].equals("1");
            } catch (NumberFormatException badNumber) {
                return ModSaveLoadResult.rejected(CORRUPT);
            }
            if (!encode(j).equals(text) || j.step < 0 || j.step > Room.DINING.end
                    || j.hose && j.step < HOSE_PRICE || !j.hose && j.step > HOSE_PRICE
                    || !j.open(j.room) || j.courage < 1 || j.courage > 3
                    || (j.secrets & ~15) != 0 || (j.foil & ~7) != 0)
                return ModSaveLoadResult.rejected(CORRUPT);
            for (Room r : Room.values())
                if (j.found(r) && !j.open(r)) return ModSaveLoadResult.rejected(CORRUPT);
            for (int i = 0; i < GUESTS; i++)
                if ((j.foil & (1 << i)) != 0 && !j.sticker(i)) return ModSaveLoadResult.rejected(CORRUPT);
            return ModSaveLoadResult.valid(j);
        }
    }
}
