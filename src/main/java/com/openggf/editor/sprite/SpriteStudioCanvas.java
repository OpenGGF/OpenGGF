package com.openggf.editor.sprite;

import com.openggf.editor.sprite.SpriteStudioSession.Area;
import com.openggf.editor.sprite.SpriteStudioSession.Tool;

/** Something the studio's canvas and tools can draw on: a frame of a sprite or a stretch of ground. */
public interface SpriteStudioCanvas {
    int width();
    int height();
    Tool tool();
    void tool(Tool value);
    int brush();
    void brush(int size);
    /** Whether rectangles and ellipses are solid. */
    boolean filled();
    void filled(boolean value);
    /** Whether a button is down and the edit under way is not finished yet. */
    boolean stroking();
    /** Starts a stroke. {@code secondary} is the right button and {@code shift} the key. */
    void press(int x, int y, boolean secondary, boolean shift);
    void drag(int x, int y, boolean secondary, boolean shift);
    /** Finishes the stroke as one undo step. */
    void release();
    /** Drops the stroke while its button is still held, even one such as a fill that was finished at once. */
    void cancel();
    /** Takes what is under a pixel in hand. */
    void pick(int x, int y);

    /** The marked area, or that of the piece in hand; null when there is neither. */
    Area carriedArea();
    /** Whether a cut out or pasted piece hangs above the picture. */
    boolean floating();
    /** Puts a piece in hand down and marks nothing any more. */
    void deselect();
    /** Copies what is marked for pasting here or on another canvas; false when there was nothing to copy. */
    boolean copy();
    boolean cut();
    /** Clears what is marked. */
    void erase();
    /** Moves what is marked. */
    void nudge(int dx, int dy);
}
