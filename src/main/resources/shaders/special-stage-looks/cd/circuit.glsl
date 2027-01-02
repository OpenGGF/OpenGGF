// Light on the circuit. World coordinates are the disc's map X and Y, then height.
#include "modern/light.glsl"
#include "modern/round.glsl"
uniform vec3 uEye;
uniform float uTime;
uniform mediump vec3 uStone, uShade, uYellow, uAmber, uRed, uLamp;
uniform sampler2D uSurfaces, uDistant, uSkyMirror;
const vec3 SUN = vec3(0.44, -0.50, 0.745);
const float SEA = 9.0, KERB = 3.2;

float reliefAt(float range) { return 1.0 / (1.0 + range * range / (420.0 * 420.0)); }

vec2 turn(vec2 p, int quarter)
{
    if (quarter == 0) return p;
    if (quarter == 1) return vec2(-p.y, p.x);
    if (quarter == 2) return -p;
    return vec2(p.y, -p.x);
}

const vec2 CAST = vec2(0, 0), ROUGH = vec2(1, 0), WAVES = vec2(0, 1), STAIN = vec2(1, 1);
vec2 surfaceUV(vec2 tile, vec2 p)
{
    return tile * 0.5 + (32.0 + 512.0 * fract(p)) / 1152.0;
}

precision mediump float;

vec3 horizon(highp float x) { return lin(textureLod(uSkyMirror, vec2(x, 0.0), 0.0).rgb); }

// The backdrop in polished paint and water, together with the two broad sources
// of light above the course. A rougher surface gathers light from a wider angle.
vec3 overhead(highp vec3 r, float gloss)
{
    float z = max(r.z, 0.0);
    highp float x = dot(r, uRight) / max(0.35, abs(dot(r, uForward)));
    highp vec2 uv = vec2(0.5 + 0.5 * uLens2.x * x, z / max(length(r.xy), 0.15));
    vec3 sky = lin(textureLod(uSkyMirror, uv, 0.0).rgb);
    sky = mix(sky, vec3(dot(sky, vec3(0.3, 0.5, 0.2))), 0.60 - 0.33 * gloss);
    sky = mix(sky + 0.05, vec3(0.40, 0.42, 0.50), smoothstep(0.25, 0.8, z));
    float width = 0.23 - 0.17 * gloss;
    sky += vec3(1.0, 0.97, 0.92) * (0.76 + gloss * 0.65) * smoothstep(0.9 - width, 0.98, dot(r, SUN));
    sky += vec3(0.40, 0.48, 0.55) * smoothstep(0.8 - width, 0.91, dot(r, vec3(-0.68, 0.44, 0.59)));
    return sky;
}

precision highp float;
