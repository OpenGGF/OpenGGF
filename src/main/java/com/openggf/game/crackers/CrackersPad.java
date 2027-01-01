package com.openggf.game.crackers;

/** One sample after loc_8A3A has combined the action buttons. */
record CrackersPad(int held, int pressed, boolean following, boolean leaderAction) {
    static final int UP = 1, DOWN = 2, LEFT = 4, RIGHT = 8, ACTION = 0x70;

    static CrackersPad sample(int buttons, int previous, boolean following, boolean leaderAction) {
        int held = buttons & 15;
        if ((buttons & ACTION) != 0) held |= ACTION;
        return new CrackersPad(held, held & ~previous, following, leaderAction);
    }

    int horizontal() {
        if ((held & LEFT) != 0) return -1;
        return (held & RIGHT) != 0 ? 1 : 0;
    }

    int vertical() {
        if ((held & UP) != 0) return -1;
        return (held & DOWN) != 0 ? 1 : 0;
    }

    boolean action() {
        return (held & ACTION) != 0;
    }

    boolean actionPressed() {
        return (pressed & ACTION) != 0;
    }

    boolean resisting() {
        return following ? leaderAction : (held & 15) != 0;
    }
}
