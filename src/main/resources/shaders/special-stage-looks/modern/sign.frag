// Counters, messages, flags, the winged ring and the hand. Their lines come as distances from Drawings.java, in units
// of the drawing, so every edge is one pixel of the screen wide at any size. Light falls from above, however they are turned.
#include "common/fade.glsl"
uniform sampler2D uDrawings;
uniform int uInk;            // 1 while the dark outlines and shadows are drawn, 0 for what lies on them
uniform float uTime;
in vec2 vSheet;
in vec2 vUnit;
flat in ivec2 vKind;         // 0 writing, 1 a flag, 2 a wing or, with 1 as its own number, the ring, 3 the hand
flat in float vSeen;
flat in vec4 vPaint, vShade; // colour and outline; second colour and a number of its own
flat in vec2 vDown;          // where right and down on the screen lie in the drawing
out vec4 outColour;

const float REACH = 4.0, PER_UNIT = 5.0, PI = 3.14159265;
const vec3 INK = vec3(0.016, 0.020, 0.050);

float pixel;                 // of the screen, in units

// How far inside each layer's line the drawing is at a place some units from here.
vec4 inside(vec2 away) { return (texture(uDrawings, vSheet + away * PER_UNIT / vec2(textureSize(uDrawings, 0))) - 0.5) * 2.0 * REACH; }
float cover(float d) { return clamp(d / pixel + 0.5, 0.0, 1.0); }
float sq(float x) { return x * x; }

// The outline around a shape, and the shadow it throws a little way down. below: the same distance, seen from there.
vec4 ink(float d, float below)
{
    float line = cover(d + vPaint.a), shadow = 0.42 * smoothstep(-vPaint.a - 1.5, -vPaint.a + 0.9, below);
    return vec4(INK * line, line + shadow * (1.0 - line));
}

vec4 writing()
{
    float d = inside(vec2(0.0)).r;
    if (uInk == 1) return ink(d, inside(vec2(0.0, -1.5)).r);
    vec3 c = mix(vPaint.rgb, vShade.rgb, smoothstep(0.30, 1.05, vUnit.y / vShade.a));
    // Its edges are rounded off: the upper ones catch the light.
    float up = inside(vec2(0.0, 0.5)).r - inside(vec2(0.0, -0.5)).r, near = 1.0 - smoothstep(0.30, 1.15, d);
    c = mix(c, vec3(1.0), 0.50 * near * max(up, 0.0)) * (1.0 - 0.24 * near * max(-up, 0.0));
    return vec4(c, 1.0) * cover(d);
}

vec4 flag()
{
    // The pole runs from FOOT to HEAD. The cloth hangs on its upper part and flies outwards.
    const vec2 FOOT = vec2(-20.5, 15.5), HEAD = vec2(-13.0, -9.8), TOP = vec2(-13.4, -8.4), OUT = vec2(32.4, -6.1), DOWN = vec2(-4.56, 15.34);
    vec2 rod = HEAD - FOOT, from = vUnit - FOOT;
    float along = clamp(dot(from, rod) / dot(rod, rod), 0.0, 1.0);
    vec2 off = from - rod * along;
    float side = off.x * rod.y - off.y * rod.x, pole = 0.95 - length(off);
    vec2 p = vUnit - TOP;
    float all = OUT.x * DOWN.y - OUT.y * DOWN.x;
    float u = (p.x * DOWN.y - p.y * DOWN.x) / all, beat = u * 6.6 - uTime * 7.0;
    float v = (OUT.x * p.y - OUT.y * p.x) / all + 0.075 * sin(beat) * smoothstep(0.0, 0.5, u);
    float cloth = min(min(v, 1.0 - v) * 15.8, min(u, 1.0 - u + 0.012 * sin(v * 5.0 - uTime * 7.0)) * 32.0);
    if (uInk == 1) return ink(max(cloth, pole), max(cloth, pole) - 0.6);
    vec2 square = vec2(u * 5.0, v * 4.0), width = pixel * vec2(5.0 / 32.0, 4.0 / 15.8);
    vec2 odd = clamp(sin(PI * square) / (PI * width) + 0.5, 0.0, 1.0);
    vec3 c = mix(vShade.rgb, vPaint.rgb, odd.x * odd.y + (1.0 - odd.x) * (1.0 - odd.y));
    // Folds: the cloth turns to the light and away from it.
    float fold = cos(beat + 0.5) * smoothstep(0.0, 0.4, u);
    c = c * (0.86 + 0.15 * fold) + 0.05 * max(fold, 0.0) * vec3(0.8, 0.9, 1.0);
    vec4 all_ = vec4(c, 1.0) * cover(cloth);
    float round_ = clamp(side / length(rod) / 0.95 * -1.0, -1.0, 1.0);
    vec3 metal = mix(vec3(0.34, 0.37, 0.45), vec3(0.96, 0.97, 1.0), exp(-sq((round_ + 0.25) / 0.42)));
    float there = cover(pole);
    return vec4(mix(all_.rgb, metal, there), max(all_.a, there));
}

vec4 wing()
{
    vec4 d = inside(vec2(0.0));
    if (uInk == 1) return ink(d.r, inside(vec2(0.0, -1.6)).r);
    vec3 pale = mix(vPaint.rgb, vec3(1.0), 0.52);
    vec3 c = mix(mix(vPaint.rgb, pale, 0.22), mix(vPaint.rgb, vShade.rgb, 0.45), smoothstep(-20.0, 16.0, vUnit.y));
    // Each feather lies on the next: a line where it ends, and its shadow below that.
    c = mix(c, vShade.rgb * 0.85, 0.55 * smoothstep(-1.6, 1.0, inside(vec2(0.0, -1.3)).g));
    c = mix(c, vShade.rgb * 0.60, cover(d.g));
    c = mix(c, pale, 0.75 * smoothstep(-0.5, 0.5, d.b));
    c = mix(vShade.rgb * 0.80, c, smoothstep(0.55 - pixel, 0.95 + pixel, d.r));
    return vec4(c, 1.0) * cover(d.r);
}

vec4 ring()
{
    float r = length(vUnit), outer = 23.0 - r;
    if (uInk == 1) return ink(outer, 23.0 - length(vUnit - vec2(0.0, 1.6)));
    vec3 pale = mix(vPaint.rgb, vec3(1.0), 0.52);
    // A pane of pale glass, and the band around it, round like a tube.
    vec3 pane = mix(mix(pale, vec3(1.0), 0.30), mix(pale, vPaint.rgb, 0.18), smoothstep(-17.0, 17.0, vUnit.y));
    pane = mix(pane, vec3(1.0), 0.35 * (1.0 - smoothstep(-0.3, 0.3, vUnit.y + 0.55 * vUnit.x + 4.0)) * (1.0 - smoothstep(16.4, 17.6, r)));
    pane *= 1.0 - 0.32 * smoothstep(14.5, 18.4, length(vUnit - vec2(0.0, 1.4)));
    float across = (r - 20.6) / 2.4, lit = across * -vUnit.y / max(r, 0.001);
    vec3 band = mix(vPaint.rgb, vShade.rgb, smoothstep(0.35, 1.0, abs(across)) * 0.85);
    band = mix(band, mix(vPaint.rgb, pale, 0.8), exp(-sq((lit - 0.42) / 0.26)) * 0.95);
    return vec4(mix(pane, band, cover(r - 18.2)), 1.0) * cover(outer);
}

vec4 hand()
{
    vec4 d = inside(vec2(0.0));
    if (uInk == 1) {
        vec4 below = inside(vec2(0.0, -1.7) * vDown);
        return ink(max(d.r, d.b), max(below.r, below.b));
    }
    vec3 red = mix(vShade.rgb, vPaint.rgb, smoothstep(0.2, 1.6, inside(vec2(1.0, 1.2) * vDown).b));
    red = mix(red, mix(vPaint.rgb, vec3(1.0), 0.45), 0.8 * (1.0 - smoothstep(0.4, 1.5, inside(vec2(-0.9, -0.9) * vDown).b)) * smoothstep(0.5, 1.2, d.b));
    vec4 cuff = vec4(red, 1.0) * cover(d.b);
    // White leather: blue-grey where it turns from the light, on the underside of every finger and in the palm.
    float turned = 1.0 - smoothstep(-0.6, 3.2, inside(vec2(1.3, 2.4) * vDown).r);
    float under = smoothstep(-2.4, 0.5, inside(vec2(0.0, 1.9) * vDown).g);
    float palm = smoothstep(-2.6, 0.6, inside(vec2(0.0, 0.9) * vDown).a);
    vec3 c = mix(vec3(1.0), vec3(0.62, 0.67, 0.80), max(max(turned * 0.95, under * 0.70), palm * 0.55));
    c = mix(c, vec3(0.24, 0.27, 0.38), cover(d.g) * 0.92);
    c = mix(c, vec3(0.45, 0.50, 0.63), cover(d.a) * 0.75);
    float glove = cover(d.r), rim = cover(d.r + 0.9);
    vec4 all = vec4(mix(mix(cuff.rgb, INK * cuff.a, rim), c, glove), max(cuff.a, glove));
    // The winged ring has covered most of its outline.
    return all + vec4(INK, 1.0) * cover(max(d.r, d.b) + vPaint.a) * (1.0 - all.a);
}

void main()
{
    pixel = 0.5 * (length(dFdx(vUnit)) + length(dFdy(vUnit)));
    vec4 c = vKind.x == 0 ? writing() : vKind.x == 1 ? flag() : vKind.x == 3 ? hand() : vShade.a > 0.5 ? ring() : wing();
    vec3 plain = c.rgb / max(c.a, 0.0001);
    outColour = vec4(romFade(clamp(plain, 0.0, 1.0)), 1.0) * c.a * vSeen;
}
