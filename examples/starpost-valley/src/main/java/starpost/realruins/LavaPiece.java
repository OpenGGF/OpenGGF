package starpost.realruins;

/**
 * A rectangle of Marble Zone lava cells that show one stretch of the same animated art: the
 * magma (32x32) or the surface (32x16), whose top-left repeats at {@code (ox, oy)} modulo the
 * art's size, flipped as the stock tiles are.
 */
public record LavaPiece(int x, int y, int w, int h, boolean surface, int ox, int oy, boolean flipX, boolean flipY) {
    boolean sameArt(LavaPiece other) {
        return surface==other.surface && ox==other.ox && oy==other.oy && flipX==other.flipX && flipY==other.flipY;
    }
}
