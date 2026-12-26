// Derived from Doom: Copyright (C) 1993-1996 Id Software, Inc.; Copyright (C) 2005-2014 Simon Howard.
// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.api;

/** Texture and flat numbers. Implemented by {@code render} (r_data.c). */
public interface Materials {
    /** R_TextureNumForName; "-" is 0 (no texture). Throws for an unknown name. */
    int texture(String name);
    /** R_CheckTextureNumForName: -1 when absent. */
    int checkTexture(String name);
    /** Height in fixed point. */
    int textureHeight(int texture);
    int textureCount();
    /** R_FlatNumForName: position counted from F_START, not a lump number. */
    int flat(String name);
    int flatCount();
    /** What to draw for each texture and flat; the simulation's animations write here. */
    int[] textureTranslation();
    int[] flatTranslation();
    /** F_SKY1's flat number. */
    int skyFlat();
    /** Forgets every cached picture, sprite size and light table after {@link willitrun.core.Wad#skin}. */
    default void reload() { }
}
