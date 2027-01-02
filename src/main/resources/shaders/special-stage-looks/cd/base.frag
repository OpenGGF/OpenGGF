// Stage 3's base on the sea bed: halls, tanks and pipes of painted steel, towers of struts, and glass domes over lit decks.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
#include "cd/built.glsl"
uniform float uBalls[16];  // the domes: the middle, the radius, the top and the foot of each

vec4 dot_(ivec2 c) { return c.y > 127 ? vec4(float(GAP) / 255.0, 0.0, 0.0, 33.0 / 255.0) : texelFetch(uMap, ivec2(c.x & 511, max(c.y, 0)), 0); }

// Painted steel, from dark to where the light strikes it.
vec3 wall(int family, float s)
{
    vec3 c = mix(vec3(0.002, 0.010, 0.030), vec3(0.004, 0.060, 0.062), clamp(s + 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.070, 0.280, 0.160), clamp(s, 0.0, 1.0));
    c = mix(c, vec3(0.175, 0.480, 0.310), clamp(s - 1.0, 0.0, 1.0));
    return mix(c, vec3(0.720, 0.960, 0.930), clamp(s - 2.0, 0.0, 1.0));
}

vec3 stuff(vec3 c, vec2 at, vec4 to, int number)
{
    c *= box(to);
    // Rust runs down from the seams, and its plates are riveted along their edges.
    float worn = cloud(at * vec2(0.9, 0.16), 512.0, 4 * once(), 0.6), spots = cloud(at * 0.55 + 9.0, 512.0, 4 * once(), 0.6);
    c *= 0.82 + 0.36 * worn;
    c = mix(c, vec3(0.120, 0.050, 0.018) * (0.35 + 1.5 * c.g), 0.65 * smoothstep(0.53, 0.70, worn * 0.55 + spots * 0.45));
    float wide = to.x + to.y;
    if (wide > 5.0) {
        vec2 rivet = vec2(mod(at.x, 1.6) - 0.8, to.z - 0.62);
        c *= 1.0 + 0.7 * (1.0 - smoothstep(0.10, 0.22, length(rivet + 0.05))) - 0.5 * (1.0 - smoothstep(0.20, 0.34, length(rivet - 0.06)));
        c *= 1.0 - 0.45 * (1.0 - smoothstep(0.03, 0.12, abs(mod(at.x + 3.0, 8.0) - 4.0)));
    }
    return c;
}

vec3 shining(int number, float light, ivec2 cell, vec2 in_) { return number == 46 ? vec3(1.0, 0.05, 0.22) : vec3(1.0, 0.86, 0.10); }

// A round bar. d: how far it is from its axis, r: how thick it is.
vec4 bar(float d, float r, float s, float w)
{
    float n = clamp(d / r, -1.0, 1.0), there = cover(r - abs(d), w);
    return vec4(wall(WALL, s * (0.25 + 0.95 * max(0.8 * sqrt(1.0 - n * n) - 0.6 * n, 0.0))) * there, there);
}

vec4 over(vec4 top, vec4 below) { return top + below * (1.0 - top.a); }

// One cell of a tower of struts, eight dots wide and high. First its far side, in the shade, and then the near one.
vec4 struts(vec2 q)
{
    vec4 c = vec4(0.0);
    for (int i = 0; i < 10 * once(); i++) {
        // Two that cross, a beam across and a post at either side.
        int k = i % 5;
        vec2 p = i < 5 ? vec2(q.x * 1.12 - 0.5, mod(q.y + 0.9, 8.0)) : q;
        float d = k < 2 ? (p.y - 0.5 - (k == 0 ? p.x - 0.5 : 7.5 - p.x) * 1.07) * 0.68 : k == 2 ? p.y - 0.5 : p.x - (k == 3 ? 0.55 : 7.45);
        float s = k == 0 ? 0.9 : k == 1 ? 0.7 : k == 4 ? 0.8 : 1.0, r = k < 2 ? 0.0 : k == 2 ? 0.12 : 0.18;
        c = over(bar(d, r + (i < 5 ? 0.20 : 0.30), s * (i < 5 ? 0.9 : 3.0), uTexel), c);
    }
    return c;
}

// The water outside as a dome mirrors it: bright above, dark around.
vec3 outside(float up) { return mix(vec3(0.002, 0.012, 0.16), vec3(0.10, 0.52, 1.0), smoothstep(0.1, 0.9, up)); }

// A dome of glass and steel. p: dots to the right of its middle and up from its foot. R: how wide and how high.
vec4 dome(vec2 p, vec2 R)
{
    vec2 e = p / R;
    float f = length(e), in_ = (1.0 - f) / max(length(e / R) / max(f, 0.001), 0.001), there = cover(in_, uTexel);
    if (there <= 0.0) return vec4(0.0);
    vec3 n = normalize(vec3(p / (R * R), sqrt(max(1.0 - f * f, 0.0)) / R.x));
    // Inside hangs a lamp, and the air is full of its light. Under it stands a house in steps, a garden on each.
    float lamp = length(p - vec2(0.0, R.y - 1.2));
    vec4 c = vec4(vec3(0.010, 0.085, 0.62) * (0.45 + 1.9 * exp(-lamp / 5.0)), 0.72);
    float step_ = R.y * 0.235, tier = floor(p.y / step_), up = p.y - tier * step_;
    if (tier < 3.0) {
        for (int i = 0; i < 2 * once(); i++) {
            // First the wall, and then what grows on the deck in front of it.
            float r = R.x * (i == 0 ? 0.80 - 0.22 * tier : 0.94 - 0.22 * tier), x = asin(clamp(p.x / r, -1.0, 1.0)) * r, seed = tier * 31.0 + uBalls[0];
            float side = 0.30 + 0.70 * sqrt(max(1.0 - p.x * p.x / (r * r), 0.0)), light = side * (0.35 + 2.2 * exp(-lamp / 7.0));
            if (i == 0) {
                vec3 its = vec3(0.16, 0.34, 0.52) * light;
                vec2 pane = vec2(mod(x, 1.5) - 0.75, up - step_ * 0.50);
                float on = step(0.25, hash(vec2(floor(x / 1.5) + seed, tier)));
                float glass = cover(min(0.52 - abs(pane.x), step_ * 0.24 - abs(pane.y)), uTexel);
                its = mix(its, mix(vec3(0.03, 0.09, 0.20), vec3(1.0, 0.84, 0.50), on) * (0.45 + 0.55 * side), glass);
                // The edge of the next deck, with the light on it.
                its = mix(its, vec3(0.55, 0.80, 0.95) * (0.30 + light), 1.0 - smoothstep(0.45, 0.55, step_ - up));
                c = over(vec4(its, 1.0) * cover(r - abs(p.x), uTexel), c);
            } else {
                float high = 0.15 + 1.5 * pow(noise(vec2(x * 0.9 + seed, tier), 4096.0), 1.5) + 0.35 * noise(vec2(x * 3.1, seed), 4096.0);
                vec3 leaf = mix(vec3(0.010, 0.085, 0.020), vec3(0.10, 0.36, 0.05), noise(vec2(x, up) * 2.6 + seed, 4096.0)) * light * 1.5;
                c = over(vec4(leaf, 1.0) * cover(min(high - up, r - abs(p.x)), uTexel), c);
            }
        }
    }
    c.rgb += vec3(0.35, 0.85, 1.0) * 1.3 * exp(-lamp * lamp * 0.35) + vec3(0.03, 0.20, 0.70) * exp(-lamp / 4.0);
    // The lamp's post, struts that run down the glass from it, and a ring around it.
    float y = clamp(e.y, 0.0, 0.999), wide = sqrt(1.0 - y * y);
    for (int i = 0; i < 6 * once(); i++) {
        float at = R.x * (i == 1 ? -0.55 : i == 2 ? 0.55 : i == 3 ? -0.88 : 0.88), lean = at * y / (R.y * wide);
        vec4 its = bar(i == 0 ? p.x : i == 5 ? p.y - R.y * 0.48 : (p.x - at * wide) / sqrt(1.0 + lean * lean), i == 0 ? 0.22 : i == 5 ? 0.26 : 0.34, i == 0 ? 2.0 : 2.8, uTexel);
        c = over(i == 0 ? its : vec4(mix(its.rgb, its.a * vec3(0.05, 0.30, 0.90), 0.55), its.a), c);
    }
    // Glass mirrors more and more towards its edge, and the bright water above leaves a broad gleam on its left shoulder.
    float mirror = 0.05 + 0.80 * pow(1.0 - n.z, 3.0), gleam = smoothstep(0.90, 0.97, dot(n, normalize(vec3(-0.50, 0.55, 0.67))));
    c = c * (1.0 - mirror) + vec4(outside(2.0 * n.z * n.y), 1.0) * mirror;
    c.rgb += vec3(0.30, 0.65, 1.0) * gleam * 0.22;
    c = mix(c, vec4(0.05, 0.34, 0.95, 1.0), (1.0 - smoothstep(0.15, 0.75, in_)) * 0.8);
    return c * there;
}

void main()
{
    vec2 at = here();
    vec4 c = vec4(0.0), own;
    for (int i = 0; i < 4 * once(); i++) {
        vec2 p = vec2(mod(at.x - uBalls[i * 4] + 256.0, 512.0) - 256.0, uBalls[i * 4 + 3] - at.y), R = vec2(uBalls[i * 4 + 1], uBalls[i * 4 + 3] - uBalls[i * 4 + 2]);
        if (abs(p.x) < R.x + 1.0 && p.y > 0.0 && p.y < R.y + 1.0) c = dome(p, R);
    }
    vec4 cell = dot_(ivec2(floor(at)));
    if (int(cell.r * 255.0 + 0.5) == LATTICE) {
        int which = int(cell.b * 255.0 + 0.5);
        own = struts(vec2(which & 7, which >> 3) + fract(at));
    } else own = built(at);
    c = over(own, c);
    outColour = vec4(sqrt(min(c.rgb, 1.0)), c.a);
}
