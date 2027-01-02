// The night sky: the ROM's colours gathered along the horizon, stars, and its diamonds as cut stones.
#include "halfpipe/scene.glsl"
uniform vec2 uTurned;      // lines the sky has turned to the left, never wrapped, and rolled down the screen
uniform float uRepeat;     // from one great diamond to the next, in lines
uniform float uWhole;      // 0 for the small one behind the glass, which has no use for what is small
uniform mediump vec3 uGem0, uGem1, uGem2, uGem3;
uniform sampler2D uNoise;
in vec3 vRay;
in vec3 vInto;
in vec2 vOff;
flat in vec4 vEnd;
flat in mediump float vThere;
out mediump vec4 outColour;

const float LINE = SKY / 8.0;   // from one row of its diamonds to the next

#include "modern/star.glsl"

mediump vec3 stars(vec2 at, float size, float amount)
{
    vec2 cell = floor(at / size), in_ = at / size - cell;
    float r = hash(cell), q = hash(cell + 71.3), k = hash(cell + 13.7);
    if (r > amount) return vec3(0.0);
    vec2 off = (in_ - vec2(0.2 + 0.6 * q, 0.2 + 0.6 * k)) * size;
    float power = 0.3 + 0.7 * hash(cell + 5.1);
    return starLight(off, power, uTime, r, q, k);
}

precision mediump float;

// A slowly turning eight-sided stone. at is in half-sizes from its middle, y down.
vec4 stone(highp vec2 at, highp float turn, vec3 colour, highp float w)
{
    highp float room = 1.0 - abs(at.y);
    if (room - abs(at.x) < -1.5 * w) return vec4(0.0);
    highp float a = mod(turn, PI * 0.5), sn = sin(a), cs = cos(a), broad = max(sn, cs);
    highp float outline = (broad * room - abs(at.x)) / w * 0.7;
    if (outline <= -1.0) return vec4(0.0);
    highp float q = at.x / max(room, 0.001);
    // Which way the facet here faces: an eighth of a turn to one side of a, or to the other, or three eighths.
    vec2 face = q > sn ? vec2(sn + cs, cs - sn) : q < -cs ? vec2(-sn - cs, sn - cs) : vec2(sn - cs, cs + sn);
    vec3 n = vec3(face.x * 0.72 * 0.70711, at.y < 0.0 ? 0.69 : -0.69, face.y * 0.72 * 0.70711);
    float key = max(dot(n, vec3(-0.45, 0.65, 0.61)), 0.0), low = max(dot(n, vec3(0.2, -0.9, 0.35)), 0.0);
    float glint = max(dot(n, vec3(-0.34964, 0.34964, 0.86911)), 0.0);
    glint *= glint * glint;
    glint *= glint;
    glint *= glint;
    glint *= glint;
    // The far facets show through the near ones, turning the other way.
    float back = step(0.0, at.x * (cs * cs - sn * sn) + (at.y - 0.1) * 0.6) * 0.5 + step(0.0, abs(at.x) * 1.3 - 0.55 * room) * 0.5;
    vec3 c = colour * (0.14 + 0.85 * key + 0.30 * back) + mix(colour, vec3(1.0, 0.8, 0.5), 0.12) * low * 0.45 + glint * 0.7;
    float seam = min(min(abs(q - sn), abs(q + cs)) * room, abs(at.y));
    c += (colour * 0.6 + 0.06) * exp(-seam * seam / (w * w * 1.5 + 0.0003));
    c += colour * 0.7 * exp(-sq(max(outline, 0.0) * w * 1.4 / 0.05));
    return vec4(c, clamp(outline + 0.5, 0.0, 1.0));
}

precision highp float;

void main()
{
    // It hangs round the camera on an upright cylinder, however steep the track is, and so it can roll without end.
    float row = HORIZON - atan(vRay.y, length(vRay.xz)) * 321.0 - uTurned.y;
    vec2 at = vec2(uTurned.x + atan(vRay.x, vRay.z) * 321.0, row);

    float away = fromHorizon(row);
    mediump vec3 colour = skyLight(away);
    mediump float cloud = texture(uNoise, at / vec2(uRepeat * 1.5, SKY * 1.5)).r, wisp = texture(uNoise, at / vec2(uRepeat * 0.75, SKY * 0.75) + 0.37).r;
    colour *= 0.70 + 0.70 * cloud;
    mediump float night = smoothstep(20.0, 125.0, away);
    colour += (lin(uPipe1) * 0.10 + vec3(0.020, 0.006, 0.045)) * smoothstep(0.42, 0.80, cloud * 0.6 + wisp * 0.4) * min(night + 0.2, 1.0);
    if (uWhole > 0.5) colour += (stars(at, 26.0, 0.55) + stars(at + 300.0, 15.0, 0.35) * 0.5) * min(night + 0.35, 1.0);

    // The ROM's great diamond made of diamonds, one to every repeat, tip to tip above and below.
    // The gaps between them are full of smaller stones, far off in the night.
    float w = fwidth(row) + 0.0001, first = floor((row - 2.0) / LINE - 0.5);
    float home = at.x - floor(at.x / uRepeat + 0.5) * uRepeat, wide = uRepeat / 8.0, column = floor(home / wide + 0.5);
    for (float i = 0.0; i < 2.0; i++) {
        float n = first + i, high = abs(mod(n, 8.0) - 3.5);    // 0.5 in the widest lines, 3.5 at the tips
        bool great = abs(column) < 3.6 - high;
        float seed = mod(column, 8.0) * 3.1 + n * 7.7;
        float size = great ? 1.0 : 0.20 + 0.30 * hash(vec2(seed, 3.0));
        mediump vec3 paint = lin(high > 3.0 ? uGem0 : high > 2.0 ? uGem1 : high > 1.0 ? uGem2 : uGem3);
        vec2 middle = vec2(column * wide, 18.0 + n * LINE + sin(uTime * 0.7 + seed) * 1.2);
        mediump vec4 gem = stone((vec2(home, row) - middle) / vec2(wide * 0.5, 17.0) / size, uTime * 0.35 + seed, great ? paint : paint * 0.6, w / 17.0 / size);
        // They let less of the sky through where it is bright, and so keep their colour.
        colour = mix(colour, gem.rgb + colour * 0.25 * night, gem.a * mix(0.96, 0.86, night));
    }
    // Further on than it is drawn, the pipe has turned away. So its far end is a wall with a rim along the top,
    // as in the ROM, and the sky begins above that, with a soft light where the track goes.
    mediump float light = exp2(-dot(vOff, vOff)) * vThere * uWhole;
    colour = mix(colour, vec3(1.0, 0.61, 0.36), light * 0.55) + vec3(0.30, 0.22, 0.10) * light * light * light;
    if (vEnd.w * uWhole > 0.0) {
        vec2 wall = vInto.xy * (vEnd.z / max(vInto.z, 0.001)) - vEnd.xy;
        float pixel = fwidth(wall.y) + 0.0001;
        mediump vec3 turned = lin(uPipe2) * mix(vec3(0.09, 0.12, 0.18), vec3(0.30, 0.34, 0.44), smoothstep(-0.95, 0.0, wall.y)) + vec3(0.002, 0.004, 0.012);
        turned = mix(turned, lin(uStripe1) * 0.65, cover(wall.y + 0.13, pixel));
        colour = mix(colour, turned, cover(min(-wall.y, 1.02 - length(wall)), pixel) * vEnd.w);
    }
    outColour = vec4(shown(colour), 0.0);
}
