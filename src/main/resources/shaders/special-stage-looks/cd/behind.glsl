// What all backdrops need to put themselves together. Needs modern/light.glsl.
// SHEET is how many columns and lines the sheet has, and STRIP0, STRIP1 and so on are the strips in it: the first of the disc's lines
// and the last, where line 0 would be, and how many dots share the texels of one.
// SINGLE is a thing with a texture of its own: its first line and its last, and how many columns.
#ifndef MOVED
#define MOVED 8
#endif
#ifndef SHEET
// The Android packaging builds every shader by itself, without the layout that CdSkyPlates gives it.
#define SHEET vec2(1.0)
#define STRIP0 vec4(0.0, 1.0, 0.0, 1.0)
#define STRIP1 STRIP0
#define STRIP2 STRIP0
#define STRIP3 STRIP0
#define STRIP4 STRIP0
#define SINGLE vec3(0.0, 1.0, 1.0)
#endif
uniform sampler2D uSheet;
uniform sampler2D uSingle;
uniform float uMoved[MOVED];   // how far some of the disc's lines have scrolled, in dots
uniform float uTime;       // seconds
uniform float uFine;       // which of the sheet's halved copies has a texel to a pixel
uniform float uPixel;      // lines to a pixel
in vec2 vAt;
out mediump vec4 outColour;

precision mediump float;

// Its light is multiplied by how much it hides.
vec4 strip(highp vec4 its, highp float moved)
{
    if (vAt.y < its.x) return vec4(0.0);
    highp vec2 at = vec2((vAt.x - moved) / its.w, its.z + min(vAt.y, its.y) / its.w) / SHEET;
    vec4 c = textureLod(uSheet, at, uFine - log2(its.w));
    return vec4(lin(c.rgb), c.a);
}

#ifdef SINGLE
// At a line, and so many columns to the right of its middle. Drawn so many times smaller.
vec4 single(highp vec2 at, highp float smaller)
{
    if (abs(at.x) > SINGLE.z * 0.5 || at.y < SINGLE.x) return vec4(0.0);
    vec4 c = textureLod(uSingle, vec2(at.x / SINGLE.z + 0.5, (at.y - SINGLE.x) / (SINGLE.y - SINGLE.x)), uFine + log2(smaller));
    return vec4(lin(c.rgb), c.a);
}
#endif

vec3 over(vec4 top, vec3 below) { return top.rgb + below * (1.0 - top.a); }

precision highp float;
