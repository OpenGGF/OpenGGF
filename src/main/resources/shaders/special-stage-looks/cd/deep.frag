// Stage 3. On the sea bed: the light comes down from the surface, ridges stand in the haze, and bubbles rise from a base.
#include "modern/light.glsl"
#include "cd/behind.glsl"
uniform sampler2D uSingle; // light that waves gather, as modern/ripples.frag paints it
uniform sampler2D uMap;    // the strings of bubbles: for every eight columns the middle of the nearest one, its top, its foot, and 1
uniform vec3 uEye;         // where Sonic is on the map, and how high the camera stands
uniform vec2 uAngle;       // sine and cosine of its turn

// The surface from below, so many lines above the horizon. It lies as flat as the sea and turns with us.
mediump vec3 surface(mediump vec3 c, float up)
{
    float scale = uEye.z * 2.2 / up;
    vec2 side = uAngle.yx, ahead = vec2(uAngle.x, -uAngle.y), p = (uEye.xy + side * (128.5 - vAt.x) * scale + ahead * 128.0 * scale) / 1024.0;
    float fine = log2(scale * uPixel * 0.25);
    mediump vec3 one = textureLod(uSingle, p * 3.0 + uTime * vec2(0.020, 0.012), fine + 1.6).rgb, two = textureLod(uSingle, p.yx * 5.0 - uTime * vec2(0.014, 0.022), fine + 2.3).rgb;
    // It is brightest right above us. Farther away it mirrors the deep.
    mediump float near = smoothstep(93.0, 130.0, up), light = near * (0.42 + 0.8 * (one.b + two.b - 1.0) + 0.9 * one.r * two.b + 0.9 * two.g * one.b + 1.2 * one.r * two.g);
    c = mix(c, vec3(0.010, 0.170, 1.0), smoothstep(0.02, 0.35, light));
    c = mix(c, vec3(0.090, 0.420, 1.0), smoothstep(0.30, 0.65, light));
    c = mix(c, vec3(0.220, 0.850, 1.0), smoothstep(0.60, 1.0, light));
    return mix(c, vec3(0.90, 1.0, 1.0), smoothstep(0.95, 1.6, light));
}

// Small balls of air. Each has a bright rim and a light spot.
mediump vec4 bubble(vec2 at)
{
    vec4 string_ = texelFetch(uMap, ivec2(int(floor(at.x / 8.0)) & 63, 0), 0);
    if (string_.w == 0.0 || at.y < string_.y || at.y > string_.z) return vec4(0.0);
    const float APART = 3.6;
    float rise = at.y + uTime * 14.0, row = floor(rise / APART);
    vec2 seed = vec2(mod(row, 97.0), string_.x);
    float size = hash(seed + 7.3), r = 0.16 + 0.44 * size * size;
    float aside = (hash(seed) - 0.5) * 6.0 * r / (r + 0.1) + 0.5 * sin(uTime * 3.0 + row * 2.1);
    vec2 q = vec2(mod(at.x - string_.x - aside + 256.0, 512.0) - 256.0, rise - (row + 0.2 + 0.6 * hash(seed + 3.1)) * APART) / r;
    mediump float far = length(q), there = cover((1.0 - far) * r, uPixel) * smoothstep(string_.y, string_.y + 14.0, at.y);
    mediump float light = 0.25 + 0.75 * far * far + 1.5 * (1.0 - smoothstep(0.1, 0.55, length(q + vec2(0.35, 0.4))));
    return vec4(vec3(0.30, 0.72, 1.0) * light, 1.0) * there * 0.85;
}

void main()
{
    float y = vAt.y;
    mediump vec3 c = mix(vec3(0.002, 0.075, 0.98), vec3(0.0, 0.022, 0.62), smoothstep(25.0, 95.0, y));
    if (y < 36.0) c = surface(c, 128.0 - y);
    // Each ridge ends where the next one hides it.
    c = y < 71.0 ? over(strip(STRIP0, uMoved[0]), c) : vec3(0.0, 0.016, 0.50);
    // Light falls through the water in long slanting rays.
    float lean = (vAt.x - uMoved[0]) / 512.0 + (y - 20.0) * 0.0012;
    mediump float ray = textureLod(uSingle, vec2(lean * 2.0, 0.3 + uTime * 0.011), 3.5).b * textureLod(uSingle, vec2(lean * 5.0, 0.7 - uTime * 0.017), 3.0).b;
    c += vec3(0.010, 0.120, 0.55) * smoothstep(0.24, 0.50, ray) * smoothstep(4.0, 26.0, y) * (1.0 - smoothstep(30.0, 104.0, y));
    if (y > 69.0) c = over(strip(STRIP1, uMoved[1]), c);
    mediump float haze = smoothstep(99.0, 115.0, y);
    if (y > 78.0 && y < 113.0) c = over(strip(STRIP2, uMoved[2]), c);
    c = mix(c, vec3(0.0, 0.055, 0.90), haze);
    if (y > 24.0 && y < 120.0) c = over(bubble(vec2(vAt.x - uMoved[3], y)), c);
    mediump vec4 base = strip(STRIP3, uMoved[3]);
    c = over(vec4(base.rgb + vec3(0.0, 0.012, 0.16) * base.a * haze * 0.8, base.a), c);
    if (y > 109.0) c = over(strip(STRIP4, uMoved[4]), c);
    // Lamps and what is bright inside the domes shine.
    mediump float warm = smoothstep(0.30, 0.90, c.r - 0.8 * c.g), pale = smoothstep(0.55, 1.0, min(c.r, c.g));
    outColour = vec4(shown(c), max(0.9 * warm, 0.35 * pale * step(36.0, y)) + 0.3 * smoothstep(0.5, 1.2, c.g) * step(y, 36.0));
}
