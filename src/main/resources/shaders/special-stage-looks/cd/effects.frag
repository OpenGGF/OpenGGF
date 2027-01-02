#include "modern/light.glsl"
uniform sampler2D uSurfaces;
uniform vec3 uBlue, uNavy, uSkin, uShoes;
in vec2 vPart;
flat in vec4 vDetail; // kind, age or turn, depth, seed or intensity
out vec4 outColour;

// The broadest of the four repeating surfaces, also used by the course.
vec3 noiseAt(vec2 p)
{
    return textureLod(uSurfaces, 0.5 + (32.0 + 512.0 * fract(p)) / 1152.0, 0.0).rgb;
}

// An overlapping cluster of clouds. Blend the normals where their lit
// faces join. The flash lights the newest smoke from inside.
vec4 cloud(vec2 p, float age, float seed, bool dust)
{
    float swell = 1.0 - pow(max(0.0, 1.0 - 1.5 * age), 3.0);
    vec3 coarse = noiseAt(p * 0.21 + seed * 0.317 + vec2(0.0, age * 0.05));
    vec3 fine = noiseAt(mat2(0.48, 0.34, -0.34, 0.48) * p - seed * 0.71);
    vec2 q = p + (coarse.rg - 0.5) * 0.19 + (fine.gb - 0.5) * 0.07;
    q.y -= 0.1 * age;
    float fade = smoothstep(0.50, 1.0, age);
    float size = mix(0.16, 0.40, swell) * (1.0 - 0.35 * fade);
    vec2 arm = vec2(cos(seed), sin(seed)) * mix(0.10, 0.53, swell);
    float top = -1.0;
    vec3 face = vec3(0.0);
#ifdef PHONE
    const int COUNT = 6;
#else
    const int COUNT = 10;
#endif
    for (int i = 0; i <= COUNT; i++) {
        float seed2 = hash(vec2(seed, float(i)));
        vec2 off = q - (i == 0 ? vec2(0.0) : arm * (0.75 + 0.35 * seed2));
        float r = size * (i == 0 ? 1.35 : 1.13 - 0.41 * seed2);
        float h = r * r - dot(off, off);
        if (h > 0.0) {
            float d = sqrt(h), z = d + (seed2 - 0.5) * 0.46 * swell;
            face = mix(face, vec3(off, d) / r, smoothstep(-0.12, 0.12, z - top));
            top = max(z, top);
        }
        arm = mat2(-0.73737, 0.67549, -0.67549, -0.73737) * arm;
    }
    float radius = length(p);
    float flash = dust ? 0.0 : exp(-sq(age / 0.085));
    float pulse = flash * (1.0 - smoothstep(0.22, 0.58 + coarse.r * 0.22, radius));
    vec3 c = vec3(0.0);
    float a = 0.0;
    if (top > -1.0) {
        vec3 n = normalize(face + vec3((fine.rb - 0.5) * 0.39, 0.0));
        float light = max(dot(n, vec3(-0.42, 0.68, 0.60)), 0.0);
        vec3 tone = mix(vec3(0.86, 0.86, 0.88), vec3(0.35, 0.36, 0.40), smoothstep(0.35, 0.95, age));
        if (dust) tone = vec3(0.64, 0.52, 0.32);
        c = tone * (light * 0.85 + (0.31 + 0.13 * n.y) * vec3(0.90, 0.95, 1.10));
        c *= mix(0.42, 1.0, smoothstep(-0.10, 0.62, top));
        float fire = dust ? 0.0 : exp(-sq((age - 0.06) / 0.21));
        c += vec3(1.0, 0.18 + 0.48 * fire, 0.07) * fire * 1.9 * (1.0 - n.z) * (1.0 - 0.6 * light);
        float texture_ = coarse.b * 0.32 + fine.r * 0.26 + 0.55 * n.z;
        a = smoothstep(-0.12, 0.10, texture_ - 1.18 * fade) * smoothstep(0.0, 0.32, n.z);
    }
    a *= 1.0 - smoothstep(0.90, 1.0, radius);
    if (dust) a *= 0.82;
    vec3 hot = mix(vec3(1.0, 0.60, 0.10), vec3(1.0, 0.98, 0.86), 1.0 - smoothstep(0.24, 0.64, radius));
    return mix(vec4(shown(c) * a, a), vec4(hot, 1.0), pulse);
}

// A moving surface on the spin axis. Average only its paint through a
// fraction of the turn. The outside line and lighting remain sharp.
vec4 roll(vec2 p, float turn)
{
    p *= 1.09;
    float w = fwidth(p.x) * 1.15, r = length(p);
    float a = cover(1.034 - r, w);
    if (a == 0.0) return vec4(0);
    vec3 n = vec3(p, sqrt(max(1.0 - r * r, 0.0)));
    vec3 blue = lin(uBlue), dark = lin(uNavy), red = lin(uShoes), white = vec3(0.87, 0.89, 0.94);
    float x = abs(n.x), lat = atan(n.y, max(n.z, 0.00001)), side = sqrt(max(1.0 - x*x, 0.0001));
    float aa = 2.0 * w + 0.02;
    vec3 paint = vec3(0.0);
#ifdef PHONE
    const int STEPS = 3;
#else
    const int STEPS = 6;
#endif
    for (int i = 0; i < STEPS; i++) {
        float angle = lat - turn - (PI / 10.0) * ((float(i) + 0.5) / float(STEPS) - 0.5);
        float b = mod(angle + PI, 2.0 * PI) - PI;
        float row = b * (5.0 / PI) - x * x * 1.35 + 0.4;
        float tips = abs(fract(n.x * 2.5 + 0.5 * mod(floor(row), 2.0)) - 0.5) * 2.0;
        float shade = smoothstep(0.34 + 0.42 * tips, 0.93, fract(row)) * (1.0 - smoothstep(0.9, 1.0, fract(row)));
        vec3 c = mix(blue * 1.08, dark * 0.58, 0.91 * shade);
        c += (blue * 0.22 + 0.02) * (1.0 - smoothstep(0.0, 0.16, abs(fract(row) - 0.12)));
        vec2 q = vec2(x - 0.37, b * side);
        float sole = length(max(abs(q) - vec2(0.05, 0.34), 0.0)) - 0.165;
        float glove = length(vec2(x - 0.72, (b + 0.72) * 0.8)) - 0.19;
        float cuff = length(vec2(max(abs(q.x) - 0.06, 0.0), q.y + 0.56)) - 0.10;
        c = mix(c, lin(uSkin), cover(0.32 - length(vec2(x, (b + 0.95) * 0.79)), aa));
        c = mix(c, white, cover(-min(cuff, glove), aa));
        vec3 shoe = red * (0.88 - 0.55 * smoothstep(0.10, 0.19, abs(q.x)));
        shoe = mix(shoe, white, cover(0.05 - abs(q.y - 0.03), aa));
        paint += mix(c, shoe, cover(-sole, aa));
    }
    vec3 light = vec3(0.34, 0.66, 0.67);
    float hot = max(dot(n, normalize(light + vec3(0, 0, 1))), 0.0);
    vec3 c = paint / float(STEPS) * (0.36 + 0.1 * n.y + 0.95 * max(dot(n, light), 0.0));
    c += vec3(0.55, 0.75, 1.0) * 0.30 * pow(1.0 - n.z, 3.0) * smoothstep(-0.2, 0.7, n.y);
    c += 0.48 * pow(hot, 70.0) + 0.10 * pow(hot, 10.0);
    c *= mix(0.72, 1.0, smoothstep(-1.0, 0.1, n.y));
    return vec4(mix(vec3(0.035, 0.045, 0.09), shown(c), cover(1.0 - r, w)), 1.0) * a;
}

vec4 splash(vec2 p, float t, float full)
{
    p = p * vec2(1.0, 0.9) + vec2(0.0, 0.50);
    float a = 0.0;
    vec2 q = p * vec2(1.0, 3.1);
    float foam = noiseAt(q * 0.33).r - 0.5;
    for (int i = 0; i < 3; i++) {
        float age = fract(t / 26.0 + float(i) / 3.0);
        float d = abs(length(q) - mix(0.12, 0.98, age) - foam * 0.10);
        a += (1.0 - a) * cover(0.05 * (1.0 - age) - d, 0.03) * (1.0 - age) * 0.75;
    }
    float rough = noiseAt(vec2(p.x * 0.8 + sign(p.x) * 0.2, p.y * 0.5 - t * 0.028)).g;
    float side = abs(p.x) - max(0.0, p.y) * 0.57;
    float top = 0.49 * exp(-sq((side - 0.19) / 0.24)) * (0.36 + 1.13 * rough)
                * (0.87 + 0.13 * sin(t * 0.54 + p.x * 9.0));
    float body = smoothstep(0.0, 0.05, top - p.y) * smoothstep(-0.10, 0.02, p.y);
    float light = smoothstep(0.27, 0.84, noiseAt(vec2(side * 1.7, p.y * 0.42 - t * 0.041)).r);
    vec3 c = mix(vec3(0.32, 0.65, 0.98), vec3(0.95, 1.0, 1.0), clamp(light * 0.7 + 0.8 * (1.0 - smoothstep(0.0, 0.10, top - p.y)), 0.0, 1.0));
    float opacity = body * mix(0.46, 0.94, light) * (1.0 - smoothstep(0.78, 0.97, abs(p.x)));
    return mix(vec4(0.86, 0.95, 1.0, 1.0) * a, vec4(c, 1.0), opacity) * full;
}

float rounded(vec2 p, vec2 extent, float radius)
{
    vec2 d = abs(p) - extent + radius;
    return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - radius;
}

// The prize box has either a gold ring inside it (one of the scene's own
// rings), speed shoes or a clock for the blue saucer.
vec4 prize(vec2 p, int item)
{
    p.x *= 0.90;
    float d = rounded(p, vec2(0.79, 0.88), 0.16), w = fwidth(p.x);
    vec3 glass = vec3(0.05, 0.095, 0.25) + 0.20 * exp(-sq((p.x - p.y * 0.42 + 0.53) / 0.20));
    vec3 gold = mix(vec3(0.86, 0.48, 0.04), vec3(1.0, 0.92, 0.55), 0.5 + 0.5 * p.y);
    vec3 c = mix(glass, gold, cover(0.062 - abs(d + 0.095), w));
    c = mix(c, vec3(0.02), cover(0.025 + d, w));
    if (item == 1) {
        vec2 q = mat2(0.86, -0.51, 0.51, 0.86) * p;
        float toe = rounded(q + vec2(0, 0.19), vec2(0.61, 0.234), 0.18);
        float top = rounded(q - vec2(0.25, 0.0), vec2(0.315, 0.30), 0.13);
        float boot = min(toe, top);
        float line = min(abs(q.x + q.y * 0.45 + 0.15) - 0.075, q.y + 0.31);
        vec3 leather = uShoes * (0.78 + 0.60 * q.y) + vec3(0.19, 0.08, 0.02);
        vec3 shoe = mix(leather, vec3(0.98, 0.96, 0.90), cover(-line, w));
        float buckle = abs(rounded(q + vec2(0.11, 0.09), vec2(0.105, 0.082), 0.025)) - 0.045;
        shoe = mix(shoe, gold, cover(-buckle, w));
        c = mix(c, shoe, cover(-boot, w));
        c = mix(c, vec3(1.0), cover(-rounded(q - vec2(0.25, 0.32), vec2(0.33, 0.15), 0.086), w));
    } else if (item == 3) {
        float r = length(p);
        c = mix(c, vec3(0.95), cover(0.57 - r, w));
        float hands = min(rounded(p - vec2(0.12, 0.0), vec2(0.19, 0.06), 0.03),
                rounded(p - vec2(0, 0.16), vec2(0.06, 0.24), 0.03));
        c = mix(c, vec3(0.12, 0.25, 0.74), cover(-hands, w));
    }
    return vec4(c, 1.0) * cover(-d, w);
}

void main()
{
    int kind = int(vDetail.x);
    vec2 p = vPart * vec2(1.0, -1.0);
    if (kind <= 1) outColour = cloud(p, vDetail.y, vDetail.w, kind == 1);
    else if (kind == 2) outColour = roll(p, vDetail.y);
    else if (kind == 3) outColour = splash(p, vDetail.y, vDetail.w);
    else if (kind == 4) {
        float a = cover(0.84 - length(p), fwidth(p.x)) * vDetail.w;
        vec3 drop = mix(vec3(0.14, 0.49, 0.92), vec3(1.0), smoothstep(-0.2, 0.7, dot(p, vec2(-0.5, 0.75))));
        outColour = vec4(drop, 1.0) * a;
    } else if (kind == 5) {
        vec2 d = vec2(cos(vDetail.y), sin(vDetail.y));
        float a = exp(-sq(dot(d, p) * 2.1) - sq(dot(vec2(-d.y, d.x), p) * 7.0));
        outColour = vec4(1.0, 0.87, 0.24, 1.0) * a * vDetail.w;
    } else outColour = prize(p, int(vDetail.w));
}
