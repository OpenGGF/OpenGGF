// Stage 6. One field of colour flows over the whole sky, and a castle stands before it.
#define MOVED 65
#include "modern/light.glsl"
#include "cd/behind.glsl"
uniform sampler2D uMap;    // how many colours lie between a place and the first one, and how steep that is to the right and down

// The sway of a line, and how much further the next one has gone. Every second line has its number, and a smooth curve runs along them.
vec2 sway(float y)
{
    float u = y * 0.5 - 0.25, i = floor(u), f = u - i, g = 1.0 - f;
    vec4 c, here_ = vec4(g * g * g, (3.0 * f - 6.0) * f * f + 4.0, (3.0 * g - 6.0) * g * g + 4.0, f * f * f) / 6.0;
    for (int k = 0; k < 4; k++) c[k] = uMoved[1 + (int(i) + k + 63 & 63)];
    return vec2(dot(c, here_), dot(c, vec4(-g * g, (3.0 * f - 4.0) * f, (4.0 - 3.0 * g) * g, f * f)) * 0.25);
}

precision mediump float;

// The disc's thirteen colours close to a ring. Red, green and blue each come once and go again.
vec3 ring(highp float at)
{
    highp vec3 turn = (at - vec3(4.0, 8.9, 12.5)) * (2.0 * PI / 13.0);
    vec3 c = max(vec3(1.03, 0.41, 0.57) + vec3(0.77, 0.76, 0.63) * cos(turn), 0.0);
    c = min(c, 0.8) + 0.2 * (1.0 - exp(-max(c - 0.8, 0.0) * 5.0));
    return c * c;
}

precision highp float;

void main()
{
    vec2 swayed = sway(vAt.y);
    vec3 its = textureLod(uMap, vec2((vAt.x - swayed.x) / 256.0, vAt.y / 128.0), 0.0).rgb;
    // Where its colours lie closer together than half a line, or than the picture has room for, they run into one.
    vec2 steep = vec2(its.y, its.z - its.y * swayed.y);
    mediump float fine = smoothstep(1.2, 5.5, length(steep) * max(uPixel, 0.45));
    mediump vec3 c = mix(ring(mod(its.x + uTime * 20.0 + 5.5, 13.0)), vec3(0.60, 0.36, 0.40), fine);
    // It lies in folds, as silk does.
    steep *= vec2(2.2, 1.3);
    steep /= sqrt(1.0 + 0.4 * dot(steep, steep));
    mediump vec3 n = normalize(vec3(-steep, 1.0));
    mediump float light = max(dot(n, vec3(0.45, -0.62, 0.64)), 0.0), gleam = sq(sq(sq(max(dot(n, vec3(0.25, -0.34, 0.905)), 0.0))));
    light = mix(light, 0.5, fine);
    c = c * (0.66 + 0.52 * light) + 0.13 * sq(gleam) * (1.0 - fine);
    // Towards the horizon it is lost in a bright haze.
    mediump float haze = exp(-(128.0 - vAt.y) / 9.0);
    c = mix(c, vec3(1.0, 0.62, 0.88), 0.40 * haze);
    mediump vec4 front = strip(STRIP0, uMoved[0]);
    outColour = vec4(shown(over(front, c)), 0.0);
}
