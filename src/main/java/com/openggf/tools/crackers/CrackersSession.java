package com.openggf.tools.crackers;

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
    private final int[] history = new int[16];
    private int lastFirst, lastSecond;
    int ticks, distance, cameraX, cameraY, backX, backY;
    int startX, startY, endX, endY;
    boolean openingColumns;

    CrackersSession(LinkedCartridge image, CrackersStage stage, boolean following) throws IOException {
        if (image.revision() != LinkedCartridge.Revision.CRACKERS) {
            throw new IOException("The playable preview requires the April Sonic Crackers prototype");
        }
        this.image = image;
        this.stage = stage;
        this.following = following;
        var rom = image.rom();
        layers = stage.read(rom);
        foreground = stage.view(rom, false);
        background = stage.view(rom, true);
        var terrain = new CrackersTerrain(layers.foreground(), image.profiles());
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
        second.markVisibleArea(cameraX, cameraY);
    }

    int primary() { return lastFirst; }
    int secondary() { return lastSecond; }

    boolean finished() {
        return result != Result.PLAYING;
    }

    // loc_89E0 samples the pads, computes the tether, updates player one
    // then player two, and finally scrolls towards the pre-motion midpoint.
    void step(int primary, int partner) {
        if (finished()) return;
        var one = CrackersPad.sample(primary, first.consumedAction ? lastFirst & 15 : lastFirst, false, false);
        int slot = ticks & 15;
        var two = CrackersPad.sample(following ? history[slot] : partner,
                second.consumedAction ? lastSecond & 15 : lastSecond, following, one.action());
        history[slot] = lastFirst = one.held();
        lastSecond = two.held();
        int targetX = ((first.centreX() + second.centreX()) >> 1) - 160;
        int targetY = ((first.centreY() + second.centreY()) >> 1) - 112;
        distance = link.apply(first, second, one.resisting(), two.resisting());
        // loc_CEF2 interpolates the tether before either player moves.
        startX = second.x;
        startY = second.y;
        endX = first.x;
        endY = first.y;
        first.update(one, second, distance);
        second.update(two, first, distance);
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
            int y = ((first.centreY() - 128) * 2 & 0xFFFF) / 5;
            backY = Math.clamp(y, background.minY(), background.maxY());
        }
        objects.update(this);
        second.markVisibleArea(cameraX, cameraY);
        // Sensors can still see an adjacent row near the edge. Stop when
        // a whole player leaves the stage instead of following it into
        // unrelated data beyond the decoded foreground.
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
        return p.centreX() + CrackersPlayer.HALF_WIDTH < 0
                || p.centreX() - CrackersPlayer.HALF_WIDTH >= map.stride() * 128
                || p.centreY() + p.radiusY < 0 || p.centreY() - p.radiusY >= map.rows() * 128;
    }
}
