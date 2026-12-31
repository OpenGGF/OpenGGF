package mansion;

import com.openggf.mods.state.ModSaveCodec;
import com.openggf.mods.state.ModSaveLoadResult;

import static com.openggf.mods.state.ModSaveLoadResult.Status.*;

/**
 * One permanent punch per catch or boss phase. A player can leave a wing
 * half done, try its other room and return to exactly the right guest.
 * The purse is always derived, never incremented on load or retry.
 */
final class Journal {
    static final int PRICE = 5, HOSE = 1, REEL = 2, WHEEL = 3;
    private final Room[] rooms = Room.values();
    private final Tug.Guest[] album = Tug.Guest.values();
    static final int GUESTS = 8;
    static final int STICKERS = GUESTS + 10;
    enum Stop { ROOM, LAB, SUPPER }
    Room room = Room.HALL;
    private int punches;
    int secrets, foil, clean, tricks, gear;
    // A new invitation keeps the extra game open even if it has never been played.
    boolean returning;
    Fitting fitting = Fitting.BARE;
    int courage = 3;
    Stop stop = Stop.ROOM;

    boolean inLab() { return stop == Stop.LAB; }
    private static int through(int count) { return (1 << count) - 1; }
    private boolean has(int number) { return (punches & (1 << (number - 1))) != 0; }
    int step() { return Integer.bitCount(punches); }
    int progress(Room r) {
        return r.first + Integer.bitCount(punches & (through(r.end) ^ through(r.first)));
    }
    boolean clear(Room place) { return has(place.end); }
    boolean open(Room place) {
        int required = through(switch (place) {
            case LIBRARY -> Room.GALLERY.first;
            case BOILER -> Room.LAUNDRY.first;
            default -> place.first;
        });
        return (punches & required) == required && gear >= place.gear;
    }
    int catchNext() {
        int index = progress(room);
        if (index >= room.end) throw new IllegalStateException("Cleared room");
        punches |= 1 << index;
        return index + 1;
    }

    boolean stamp(Tug t) {
        int flag = 1 << t.guest.ordinal();
        int before = ribbons();
        if (t.gold) foil |= flag;
        if (t.clean) clean |= flag;
        if (t.trick) tricks |= flag;
        return ribbons() > before;
    }

    int ribbons() {
        return Integer.bitCount(foil) + Integer.bitCount(clean) + Integer.bitCount(tricks);
    }
    boolean finished() { return clear(Room.TOWER); }
    boolean found(Room place) { return (secrets & (1 << place.ordinal())) != 0; }
    boolean hose() { return gear >= HOSE; }

    // The lid is part of the dinner service. Only the chef pays a bolt.
    int bolts() {
        int earned = Integer.bitCount(punches & through(Room.TOWER.first)) - (has(6) ? 1 : 0);
        return earned - gear * PRICE;
    }

    boolean canBuy() { return gear < WHEEL && bolts() >= PRICE; }

    boolean fit() {
        if (!canBuy()) return false;
        gear++;
        return true;
    }

    boolean sticker(int index) {
        if (index >= GUESTS) return (secrets & (1 << (index - GUESTS))) != 0;
        // These two can make their first appearance in either sister room.
        return switch (album[index]) {
            case FOLIO -> has(8) || has(10);
            case MIRROR -> has(13) || has(16);
            default -> has(album[index].debut);
        };
    }

    int collected() {
        int count = Integer.bitCount(secrets);
        for (int i = 0; i < GUESTS; i++) if (sticker(i)) count++;
        return count;
    }

    Room nextRoom() {
        for (Room room : rooms) if (!clear(room)) return room;
        for (Room room : rooms) if (!found(room)) return room;
        return Room.TOWER;
    }

    /** The old linear route maps to the low N bits. Reject a future
     * version before looking for a backup, even if it is much larger. */
    static final class Codec implements ModSaveCodec<Journal> {
        private static final String CURRENT = "Mansion/3";
        @Override public String encode(Journal j) { return encode(j, CURRENT); }

        private String encode(Journal j, String version) {
            String landing = switch (j.stop) {
                case ROOM -> "0";
                case LAB -> "1";
                case SUPPER -> "supper";
            };
            boolean modern = version.equals(CURRENT);
            return version + "|" + j.room.id + "|" + (modern ? j.punches : j.step())
                    + "|" + j.secrets + "|" + j.foil + "|" + j.courage + "|" + j.gear + "|" + landing
                    + (modern ? "|" + j.clean + "|" + j.tricks + "|" + j.fitting.id : "")
                    + (j.returning ? "|again" : "");
        }

        @Override public ModSaveLoadResult<Journal> decode(String text) {
            if (!text.startsWith("Mansion/")) return ModSaveLoadResult.rejected(CORRUPT);
            // A future format may be larger. Never roll it back to an older backup.
            int end = text.indexOf('|');
            String version = end < 0 ? text : text.substring(0, end);
            boolean legacy = version.equals("Mansion/1");
            boolean modern = version.equals(CURRENT);
            if (!modern && !legacy && !version.equals("Mansion/2")) return ModSaveLoadResult.rejected(INCOMPATIBLE);
            if (text.length() > 256) return ModSaveLoadResult.rejected(CORRUPT);
            String[] s = text.split("[|]", -1);
            if (modern ? s.length != 11 && s.length != 12 : s.length != 8)
                return ModSaveLoadResult.rejected(CORRUPT);
            Journal j = new Journal();
            j.returning = s.length == 12 && s[11].equals("again");
            for (Room r : j.rooms) if (s[1].equals(r.id)) j.room = r;
            try {
                int progress = Integer.parseInt(s[2]);
                j.punches = modern ? progress : through(progress);
                j.secrets = Integer.parseInt(s[3]);
                j.foil = Integer.parseInt(s[4]);
                j.courage = Integer.parseInt(s[5]);
                j.gear = Integer.parseInt(s[6]);
                if (modern) {
                    j.clean = Integer.parseInt(s[8]);
                    j.tricks = Integer.parseInt(s[9]);
                    for (Fitting f : Fitting.values()) if (f.id.equals(s[10])) j.fitting = f;
                }
                j.stop = switch (s[7]) {
                    case "1" -> Stop.LAB;
                    case "supper" -> Stop.SUPPER;
                    default -> Stop.ROOM;
                };
            } catch (NumberFormatException badNumber) {
                return ModSaveLoadResult.rejected(CORRUPT);
            }
            if (!encode(j, s[0]).equals(text) || j.punches >>> Room.TOWER.end != 0
                    || j.gear < 0 || j.gear > WHEEL || j.bolts() < 0
                    || !j.open(j.room) || !modern && j.step() < j.room.first || j.courage < 1 || j.courage > 3
                    || j.stop == Stop.SUPPER && (!j.finished() || j.room != Room.TOWER)
                    || (j.secrets >>> j.rooms.length) != 0 || !j.fitting.available(j)
                    || (j.foil | j.clean | j.tricks) >>> GUESTS != 0
                    || legacy && (j.step() > Room.DINING.end || j.gear > HOSE || j.room.ordinal() > 3
                    || (j.secrets >>> 4) != 0 || (j.foil >>> 3) != 0))
                return ModSaveLoadResult.rejected(CORRUPT);
            for (Room r : j.rooms) {
                if (j.progress(r) > r.first && (!j.open(r) || !j.has(r.first + 1))
                        || j.found(r) && !j.clear(r))
                    return ModSaveLoadResult.rejected(CORRUPT);
            }
            for (int i = 0; i < GUESTS; i++)
                if (((j.foil | j.clean | j.tricks) & (1 << i)) != 0 && !j.sticker(i))
                    return ModSaveLoadResult.rejected(CORRUPT);
            return ModSaveLoadResult.valid(j);
        }
    }
}
