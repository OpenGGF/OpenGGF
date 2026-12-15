package com.openggf.net.protocol;

import com.openggf.game.EngineOnly;

/** Wire-protocol constants for multiplayer time attack. */
@com.openggf.game.ModApi
public final class Protocol {
    // 4: Hello carries the player's appearance; UpdateProfile and PlayerLook added.
    // 5: ready (SetReady/PlayerReady/ReadyReset, SetReadyRule/ReadyRule) and lobby presence
    //    (binary lobby frames and aggregates between rounds).
    // 6: room chat modes, quick chat and explicit directory chat-mode metadata.
    // 7: private admission, invitation controls and correlated master requests.
    // 8: broker-bound route generations and host-issued frozen race launches.
    // 9: competition tracks, clocks, lap progress and server-mediated teleport contracts.
    // 10: round configs carry the room's arena lap total (1-9) and lap lists reach nine laps.
    public static final int VERSION = 10;
    // A full 256-player roster with bounded labels must fit in one control frame.
    @EngineOnly
    public static final int MAX_CONTROL_BYTES = 64 * 1024;
    @EngineOnly
    public static final int MAX_BINARY_BYTES = 4096;
    public static final int MAX_CHAT_CHARS = 200;
    @EngineOnly
    public static final long CHAT_MIN_INTERVAL_MILLIS = 2000;
    @EngineOnly
    public static final long PROFILE_MIN_INTERVAL_MILLIS = 1000;
    /** Fastest a member may change its ready state; faster changes are ignored. */
    @EngineOnly
    public static final long READY_MIN_INTERVAL_MILLIS = 250;
    public static final int MAX_PLAYERS_DIRECT = 8;
    public static final int MAX_PLAYERS_RELAY = 256;
    @EngineOnly
    public static final int MAX_MASTER_FRAME_BYTES = 2 * MAX_CONTROL_BYTES + 1024;
    /** Reserved RoomListResult totalPages value for a rate-limited request. */
    @EngineOnly
    public static final int ROOM_LIST_RATE_LIMITED = -1;

    private Protocol() {
    }
}
