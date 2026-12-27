package com.openggf.game.modzone;

import com.openggf.game.internal.ScrollDrivenArt;
import com.openggf.level.Level;
import com.openggf.level.scroll.BgTilemapUpdateMode;
import com.openggf.level.scroll.ZoneScrollHandler;

import java.util.Objects;

/** Pins the selected stock act while retaining every scroll output and its logical rewind state. */
final class SourceActScrollHandler implements ZoneScrollHandler, ScrollDrivenArt {
    private final StockModLevelSettingsProvider.StockScroll source;
    private final ZoneScrollHandler delegate;
    private final int sourceAct;
    private final ScrollDrivenArt art;

    SourceActScrollHandler(StockModLevelSettingsProvider.StockScroll source, int sourceAct, ScrollDrivenArt art) {
        this.source = Objects.requireNonNull(source, "source");
        this.delegate = Objects.requireNonNull(source.handler(), "handler");
        this.sourceAct = sourceAct;
        this.art = Objects.requireNonNull(art, "art");
    }

    @Override public void init(int act, int cameraX, int cameraY) {
        source.start().at(cameraX, cameraY);
        delegate.init(sourceAct, cameraX, cameraY);
    }
    @Override public void update(int[] words, int cameraX, int cameraY, int frame, int act) {
        source.frame().at(cameraX, cameraY);
        delegate.update(words, cameraX, cameraY, frame, sourceAct);
    }
    @Override public void redraw(Level level, int cameraX) { art.redraw(level, cameraX); }
    @Override public BgTilemapUpdateMode getBgTilemapUpdateMode() { return delegate.getBgTilemapUpdateMode(); }
    @Override public short getVscrollFactorBG() { return delegate.getVscrollFactorBG(); }
    @Override public short getVscrollFactorFG() { return delegate.getVscrollFactorFG(); }
    @Override public short[] getPerLineVScrollBG() { return delegate.getPerLineVScrollBG(); }
    @Override public short[] getPerColumnVScrollBG() { return delegate.getPerColumnVScrollBG(); }
    @Override public short[] getPerColumnVScrollFG() { return delegate.getPerColumnVScrollFG(); }
    @Override public int getMinScrollOffset() { return delegate.getMinScrollOffset(); }
    @Override public int getMaxScrollOffset() { return delegate.getMaxScrollOffset(); }
    @Override public int getBgCameraX() { return delegate.getBgCameraX(); }
    @Override public int getBgPeriodWidth() { return delegate.getBgPeriodWidth(); }
    @Override public int getShakeOffsetX() { return delegate.getShakeOffsetX(); }
    @Override public int getShakeOffsetY() { return delegate.getShakeOffsetY(); }
    @Override public Object captureRewindState() { return delegate.captureRewindState(); }
    @Override public void restoreRewindState(Object state) { delegate.restoreRewindState(state); }
}
