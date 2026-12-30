package com.openggf.game;

/**
 * The hub's 28-pixel O, positioned by the centre of its 16-pixel rim. Positions
 * and impulses are in 1/256 pixels. No world scroll, actors or gameplay state.
 */
final class CreditsPilot {
    static final int RADIUS = 8;
    static final int LEFT = 18, TOP = 36, BOTTOM = 151;
    private static final int UP_BIT = 1, DOWN_BIT = 2, LEFT_BIT = 4, RIGHT_BIT = 8;
    static final int STEER = 0x300;
    private static final int DIAGONAL = 0x21f;
    private int x, y, impulseX, impulseY;

    CreditsPilot(int centreX, int centreY) {
        x = centreX << 8;
        y = centreY << 8;
    }

    int x() { return x >> 8; }
    int y() { return y >> 8; }
    int impulseX() { return impulseX; }
    int impulseY() { return impulseY; }

    void resize(int width) {
        x = Math.clamp(x, LEFT << 8, (width - 10) << 8);
    }

    /**
     * sub_82772 and word_82832/word_82872 (sonic3k.asm:174890-175019).
     * A new impulse replaces the last one. Only the impulse decays, and
     * steering contributes again on the very tick of the dash.
     */
    void step(int held, boolean dash, int width) {
        int horizontal = held & (LEFT_BIT | RIGHT_BIT);
        int vertical = held & (UP_BIT | DOWN_BIT);
        boolean opposed = horizontal == (LEFT_BIT | RIGHT_BIT) || vertical == (UP_BIT | DOWN_BIT);
        int speed = opposed ? 0 : horizontal != 0 && vertical != 0 ? DIAGONAL : STEER;
        int dx = horizontal == 0 ? 0 : horizontal == LEFT_BIT ? -speed : speed;
        int dy = vertical == 0 ? 0 : vertical == UP_BIT ? -speed : speed;
        if (dash) {
            impulseX = horizontal == 0 && vertical == 0 ? 0x600 : 2 * dx;
            impulseY = 2 * dy;
        } else {
            impulseX = decay(impulseX);
            impulseY = decay(impulseY);
        }
        // sub_828B2 (sonic3k.asm:175024-175070) rejects a blocked axis
        // independently, retaining even its subpixel fraction.
        x = move(x, dx + impulseX, LEFT, width - 10);
        y = move(y, dy + impulseY, TOP, BOTTOM);
    }

    private static int decay(int value) {
        return value - Math.clamp(value, -0x40, 0x40);
    }

    private static int move(int position, int velocity, int min, int max) {
        int next = position + velocity;
        int pixel = next >> 8;
        return pixel >= min && pixel <= max ? next : position;
    }
}
