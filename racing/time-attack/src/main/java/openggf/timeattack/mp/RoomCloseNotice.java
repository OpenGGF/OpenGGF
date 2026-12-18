package openggf.timeattack.mp;

/**
 * Player-facing words for a room connection that ended. A master relay room that closes on
 * purpose sends its reason in the WebSocket close frame; the known reasons read as words, and
 * anything else (including a raw server reason this build does not know) reads as a lost
 * connection, as before. The wording fits the browser's one-line status at 320 px.
 */
public final class RoomCloseNotice {
    /** Why the master closes an official room an operator closed ({@code racing-server official-rooms close}). */
    public static final String OPERATOR_CLOSED_REASON = "official room closed by the server operator";
    /** Why the master closes a player's relay room when its host leaves. */
    public static final String RELAY_HOST_LEFT_REASON = "relay host left";

    public static final String OPERATOR_CLOSED = "The server closed this room";
    public static final String HOST_LEFT = "The host left and the room closed";
    public static final String CONNECTION_LOST = "Connection to the room was lost";
    /** The in-race plate for a room that closed on purpose (the plate is capitals, at most 220 px). */
    static final String ROOM_CLOSED_PLATE = "ROOM CLOSED";
    static final String CONNECTION_LOST_PLATE = "CONNECTION LOST";

    private RoomCloseNotice() {
    }

    /** The menu notice for a room connection that ended with {@code reason} (null when unknown). */
    public static String notice(String reason) {
        if (reason == null) return CONNECTION_LOST;
        return switch (reason) {
            case OPERATOR_CLOSED_REASON -> OPERATOR_CLOSED;
            case RELAY_HOST_LEFT_REASON -> HOST_LEFT;
            default -> CONNECTION_LOST;
        };
    }

    /** The in-race HUD plate for the same ending. */
    public static String plate(String reason) {
        return notice(reason).equals(CONNECTION_LOST) ? CONNECTION_LOST_PLATE : ROOM_CLOSED_PLATE;
    }
}
