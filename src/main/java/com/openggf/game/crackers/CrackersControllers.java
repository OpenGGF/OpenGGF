package com.openggf.game.crackers;

/** sub_7F2E and loc_8A3A poll both pads even while free movement is paused. */
final class CrackersControllers {
    private final int[] history = new int[16];
    private int cursor;
    private final boolean following;
    CrackersPad one = CrackersPad.sample(0, 0, false, false);
    CrackersPad two = CrackersPad.sample(0, 0, false, false);

    CrackersControllers(boolean following) {
        this.following = following;
    }

    CrackersControllers(CrackersControllers source) {
        this(source.following);
        cursor = source.cursor;
        one = source.one;
        two = source.two;
        System.arraycopy(source.history, 0, history, 0, history.length);
    }

    void poll(int primary, int partner, boolean oneConsumed, boolean twoConsumed) {
        one = CrackersPad.sample(primary, oneConsumed ? one.held() & 15 : one.held(), false, false);
        two = CrackersPad.sample(following ? history[cursor] : partner,
                twoConsumed ? two.held() & 15 : two.held(), following, one.action());
        history[cursor] = one.held();
        cursor = (cursor + 1) & 15;
    }
}
