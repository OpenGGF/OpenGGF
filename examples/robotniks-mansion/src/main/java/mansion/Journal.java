package mansion;

import com.openggf.mods.state.ModSaveCodec;
import com.openggf.mods.state.ModSaveLoadResult;

import static com.openggf.mods.state.ModSaveLoadResult.Status.*;

/**
 * The last safe landing. A step is a guest safely home or a boss phase finished.
 * Derive currency, doors and ordinary stickers from that count. Never charge a
 * second time when the player restarts a catch.
 */
final class Journal {
    static final int PRICE = 5, HOSE = 1, REEL = 2, WHEEL = 3;
    private final Room[] rooms = Room.values();
    private final Tug.Guest[] album = Tug.Guest.values();
    static final int GUESTS = 8;
    static final int STICKERS = GUESTS + 10;
    enum Stop { ROOM, LAB, SUPPER }
    Room room = Room.HALL;
    int step, secrets, foil, gear;
    int courage = 3;
    Stop stop = Stop.ROOM;

    boolean inLab() { return stop == Stop.LAB; }
    boolean clear(Room place) { return step >= place.end; }
    boolean open(Room place) { return step >= place.first && gear >= place.gear; }
    boolean finished() { return clear(Room.TOWER); }
    boolean found(Room place) { return (secrets & (1 << place.ordinal())) != 0; }
    boolean hose() { return gear >= HOSE; }

    // The lid is part of the dinner service. Only the chef pays a bolt.
    int bolts() {
        int earned = Math.min(step, Room.TOWER.first) - (step > Room.DINING.first ? 1 : 0);
        return earned - gear * PRICE;
    }

    boolean canBuy() { return gear < WHEEL && bolts() >= PRICE; }

    boolean fit() {
        if (!canBuy()) return false;
        gear++;
        return true;
    }

    boolean sticker(int index) {
        return index < GUESTS ? step >= album[index].debut : (secrets & (1 << (index - GUESTS))) != 0;
    }

    int collected() {
        int count = Integer.bitCount(secrets);
        for (Tug.Guest guest : album) if (step >= guest.debut) count++;
        return count;
    }

    Room nextRoom() {
        for (Room room : rooms) if (!clear(room)) return room;
        for (Room room : rooms) if (!found(room)) return room;
        return Room.TOWER;
    }

    /** Version 1 used the same first four room names and sticker bits.
     * Its hose flag becomes gear level 0 or 1. A completed preview continues
     * at the gallery, retaining the first boss and every foil. */
    static final class Codec implements ModSaveCodec<Journal> {
        @Override public String encode(Journal j) { return encode(j, "Mansion/2"); }

        private String encode(Journal j, String version) {
            String landing = switch (j.stop) {
                case ROOM -> "0";
                case LAB -> "1";
                case SUPPER -> "supper";
            };
            return version + "|" + j.room.id + "|" + j.step + "|" + j.secrets + "|" + j.foil
                    + "|" + j.courage + "|" + j.gear + "|" + landing;
        }

        @Override public ModSaveLoadResult<Journal> decode(String text) {
            if (!text.startsWith("Mansion/")) return ModSaveLoadResult.rejected(CORRUPT);
            // A future format may be larger. Never roll it back to an older backup.
            int end = text.indexOf('|');
            String version = end < 0 ? text : text.substring(0, end);
            boolean legacy = version.equals("Mansion/1");
            if (!legacy && !version.equals("Mansion/2")) return ModSaveLoadResult.rejected(INCOMPATIBLE);
            if (text.length() > 256) return ModSaveLoadResult.rejected(CORRUPT);
            String[] s = text.split("[|]", -1);
            if (s.length != 8) return ModSaveLoadResult.rejected(CORRUPT);
            Journal j = new Journal();
            for (Room r : j.rooms) if (s[1].equals(r.id)) j.room = r;
            try {
                j.step = Integer.parseInt(s[2]);
                j.secrets = Integer.parseInt(s[3]);
                j.foil = Integer.parseInt(s[4]);
                j.courage = Integer.parseInt(s[5]);
                j.gear = Integer.parseInt(s[6]);
                j.stop = switch (s[7]) {
                    case "1" -> Stop.LAB;
                    case "supper" -> Stop.SUPPER;
                    default -> Stop.ROOM;
                };
            } catch (NumberFormatException badNumber) {
                return ModSaveLoadResult.rejected(CORRUPT);
            }
            if (!encode(j, s[0]).equals(text) || j.step < 0 || j.step > Room.TOWER.end
                    || j.gear < 0 || j.gear > WHEEL || j.bolts() < 0
                    || !j.open(j.room) || j.courage < 1 || j.courage > 3
                    || j.stop == Stop.SUPPER && (!j.finished() || j.room != Room.TOWER)
                    || (j.secrets >>> j.rooms.length) != 0 || (j.foil >>> GUESTS) != 0
                    || legacy && (j.step > Room.DINING.end || j.gear > HOSE || j.room.ordinal() > 3
                    || (j.secrets >>> 4) != 0 || (j.foil >>> 3) != 0))
                return ModSaveLoadResult.rejected(CORRUPT);
            for (Room r : j.rooms) {
                if (j.step > r.first && j.gear < r.gear || j.found(r) && !j.clear(r))
                    return ModSaveLoadResult.rejected(CORRUPT);
            }
            for (int i = 0; i < GUESTS; i++)
                if ((j.foil & (1 << i)) != 0 && !j.sticker(i)) return ModSaveLoadResult.rejected(CORRUPT);
            return ModSaveLoadResult.valid(j);
        }
    }
}
