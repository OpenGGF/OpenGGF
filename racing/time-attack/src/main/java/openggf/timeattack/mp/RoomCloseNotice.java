package openggf.timeattack.mp;

import com.openggf.mods.ModMessages;
import openggf.timeattack.ui.LocalizedText;

/**
 * Player-facing words for a room connection that ended. A master relay room that closes on
 * purpose sends its reason in the WebSocket close frame; the known wire reasons map to localized
 * notices and HUD plates without ever comparing translated text.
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

    /** True when the server sent a known intentional close reason rather than a dropped connection. */
    public static boolean intentionalClose(String reason) {
        return OPERATOR_CLOSED_REASON.equals(reason) || RELAY_HOST_LEFT_REASON.equals(reason);
    }

    /** The menu notice for a room connection that ended with {@code reason} (null when unknown). */
    public static String notice(String reason) {
        return notice(reason, null);
    }

    /** Localized menu notice for a room connection that ended with {@code reason}. */
    public static String notice(String reason, ModMessages messages) {
        return noticeMessage(reason).resolve(messages);
    }

    /** Deferred menu notice message for a room connection that ended with {@code reason}. */
    public static LocalizedText.Message noticeMessage(String reason) {
        if (OPERATOR_CLOSED_REASON.equals(reason)) {
            return LocalizedText.Message.of("close.operator_closed", OPERATOR_CLOSED);
        }
        if (RELAY_HOST_LEFT_REASON.equals(reason)) {
            return LocalizedText.Message.of("close.host_left", HOST_LEFT);
        }
        return LocalizedText.Message.of("close.connection_lost", CONNECTION_LOST);
    }

    /** The in-race HUD plate for the same ending. */
    public static String plate(String reason) {
        return plate(reason, null);
    }

    /** Localized in-race HUD plate for the same ending. */
    public static String plate(String reason, ModMessages messages) {
        if (intentionalClose(reason)) {
            return messages == null ? ROOM_CLOSED_PLATE : messages.text("hud.mp.room_closed");
        }
        return messages == null ? CONNECTION_LOST_PLATE : messages.text("hud.mp.connection_lost");
    }
}
