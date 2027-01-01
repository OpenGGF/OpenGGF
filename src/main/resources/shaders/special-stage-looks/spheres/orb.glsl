// A glass ball and what's drawn on it, on the ground and in the counter.
// Needs modern/light.glsl, spheres/ball.glsl, around() and behind().

// The ROM draws each ball in four shades. Run through them from the dark side to the lamp.
struct Shades { vec3 deep, dim, body, bright; };
const Shades BLUE = Shades(vec3(0, 0, 73), vec3(0, 30, 150), vec3(28, 73, 255), vec3(73, 160, 255));
const Shades RED = Shades(vec3(62, 0, 8), vec3(146, 0, 8), vec3(250, 10, 14), vec3(255, 92, 73));
const Shades WHITE = Shades(vec3(62, 66, 104), vec3(140, 146, 186), vec3(232, 235, 250), vec3(255, 255, 255));
const Shades YELLOW = Shades(vec3(104, 34, 0), vec3(196, 104, 0), vec3(255, 190, 8), vec3(255, 236, 96));
vec3 lit(Shades s, float k)
{
    vec3 c = mix(s.deep, s.dim, smoothstep(0.00, 0.32, k));
    c = mix(c, s.body, smoothstep(0.20, 0.60, k));
    return lin(mix(c, s.bright, smoothstep(0.74, 1.02, k)) / 255.0);
}

// Undo the tilt and project from the back of the ball onto the face of the mark. y runs down.
vec2 onBall(vec3 m, float tilt)
{
    float c = cos(tilt), s = sin(tilt);
    return vec2(m.x, -m.y * c - m.z * s) * (1.74 / (1.0 + m.z * c - m.y * s));
}

// The bumper's star, upright even when the ground turns. Both marks give a colour and how much it covers.
vec4 star(vec2 p, float k, float w)
{
    float a = abs(mod(atan(p.x, -p.y + 0.00001) + PI / 5.0, 2.0 * PI / 5.0) - PI / 5.0);
    float d = 0.72 - length(p) * (cos(a) + 2.64 * sin(a)), pixel = max(w, fwidth(d));
    vec3 c = lit(RED, k);
    return mix(vec4(0.55 * c, 1.0) * cover(d + 0.05, pixel), vec4(c, 1.0), cover(d, pixel));
}

float box(vec2 p, vec2 b, float r) { vec2 q = abs(p) - b + r; return r - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0); }
float wire(vec2 p, vec2 from, vec2 to) { vec2 d = to - from, q = p - from; return length(q - d * clamp(dot(q, d) / dot(d, d), 0.0, 1.0)); }

// A yellow ball throws the player, and the ROM leaves it plain. Here the spring of the levels stands out of its glass:
// a thick pad, an open coil and a foot, in the proportions of Map_Spring's third picture (sonic3k.asm:48449). Gives how
// high the glass is at p, and how much lighter. It's darker around the spring, and the pad shines right of its middle.
vec2 spring(vec2 p, float w)
{
    const vec2 LEFT = vec2(-0.195, -0.095), RIGHT = vec2(0.205, 0.135);
    float pad = box(p + vec2(0.0, 0.39), vec2(0.52, 0.13), 0.035), foot = box(p - vec2(0.0, 0.475), vec2(0.27, 0.05), 0.02);
    float front = 0.055 - min(wire(p, vec2(0.14, -0.25), LEFT), wire(p, RIGHT, vec2(-0.195, 0.365)));
    vec2 coil = min(vec2(front, 0.045 - wire(p, LEFT, RIGHT)), -0.03 - pad);
    float soft = max(0.036, 1.4 * w);
    vec4 parts = smoothstep(-soft, soft, vec4(pad, foot, coil)) * vec4(1.0, 0.8, 0.9, 0.62);
    float high = max(max(parts.x, parts.y), max(parts.z, parts.w)), away = -max(max(pad, foot), max(coil.x, coil.y));
    float shade = exp(-sq(max(0.0, away) / 0.055)) * (1.0 - high);
    float shine = exp(-sq((p.x - 0.19) / 0.13)) - 0.5 * smoothstep(0.25, 0.5, abs(p.x));
    return vec2(high, 0.11 * high - 0.30 * shade + 0.20 * parts.x * shine);
}

// p runs from -1 to 1 with y down. Type numbers are the stage's cells. w is a pixel.
vec3 orb(Ball b, vec2 p, float type, float w, float tilt)
{
    float r = length(p);
    vec3 m = vec3(p.x, -p.y, sqrt(max(0.0, 1.0 - dot(p, p))));   // right, up, towards us
    vec3 even = b.right * m.x + b.top * m.y + b.back * m.z, n = even;
    vec4 drawn = vec4(0.0);
    float raised = 0.0;
    if (type == 5.0) {
        // Where the glass rises it faces another way, and so it catches the light and mirrors something else.
        const float STEP = 0.012;
        vec2 at = onBall(m, 0.8 * tilt), here = spring(at, w);
        vec2 slope = 3.0 * (vec2(spring(at + vec2(STEP, 0.0), w).x, spring(at + vec2(0.0, STEP), w).x) - here.x);
        n = normalize(even - b.right * slope.x + b.top * slope.y);
        raised = here.y;
    }
    vec3 mirror = 2.0 * m.z * n - b.back;
    float k = pow(max(0.0, 0.5 + 0.5 * dot(n, LAMP)), 1.25), graze = 1.0 - m.z;

    if (type == 3.0) drawn = star(onBall(m, tilt), k, w);

    // Follow the line of sight through the glass and out at the far side, where the ground stands on its head. Only
    // its light and dark come through, in the ball's own shades, so that a red one stays red on every floor. The
    // lamp's light gathers on the side away from it.
    vec3 inside = refract(-b.back, even, 1.0 / 1.45), far = even - 2.0 * dot(inside, even) * inside;
    float light = dot(around(b, far, refract(inside, -far, 1.45), 0.05), vec3(0.30, 0.55, 0.15));
    float gathers = smoothstep(0.30, 1.0, -dot(even, LAMP)) * smoothstep(-1.0, -0.84, -r);
    Shades shades = BLUE;
    vec3 tint = vec3(0.10, 0.28, 1.0), ink = vec3(0.002, 0.004, 0.035), glass = vec3(0.15, 0.71, 0.80);   // darkest, lightest, how clear
    if (type == 1.0) {
        shades = RED;
        tint = vec3(1.0, 0.10, 0.08);
        ink = vec3(0.05, 0.0, 0.004);
    } else if (type == 3.0) {
        shades = WHITE;
        tint = vec3(1.0);
        glass = vec3(0.55, 0.90, 0.60);
    } else if (type == 5.0) {
        shades = YELLOW;
        tint = vec3(1.0, 0.70, 0.16);
        ink = vec3(0.07, 0.018, 0.0);
        glass = vec3(0.34, 0.72, 0.55);
    }
    vec3 through = lit(shades, mix(glass.x, glass.y, clamp(0.10 + 1.5 * light, 0.0, 1.0)));
    vec3 c = mix(lit(shades, k), mix(through, lit(shades, 1.0), 0.85 * gathers), glass.z) * (1.0 + raised);

    // It mirrors its surroundings too, in its own colour head on.
    vec3 seen = around(b, n, mirror, 0.035);
    float gloss = 0.04 + 0.50 * graze * graze * graze;
    c = c * (1.0 - gloss) + seen * gloss * mix(tint, vec3(1.0), smoothstep(0.35, 0.95, graze));
    c = c * (1.0 - drawn.a) + drawn.rgb * (1.0 - 0.4 * gloss) + 0.4 * seen * gloss * drawn.a;

    // The lamp is a soft box. Its reflection bends with the ball, and what's drawn there stays readable through it.
    float toward = dot(mirror, LAMP);
    vec2 at = vec2(dot(mirror, ACROSS), dot(mirror, ALONG)) / max(toward, 0.08);
    float shine = smoothstep(-0.05, 0.09, box(at, vec2(0.46, 0.33), 0.25)) * (1.0 - 0.72 * drawn.a);
    if (toward > 0.0) {
        c += 0.22 * mix(tint, vec3(1.0), 0.35) * exp(-1.1 * dot(at, at));
        c = mix(c, vec3(1.25), 0.90 * shine);
    }

    // A little light from behind on the far side of the lamp, then the dark turn of the edge.
    float side = smoothstep(0.1, 0.9, dot(m.xy, vec2(0.80, -0.38)));
    c += behind() * side * smoothstep(0.62, 0.90, r) * (1.0 - smoothstep(0.90, 0.985, r));
    return shown(mix(ink, c, cover(0.955 - r, max(0.05, w))));
}
