// Stage 8's head over the horizon: a skull, ears, glasses and a nose, as one relief with light on it.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
#include "cd/doctor.glsl"

const int SKIN = 0, EARS = 1, GLASS = 2, METAL = 3, NOSE = 4, HAIR = 5, PARTS = 6;

// sq() is half precision, and a height needs more.
float square(float x) { return x * x; }

// More than nothing in an oval, and 1 in its middle.
float ball(vec2 off, vec2 size) { return 1.0 - dot(off / size, off / size); }

float skull(vec2 p) { return ball(vec2(p.x, p.y - SKULL.x), SKULL.yz); }

// Less than 1 in a lens.
float lens(vec2 p)
{
    vec2 q = abs(vec2(abs(p.x), p.y) - LENS.xy) / LENS.zw;
    return pow(pow(q.x, 2.3) + pow(q.y, 2.3), 1.0 / 2.3);
}

// How far a part stands out towards us.
float height(vec2 p, int part)
{
    float x = abs(p.x), its = skull(p);
    vec2 on = vec2(x, p.y) - LENS.xy;
    if (part == SKIN && its > 0.0) {
        // He frowns. A ridge over each lens falls towards the nose, and between them the skin is in two folds.
        float brow = on.y + LENS.w + 2.6 + 0.30 * on.x, line = on.y + 19.0 + 0.013 * x * x;
        float face = SKULL.y * sqrt(its) + 2.1 * exp(-square(brow / 2.5) - square(on.x / 9.0)) - 0.50 * exp(-square((x - 2.0) / 0.8) - square((on.y + 13.0) / 3.2));
        face -= 0.07 * exp(-square(line / 0.8) - square(x / 13.0));
        return face + 2.2 * exp(-square((x - 11.5) / 6.0) - square((p.y - TIP.x + 3.0) / 4.5));
    }
    if (part == EARS) {
        float in_ = ball(vec2(x - EAR.x - 0.4, p.y - EAR.y), vec2(3.2, EAR.z));
        return in_ > 0.0 ? 2.0 + 5.0 * sqrt(in_) - 3.4 * smoothstep(0.25, 0.75, in_) : LOW;
    }
    if (part == GLASS && lens(p) < 1.05) {
        // A lens leans with the face, and a rim holds it.
        float round_ = lens(p), flat_ = 54.0 - 0.17 * on.x - 0.04 * on.y;
        return round_ < 0.965 ? flat_ : flat_ + 0.9 * sqrt(max(1.0 - square((round_ - 1.0) / 0.05), 0.0));
    }
    if (part == METAL) {
        float arch = p.y - uFace[19] + 0.5 - 0.07 * x * x;
        return x < 3.0 && abs(arch) < 0.8 ? 57.0 + 1.2 * sqrt(1.0 - square(arch / 0.8)) : LOW;
    }
    if (part == NOSE) {
        // Its bridge widens on the way down. A tip and two wings grow together with it.
        float middle = (BRIDGE.x - 2.0 + TIP.x) * 0.5, down = (p.y - BRIDGE.x) / (TIP.x - BRIDGE.x);
        float tip = ball(vec2(p.x, p.y - TIP.x), TIP.yz * vec2(0.86, 1.0)), wing = ball(vec2(x - TIP.y + 3.1, p.y - TIP.x + 0.2), vec2(3.3, 3.6));
        float ridge = ball(vec2(p.x, p.y - middle), vec2(BRIDGE.y + 1.0 + 1.8 * down, TIP.x - middle + 2.0));
        vec3 parts = vec3(tip > 0.0 ? 49.0 + 11.5 * sqrt(tip) : LOW, wing > 0.0 ? 49.5 + 5.0 * sqrt(wing) : LOW, ridge > 0.0 ? 45.5 + 8.5 * down + 4.5 * sqrt(ridge) : LOW);
        float most = max(parts.x, max(parts.y, parts.z));
        vec3 grown = exp((parts - most) * 1.1);
        return most < 0.0 ? LOW : log(grown.x + grown.y + grown.z) / 1.1 + most;
    }
    return part == HAIR && its > 0.0 && p.y > edge(x) ? 54.0 : LOW;
}

vec3 look(vec2 p, int part, vec3 n)
{
    float x = abs(p.x), lit = dot(n, LIGHT), behind = pow(1.0 - n.z, 2.0);
    vec3 r = vec3(2.0 * n.z * n.xy, 2.0 * n.z * n.z - 1.0);
    if (part == HAIR) return vec3(0.008, 0.003, 0.002);
    if (part == METAL) return vec3(0.10) + world(r) * 0.9 + vec3(1.2) * pow(max(dot(r, LIGHT), 0.0), 12.0);
    if (part == GLASS) {
        if (lens(p) > 0.965) return vec3(0.012) + world(r) * 0.40;
        // Dark glass. The world behind us lies small and bent in it, and the lamp that the disc shows.
        vec2 q = (vec2(x, p.y) - LENS.xy) / LENS.zw;
        float line = q.y - 0.34 - 0.16 * q.x * q.x, edge_ = smoothstep(0.45, 1.0, length(q));
        vec3 c = mix(vec3(0.002, 0.004, 0.018), vec3(0.012, 0.045, 0.190), smoothstep(-0.9, 0.0, line)) * (0.25 + 0.75 * edge_);
        c = mix(c, vec3(0.110, 0.210, 0.310), exp(-max(-line, 0.0) * 10.0) * (0.40 + 0.60 * edge_));
        c = mix(c, vec3(0.003, 0.012, 0.050) * (0.6 + 1.4 * edge_), smoothstep(-0.02, 0.03, line));
        float off = length(vec2(x - uFace[16], p.y - uFace[17]));
        return c + vec3(1.0) * (1.0 - smoothstep(uFace[18] - 0.15, uFace[18] + 0.15, off)) + vec3(0.10, 0.20, 0.45) * exp(-max(off - uFace[18], 0.0) / 0.9);
    }
    // What stands before the skin keeps light from around it, and throws a shadow down to the right.
    vec2 toward = vec2(LIGHT.x, -LIGHT.y) / LIGHT.z;
    float around = (1.0 - 0.50 * exp(-max(lens(p) - 1.0, 0.0) * 5.0)) * (1.0 - 0.60 * exp(-max(edge(x) - p.y, 0.0) / 3.5));
    float open = smoothstep(0.90, 1.16, lens(p + toward * 3.6));
    if (part == SKIN) {
        vec2 tip = vec2(p.x, p.y - TIP.x);
        around *= 1.0 - 0.45 * exp(-max(length(tip / TIP.yz) - 1.0, 0.0) * 3.0);
        open *= smoothstep(0.90, 1.30, length((tip + toward * 4.5) / TIP.yz));
    } else {
        around = 1.0;
        open = part == EARS ? 1.0 : mix(0.5, 1.0, smoothstep(BRIDGE.x - 2.0, BRIDGE.x + 6.0, p.y));
    }
    // Light goes a little way into skin, red light furthest. So its shade begins late and is warm.
    vec3 own = part == NOSE ? vec3(1.00, 0.180, 0.310) : mix(vec3(0.980, 0.540, 0.235), vec3(1.00, 0.650, 0.280), noise(p * 0.11 + 40.0, 4096.0));
    own *= 0.94 + 0.12 * cloud(p * 0.9 + 90.0, 4096.0, 4 * once(), 0.6);
    vec3 soak = clamp((lit + vec3(0.42, 0.24, 0.18)) / vec3(1.42, 1.24, 1.18), 0.0, 1.0);
    vec3 c = own * (soak * mix(vec3(0.44, 0.27, 0.25), vec3(1.0), open) * 1.08 + vec3(0.040, 0.070, 0.240) * (0.6 + 0.4 * n.y) * around);
    c *= mix(vec3(0.60, 0.38, 0.36), vec3(1.0), around);
    // Where he rounds away from us he is darker and redder.
    if (part == SKIN) c *= mix(vec3(1.0), vec3(0.66, 0.42, 0.44), smoothstep(0.22, 0.80, 1.0 - n.z));
    // Under his nose it is dark.
    if (part == SKIN) c *= 1.0 - 0.96 * (1.0 - smoothstep(4.5, 10.5, x)) * smoothstep(TIP.x + 1.5, TIP.x + 5.5, p.y);
    c += vec3(1.0, 0.90, 0.72) * 0.07 * pow(max(dot(n, normalize(LIGHT + vec3(0.0, 0.0, 1.0))), 0.0), 9.0) * open;
    if (part == NOSE) c += vec3(0.80, 0.70, 0.72) * pow(max(dot(n, normalize(vec3(-0.10, 0.22, 1.0))), 0.0), 60.0);
    // The light on his bald head, where the disc has it.
    float off = length(vec2(p.x, p.y - uFace[3]) * vec2(0.82, 1.0));
    if (part == SKIN) c += vec3(1.0, 0.95, 0.72) * (0.62 * exp(-sq(off / 2.5)) + 0.20 * exp(-sq(off / 6.0)));
    // Light from behind shines through his ears, and their hollow is dark.
    if (part == EARS) c = (c + vec3(0.30, 0.05, 0.02)) * mix(1.0, 0.45, smoothstep(0.30, 0.70, ball(vec2(x - EAR.x - 0.9, p.y - EAR.y), vec2(3.0, EAR.z))));
    return c + vec3(0.10, 0.20, 0.75) * behind * (0.45 + 0.45 * n.y) * (part == NOSE ? 0.25 : 1.0) + vec3(0.60, 0.85, 1.0) * behind * (0.5 - 0.5 * n.y) * (part == NOSE ? 0.15 : 1.0);
}

void main()
{
    vec4 sum = vec4(0.0);
    for (int s = 0; s < 9 * once(); s++) {
        vec2 p = here() + (vec2(float(s % 3), float(s / 3)) - 1.0) / 3.0 * uTexel - vec2(128.0, 0.0);
        // First which part is in front here, and then how it lies.
        float z = LOW, slope[2];
        int top = -1;
        for (int i = 0; i < (PARTS + 2) * once(); i++) {
            if (i == PARTS && top < 0) break;
            float its = height(p + (i < PARTS ? vec2(0.0) : i == PARTS ? vec2(0.1, 0.0) : vec2(0.0, 0.1)), i < PARTS ? i : top);
            if (i < PARTS && its > z) { z = its; top = i; }
            if (i >= PARTS) slope[i - PARTS] = its > LOW ? clamp((its - z) * 10.0, -6.0, 6.0) : 0.0;
        }
        if (top >= 0) sum += vec4(min(look(p, top, normalize(vec3(-slope[0], slope[1], 1.0))), 1.0), 1.0);
    }
    outColour = vec4(sqrt(sum.rgb / 9.0), sum.a / 9.0);
}
