// What every part of the scene agrees on: units, colours, light, the metal and the sky.
#include "halfpipe/track.glsl"
#include "modern/light.glsl"
const float UNITS = 1.462;                                   // a usual picture, in pipe radii
const float ARCH_WIDE = 0.95, ARCH_HIGH = 0.88, BALL = 0.135;

uniform vec3 uPipe0, uPipe1, uPipe2, uStripe0, uStripe1, uStripe2, uYellow;
uniform float uTime;
uniform sampler2D uSkyRamp;  // the ROM's sky from top to bottom, without its steps
uniform float uNow, uEnd;    // the camera's place and the end of the track
uniform float uLast;         // 1 while the last stretch of the track is drawn, over the sky
uniform vec2 uWave;          // the checkpoint's light: its place, its strength

// Lamplight falling on the pipe: brightest under an arch, never dark between two. away: from either, in pipe radii.
float lamplightAt(vec2 away)
{
    vec2 light = 1.0 / (1.0 + away * away / (1.35 * 1.35));
    return dot(light, light);
}

float lamplight(float s)
{
    vec4 hoops = hoopsAround(s);
    return lamplightAt((s - hoops.xy) * hoops.zw);
}

// 1 beside a rail.
float raillight(float s)
{
    vec2 rail = railBeside(s);
    return smoothstep(rail.x - 0.10, rail.x + 0.12, s) * (1.0 - smoothstep(rail.y - 0.12, rail.y + 0.10, s));
}

// Polished metal: a bright sky above, a dark line at the horizon, the pipe's light from below.
// r is the mirror direction with y up.
vec3 metal(vec3 r, vec3 tint, vec3 below)
{
    float sky = smoothstep(0.02, 0.55, r.y) * (1.0 - 0.5 * smoothstep(0.55, 1.0, r.y));
    float floor_ = 1.0 - smoothstep(-0.8, -0.02, r.y);
    return tint * (0.14 + 1.15 * sky) + mix(tint, below, 0.35) * floor_ * 0.7;
}

// Metal wears the stripes' colour, warmed.
vec3 metalTint() { return mix(lin(uStripe0), vec3(1.0, 0.82, 0.45), 0.35); }

// The ROM's sky wraps every 256 lines and its brightest line sits on the horizon.
const float SKY = 256.0, HORIZON = 118.0;

// The colours gather along the horizon and thin out into night, the same way above and below it.
// Far overhead and far below lies the next such band, as the ROM's sky has when it wraps.
vec3 skyLight(float row)
{
    float away = abs(mod(row - HORIZON + SKY * 0.5, SKY) - SKY * 0.5);
    vec3 c = lin(texture(uSkyRamp, vec2((max(HORIZON - away, 0.0) + 0.5) / SKY, 0.5)).rgb);
    c = max(mix(vec3(dot(c, vec3(0.3, 0.5, 0.2))), c, 1.35), 0.0);
    return c * mix(1.0, 0.20, smoothstep(12.0, 124.0, away));
}

// What a polished surface sees of it: one band only, so that reflections stay calm.
vec3 skyGloss(vec3 r) { return skyLight(max(HORIZON - atan(r.y, abs(r.z) + 0.0001) * 321.0, HORIZON - SKY * 0.5)); }

// Far off the track sinks into the deep of its own colour. In alpha goes how much of it glows. Its last stretch comes
// out of the night, so there alpha is how much of it can be seen.
vec4 onTrack(vec3 colour, float glow, float s)
{
    colour = mix(colour, colour * 0.16 + lin(uPipe2) * vec3(0.08, 0.11, 0.18) + vec3(0.002, 0.004, 0.012), smoothstep(6.0, 23.0, s - uNow));
    colour += (lin(uYellow) * 0.35 + 0.15 + colour) * uWave.y * exp(-sq((s - uWave.x) / 1.1));
    float seen = 1.0 - smoothstep(uEnd - 6.0, uEnd, s);
    return uLast > 0.5 ? vec4(shown(colour) * seen, seen) : vec4(shown(colour), glow * (1.0 - smoothstep(uEnd - 20.0, uEnd - 8.0, s)));
}
