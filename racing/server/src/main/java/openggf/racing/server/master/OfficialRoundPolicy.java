package openggf.racing.server.master;

import com.openggf.net.hub.HostRoundEngine;
import com.openggf.net.hub.RoomHost;
import com.openggf.net.hub.RoomRoundAccess;
import com.openggf.net.protocol.ControlMessage;
import com.openggf.net.protocol.TrackKey;
import openggf.timeattack.mp.OfficialRooms;

import java.util.function.LongSupplier;

/**
 * Starts an official room's rounds in place of a host. Confined to the room's own loop and run
 * after each room tick.
 *
 * <p>Between rounds it notes when the first present player readied. In the lobby it starts the
 * next round as soon as the room's ready rule lets an owner start (everyone present is ready, or
 * the rule waits for nobody), or {@link OfficialRooms#AUTO_START_WAIT_MILLIS} after that first
 * ready. It never starts during the results linger or the track vote, and an empty room or one
 * where nobody is ready never races. A rotating room announces its next track when its lobby
 * opens after a round, the way a closed vote announces the winner; a voting room races the vote's
 * winner. Either way the round runs the room's own settings: open characters and its window.
 */
final class OfficialRoundPolicy {
    private final OfficialRoomConfig config;
    private final LongSupplier clock;
    private int trackIndex;
    private long readySince = -1;
    private long plannedAfterRound;

    OfficialRoundPolicy(OfficialRoomConfig config, LongSupplier clock) {
        this.config = config;
        this.clock = clock;
    }

    OfficialRoomConfig config() {
        return config;
    }

    /**
     * The room as the browser lists it: the track it races now or, once the lobby has announced
     * the next round (a rotation's next track or a closed vote's winner), that track. The room's
     * own descriptor changes only when a round starts, and an official room can wait in its lobby
     * with the next track announced and nobody ready for as long as it stays empty.
     */
    ControlMessage.RoomDescriptor listing(RoomHost room) {
        ControlMessage.RoomDescriptor current = room.descriptor();
        ControlMessage.RoundConfig next = room.round().phase() == HostRoundEngine.Phase.LOBBY
                ? room.round().votedNextConfig() : null;
        if (next == null) return current;
        return new ControlMessage.RoomDescriptor(current.name(), next.gameId(), next.zone(), next.act(),
                current.characterPolicy(), current.lockedCharacter(), current.maxPlayers(),
                current.verified(), current.accessPolicy(), current.chatMode(), next.trackKind(),
                next.mode());
    }

    void afterTick(RoomHost room) {
        HostRoundEngine.Phase phase = room.round().phase();
        if (phase == HostRoundEngine.Phase.COUNTDOWN || phase == HostRoundEngine.Phase.RUNNING) {
            readySince = -1;
            return;
        }
        long now = clock.getAsLong();
        boolean anyoneReady = room.players().stream().anyMatch(player -> room.isReady(player.slot()));
        if (!anyoneReady) {
            readySince = -1;
        } else if (readySince < 0) {
            readySince = now;
        }
        if (phase != HostRoundEngine.Phase.LOBBY) return;
        planRotation(room);
        if (readySince < 0
                || !room.readyToStart() && now - readySince < OfficialRooms.AUTO_START_WAIT_MILLIS) {
            return;
        }
        ControlMessage.RoundConfig voted = room.round().votedNextConfig();
        ControlMessage.RoundConfig next = voted != null ? voted
                : config.roundConfig(config.tracks().get(trackIndex));
        if (room.requestStartRound(next)) {
            readySince = -1;
            int started = config.tracks().indexOf(new TrackKey(next.gameId(), next.trackKind(),
                    next.zone(), next.act()).format());
            if (started >= 0) trackIndex = started;
        }
    }

    private void planRotation(RoomHost room) {
        long roundId = room.round().roundId();
        if (config.nextTrack() != OfficialRoomConfig.NextTrack.ROTATION || config.tracks().size() < 2
                || roundId == 0 || plannedAfterRound == roundId) {
            return;
        }
        plannedAfterRound = roundId;
        String nextKey = config.tracks().get((trackIndex + 1) % config.tracks().size());
        RoomRoundAccess.planNextRound(room, config.roundConfig(nextKey));
    }
}
