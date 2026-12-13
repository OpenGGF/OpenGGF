package com.openggf.game.internal;

import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;

import java.util.List;
import java.util.Objects;

/**
 * ROM-native HUD mapping footprints, before their art is expanded into individual tiles.
 * Numeric VRAM updates (including debug digits) do not change these SAT pieces.
 * The first four frames encode normal, ring warning, timer warning, and both warnings;
 * an optional final pair encodes the bonus-stage normal and ring-warning layouts.
 */
public final class HudSatLayout {
    private final List<SpriteMappingFrame> frames;

    /** Optional hosted M:SS.HH layout. Each digit replaces its cell's mapping except for X. */
    public record RaceTime(Pattern[] patterns, List<SpriteMappingPiece> digits, List<SpriteMappingPiece> cells,
                           int minuteAdvance) {
        public RaceTime {
            digits = List.copyOf(digits);
            cells = List.copyOf(cells);
            if (digits.size() != 10 || cells.size() != 7 || minuteAdvance <= 0) {
                throw new IllegalArgumentException("Invalid race clock mappings");
            }
        }

        public int width(int minuteDigits) {
            var last = cells.getLast();
            return last.xOffset() - cells.getFirst().xOffset() + last.widthTiles() * 8
                    + (minuteDigits - 1) * minuteAdvance;
        }

        public int topOffset() {
            return cells.get(1).yOffset() - cells.getFirst().yOffset();
        }
    }

    private final RaceTime raceTime;

    public RaceTime raceTime() { return raceTime; }

    public HudSatLayout(List<SpriteMappingFrame> frames) {
        this(frames, null);
    }

    public HudSatLayout(List<SpriteMappingFrame> frames, RaceTime raceTime) {
        this.raceTime = raceTime;
        Objects.requireNonNull(frames, "frames");
        if (frames.size() != 4 && frames.size() != 6) {
            throw new IllegalArgumentException("HUD SAT layouts require four normal frames and an optional bonus pair");
        }
        this.frames = frames.stream()
                .map(frame -> new SpriteMappingFrame(List.copyOf(
                        Objects.requireNonNull(frame, "frame").pieces())))
                .toList();
    }

    /** Immutable frames with ROM piece order, offsets, dimensions, tile words and flags preserved. */
    public List<SpriteMappingFrame> frames() {
        return frames;
    }

    public boolean supportsBonusStage() {
        return frames.size() == 6;
    }

    /**
     * Selects an already-decoded native footprint. Warning eligibility and blink phase belong
     * to the caller; this value has no clocks or gameplay state. A bonus layout has no timer.
     */
    public SpriteMappingFrame frame(boolean timerFlash, boolean ringFlash, boolean bonusStage) {
        if (bonusStage && supportsBonusStage()) {
            return frames.get(ringFlash ? 5 : 4);
        }
        return frames.get((timerFlash ? 2 : 0) | (ringFlash ? 1 : 0));
    }
}
