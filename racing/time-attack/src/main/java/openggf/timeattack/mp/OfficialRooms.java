package openggf.timeattack.mp;

/**
 * Official rooms: public relay rooms the master server opens from its own configuration and runs
 * with no player as host. The master gives them room IDs in a namespace player rooms never get
 * ({@code r-N}), so the browser and the lobby recognise them without a protocol change, and both
 * sides share the automatic-start rule below.
 *
 * <p>Between rounds the master starts the next round as soon as every player present is ready,
 * or {@link #AUTO_START_WAIT_MILLIS} after the first player readies, whichever comes first.
 * Rooms of six or more players use the auto-ready rule, so their rounds follow one another after
 * the results (and any track vote).
 */
public final class OfficialRooms {
    /** Every official room ID starts with this; the master assigns no other room such an ID. */
    public static final String ID_PREFIX = "official-";

    /** The longest lobby wait once someone is ready: a round never waits on idle players longer. */
    public static final long AUTO_START_WAIT_MILLIS = 30_000;

    private OfficialRooms() {
    }

    /** Whether {@code roomId} names a room the master runs itself. */
    public static boolean isOfficial(String roomId) {
        return roomId != null && roomId.startsWith(ID_PREFIX) && roomId.length() > ID_PREFIX.length();
    }

    /** The room ID the master lists the configured room {@code id} under. */
    public static String roomId(String id) {
        return ID_PREFIX + id;
    }
}
