package com.openggf.game.titlecard;

import com.openggf.game.GameServices;
import com.openggf.game.internal.NativeLetteringSource;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsManager;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * What a creator's act changes on its game's title card: the name, and an act number that the ROM has no digits for.
 * Everything else, the timing included, is the ROM's card. The artwork follows from the act alone, so a rewind needs
 * no copy of it.
 */
public final class OwnTitleCard {
    /**
     * @param digits the highest act number that the ROM's card can show
     */
    public record Look(OwnTitleArt.Style name, OwnTitleArt.Style number, int digits) { }

    private final Look look;
    private final NativeLetteringSource source;
    private OwnTitleArt.Letters letters;
    private boolean known, cached;
    private int zone, act;
    private OwnActTitle title;
    private OwnTitleArt name, number;

    public OwnTitleCard(Look look, NativeLetteringSource source) {
        this.look = look;
        this.source = source;
    }

    /** A new card begins, perhaps for another registry with the same zone numbers. */
    public void begin() { known = false; }

    /** Another game may be next, with other letters. */
    public void reset() {
        known = false;
        letters = null;
    }

    /** The card's other tiles are about to be uploaded again, so these must be as well. */
    public void reload() { cached = false; }

    /** Returns null for an act of the game itself, whose card is the ROM's alone. */
    public OwnTitleCard of(int zone, int act) {
        if (!known || zone != this.zone || act != this.act) {
            var session = SessionManager.getCurrentWorldSession();
            title = session == null ? null : OwnActTitle.of(session.getGameModule().getZoneRegistry(), zone, act);
            name = title == null ? null : OwnTitleArt.of(title.name(), look.name(), letters());
            number = title == null || title.number() <= look.digits() ? null
                    : OwnTitleArt.of(Integer.toString(title.number()), look.number(), OwnTitleArt.Letters.NONE);
            this.zone = zone;
            this.act = act;
            known = true;
            cached = false;
        }
        return title == null ? null : this;
    }

    private OwnTitleArt.Letters letters() {
        if (letters == null) {
            var roms = GameServices.rom();
            if (!roms.isRomAvailable()) return OwnTitleArt.Letters.NONE;
            try {
                letters = new OwnTitleArt.Letters(source.glyphs(roms.getRom(), NativeLetteringSource.Face.TITLE_CARD), source);
            } catch (IOException unreadable) {
                throw new UncheckedIOException("Cannot read the letters of the title card", unreadable);
            }
        }
        return letters;
    }

    /** The act's number, or 0 if the card shows none. */
    public int number() { return title.number(); }

    /** Pixels that the name takes from side to side. */
    public int width() { return name.width(); }

    public void cache(GraphicsManager graphics, int firstPattern) {
        if (cached) return;
        graphics.beginPatternAtlasBatch();
        try {
            name.cache(graphics, firstPattern);
            if (number != null) number.cache(graphics, firstPattern + name.tileCount());
        } finally {
            graphics.endPatternAtlasBatch();
        }
        cached = true;
    }

    /** Draws the name where the card's mapping of a zone name has its origin and the top of its letters. */
    public void drawName(GraphicsManager graphics, int firstPattern, int originX, int top) {
        name.draw(graphics, firstPattern, originX, top);
    }

    /** Draws the number around a middle. Returns false if the ROM has its digit, which the card then draws. */
    public boolean drawNumber(GraphicsManager graphics, int firstPattern, int middle, int top) {
        if (number == null) return false;
        number.draw(graphics, firstPattern + name.tileCount(), middle, top);
        return true;
    }
}
