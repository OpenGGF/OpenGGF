package com.openggf.game.crackers;

import com.openggf.game.common.LinkedCartridge;

import java.io.IOException;

/**
 * A side-scrolling stage from gameplay entry. No title, launcher or trace
 * state is needed. Each step consumes one pair of controller samples.
 */
final class CrackersSession {
    final LinkedCartridge image;
    final CrackersStage stage;
    final CrackersStage.Layers layers;
    final CrackersPlayer first, second;
    final boolean following;
    final CrackersStage.View foreground, background;
    final CrackersLink link;
    final CrackersObjects objects;
    enum Result {
        PLAYING("Playing"), SUMMIT("Summit reached"), TIME_UP("Time up"), OUTSIDE_MAP("Outside the map");
        final String label;
        Result(String label) { this.label = label; }
    }
    Result result = Result.PLAYING;
    final CrackersControllers controls;
    int ticks, distance, cameraX, cameraY, backX, backY;
    int displayTick, tetherPhase;
    boolean stagger;
    private int targetX, targetY;
    int startX, startY, endX, endY;
    boolean openingColumns;
    private boolean throughCard;
    // Speed Slider initially draws from the header, then clears scroll.
    // Track which 16-pixel stage row each of the 16 visible slots still holds.
    private final int[] backRows = new int[16];

    CrackersSession(LinkedCartridge image, CrackersStage stage, boolean following) throws IOException {
        if (image.revision() != LinkedCartridge.Revision.CRACKERS) {
            throw new IOException("Side stages require the April Sonic Crackers prototype");
        }
        this.image = image;
        this.stage = stage;
        this.following = following;
        controls = new CrackersControllers(following);
        var rom = image.rom();
        layers = stage.read(rom);
        foreground = stage.view(rom, false);
        background = stage.view(rom, true);
        int firstRow = background.y() >> 4;
        for (int row = firstRow; row < firstRow + backRows.length; row++) backRows[row & 15] = row;
        var terrain = new CrackersTerrain(layers, image.profiles());
        var motion = new CrackersMotion(image.sine());
        link = new CrackersLink(image, motion);
        objects = new CrackersObjects(rom, stage, terrain, motion);
        // sub_BE72 uses the initial foreground scroll for both centres.
        int y = foreground.y() + 112;
        first = new CrackersPlayer(false, foreground.x() + 184, y, motion, terrain, rom);
        second = new CrackersPlayer(true, foreground.x() + 136, y, motion, terrain, rom);
        if (stage == CrackersStage.TECHNO_TOWER) {
            cameraX = foreground.x();
            cameraY = foreground.y();
            backX = background.x();
            backY = background.y();
            openingColumns = true;
        }
        first.markVisibleArea(cameraX, cameraY);
        second.markVisibleArea(cameraX, cameraY);
    }

    CrackersSession(CrackersSession source) {
        image = source.image;
        stage = source.stage;
        layers = source.layers;
        following = source.following;
        foreground = source.foreground;
        background = source.background;
        link = source.link;
        first = new CrackersPlayer(source.first);
        second = new CrackersPlayer(source.second);
        objects = new CrackersObjects(source.objects);
        controls = new CrackersControllers(source.controls);
        result = source.result;
        ticks = source.ticks;
        distance = source.distance;
        cameraX = source.cameraX;
        cameraY = source.cameraY;
        backX = source.backX;
        backY = source.backY;
        displayTick = source.displayTick;
        tetherPhase = source.tetherPhase;
        stagger = source.stagger;
        targetX = source.targetX;
        targetY = source.targetY;
        startX = source.startX;
        startY = source.startY;
        endX = source.endX;
        endY = source.endY;
        openingColumns = source.openingColumns;
        throughCard = source.throughCard;
        System.arraycopy(source.backRows, 0, backRows, 0, backRows.length);
    }

    int primary() { return controls.one.held(); }
    int secondary() { return controls.two.held(); }

    boolean finished() {
        return result != Result.PLAYING;
    }

    // loc_89E0 samples the pads, computes the tether, updates player one
    // then player two, and finally scrolls towards the pre-motion midpoint.
    void step(int primary, int partner) {
        if (finished()) return;
        int display = ticks + 1;
        move(primary, partner, display);
        finishUpdate(display);
    }

    void beginCard(int primary, int partner, int display) {
        throughCard = true;
        move(primary, partner, display);
    }

    void move(int primary, int partner, int display) {
        poll(primary, partner);
        advance(display);
    }

    void advance(int display) {
        tether(display);
        first.update(controls.one, second, distance);
        // sub_AA76 clears the leader's held action on a pickup. The
        // follower checks that live byte at loc_AB30, after the tether
        // already saw the press and the delayed pad was queued.
        var partner = controls.two;
        if (first.consumedAction && partner.following()) {
            partner = new CrackersPad(partner.held(), partner.pressed(), true, false);
        }
        second.update(partner, first, distance);
    }

    void poll(int primary, int partner) {
        controls.poll(primary, partner, first.consumedAction, second.consumedAction);
        first.consumedAction = second.consumedAction = false;
    }

    private void tether(int display) {
        targetX = ((first.centreX() + second.centreX()) >> 1) - 160;
        targetY = ((first.centreY() + second.centreY()) >> 1) - 112;
        distance = link.apply(first, second, controls.one.resisting(), controls.two.resisting());
        tetherPhase = (tetherPhase + 1) % 14;
        // During normal play loc_CEF2 uses the free-running display
        // clock, including time on the card. Direct starts have only a
        // stage clock. Preserve their original opening half-step and
        // alternating pose, independently of the ring animation.
        stagger = throughCard ? (display & 1) != 0
                : ticks == 0 || (display & 1) == (stage == CrackersStage.TECHNO_TOWER ? 0 : 1);
        // loc_CEF2 interpolates the tether before either player moves.
        startX = second.x;
        startY = second.y;
        endX = first.x;
        endY = first.y;
    }

    // loc_8BA4 moves both centres by four pixels. Objects, animation
    // and the game clock stay still, but the tether and cameras update.
    void reposition(int primary, int partner, int display) {
        poll(primary, partner);
        int dx = controls.one.horizontal() << 18, dy = controls.one.vertical() << 18;
        first.x += dx;
        first.y += dy;
        second.x += dx;
        second.y += dy;
        tether(display);
        scroll();
    }

    private void scroll() {
        cameraX = foreground.followX(cameraX, targetX);
        cameraY = foreground.followY(cameraY, targetY);
        if (stage == CrackersStage.TECHNO_TOWER) {
            // sub_996A scales the unsigned midpoint but compares the
            // quotient as a signed word. Negative targets clamp left.
            int projected = (short) ((targetX & 0xFFFF) * 19 / 27);
            backX = Math.clamp(projected, background.minX(), background.maxX());
            if ((backX >> 4) >= (background.x() >> 4)) openingColumns = false;
            backY = background.followY(backY, targetY);
        } else {
            // sub_97B4 follows player one vertically and leaves horizontal scroll alone.
            // The product is sign-extended before DIVU. Above Y=128
            // the quotient overflows, leaving a negative word which
            // clamps to the top. An unsigned product jumps to the bottom.
            int product = (short) ((first.centreY() - 128) * 2);
            int y = product < 0 ? product : product / 5;
            int previous = backY >> 4;
            backY = Math.clamp(y, background.minY(), background.maxY());
            // sub_9DFE adds just the newly exposed row, even on the
            // first large change. A jump at entry can show part of the
            // final row of the original view at the top of the screen.
            int current = backY >> 4;
            if (current != previous) {
                int row = current < previous ? current : previous + backRows.length;
                backRows[row & 15] = row;
            }
        }
    }

    int backgroundTileY(int tileY) {
        if (stage == CrackersStage.TECHNO_TOWER) return tileY;
        return backRows[(tileY >> 1) & 15] * 2 + (tileY & 1);
    }

    void finishUpdate(int display) {
        displayTick = display;
        scroll();
        objects.update(this);
        first.markVisibleArea(cameraX, cameraY);
        second.markVisibleArea(cameraX, cameraY);
        // Keep the pair moving through blank blocks and off-screen
        // jumps while the centre still addresses a decoded map table.
        if (outsideMap(first) || outsideMap(second)) {
            result = Result.OUTSIDE_MAP;
            return;
        }
        // loc_EBE0 checks the tower goal before incrementing the timer.
        boolean tower = stage == CrackersStage.TECHNO_TOWER;
        if (tower && ((first.centreY() & 0xFFFF) < 0x8F || (second.centreY() & 0xFFFF) < 0x8F)) {
            result = Result.SUMMIT;
        } else if (ticks >= (tower ? 0x2D00 : 0xF00)) {
            result = Result.TIME_UP;
        } else {
            ticks++;
        }
    }

    private boolean outsideMap(CrackersPlayer p) {
        var map = layers.foreground();
        int x = p.centreX(), y = p.centreY();
        boolean outside = x + CrackersPlayer.HALF_WIDTH < 0 || x - CrackersPlayer.HALF_WIDTH >= map.stride() * 128
                || y + p.radiusY < 0 || y - p.radiusY >= map.rows() * 128;
        return outside && !layers.coversTerrain(x, y);
    }
}
