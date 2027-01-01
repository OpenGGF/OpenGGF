package com.openggf.game.coop;

import com.openggf.sprites.playable.AbstractPlayableSprite;

/** Optional team rule. Move one field pickup to a friend, without minting a second ring. */
final class CoopSpareRings {
    record State(int post, int recipients) {
        static final State EMPTY = new State(-1, 0);
    }

    private final CoopRoster roster;
    private State state = State.EMPTY;

    CoopSpareRings(CoopRoster roster) { this.roster = roster; }

    State capture() { return state; }
    void restore(State state) { this.state = state; }

    AbstractPlayableSprite recipient(AbstractPlayableSprite collector) {
        if (collector.getRingCount() <= 0 || roster.slotOf(collector) < 0) return collector;
        var checkpoint = collector.currentLevelManagerIfAvailable().getCheckpointState();
        if (checkpoint != null && checkpoint.getStarPostActivationMark() > state.post()) {
            state = new State(checkpoint.getStarPostActivationMark(), 0);
        }
        var camera = collector.currentCamera();
        long nearest = Long.MAX_VALUE;
        int winner = -1;
        for (int seat = 0; seat < roster.members().size(); seat++) {
            var friend = roster.members().get(seat);
            if ((state.recipients() & (1 << seat)) != 0 || friend == collector || !roster.canLead(seat)
                    || friend.getRingCount() != 0 || friend.hasShield() || friend.isHurt()
                    || friend.isObjectControlled() || friend.isControlLocked()) continue;
            int sx = friend.getCentreX() - camera.getX();
            int sy = CoopCamera.relativeY(camera, friend.getCentreY(), camera.getY());
            if (sx < 0 || sx >= camera.getWidth() || sy < 0 || sy >= camera.getHeight()) continue;
            long dx = collector.getCentreX() - friend.getCentreX();
            long dy = CoopCamera.relativeY(camera, collector.getCentreY(), friend.getCentreY());
            long distance = dx * dx + dy * dy;
            if (distance < nearest) {
                winner = seat;
                nearest = distance;
            }
        }
        if (winner < 0) return collector;
        state = new State(state.post(), state.recipients() | (1 << winner));
        return roster.members().get(winner);
    }
}
