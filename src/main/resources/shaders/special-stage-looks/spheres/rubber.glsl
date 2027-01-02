// A yellow ball throws the player, and the ROM leaves it plain. Here it's rubber with the skin of a basketball, and the
// spring of the levels is moulded into it: a thick pad, an open coil and a foot, in the proportions of Map_Spring's
// third picture (sonic3k.asm:48449). Gives how high the rubber is at p, and how much light reaches it.
precision mediump float;
vec2 spring(vec2 p, float w)
{
    const vec2 LEFT = vec2(-0.195, -0.095), RIGHT = vec2(0.205, 0.135);
    float pad = box(p + vec2(0.0, 0.39), vec2(0.52, 0.13), 0.035), foot = box(p - vec2(0.0, 0.475), vec2(0.27, 0.05), 0.02);
    float front = 0.055 - min(wire(p, vec2(0.14, -0.25), LEFT), wire(p, RIGHT, vec2(-0.195, 0.365)));
    vec2 coil = min(vec2(front, 0.045 - wire(p, LEFT, RIGHT)), -0.03 - pad);
    float soft = max(0.036, 1.4 * w);
    vec4 parts = smoothstep(-soft, soft, vec4(pad, foot, coil)) * vec4(1.0, 0.8, 0.9, 0.62);
    float high = max(max(parts.x, parts.y), max(parts.z, parts.w)), away = -max(max(pad, foot), max(coil.x, coil.y));
    return vec2(high, 1.0 - 0.42 * exp(-sq(max(0.0, away) / 0.060)) * (1.0 - high));
}

// Round pebbles side by side, none quite in its place. Gives the slope at p, and the height.
vec3 pebbles(vec2 p)
{
    const vec2 ROWS = vec2(1.0, 1.7320508);
    vec2 a = (floor(p / ROWS) + 0.5) * ROWS, b = (floor(p / ROWS - 0.5) + 1.0) * ROWS;
    vec2 cell = dot(p - a, p - a) < dot(p - b, p - b) ? a : b;
    vec2 off = p - cell - 0.16 * (vec2(hash(cell + 7.0), hash(cell + 31.0)) - 0.5);
    float dome = max(0.0, 1.0 - dot(off, off) / 0.27);
    return vec3(-4.0 * off * dome, dome * dome);
}

vec3 rubber(Ball b, highp vec3 m, vec3 even, float w, float tilt)
{
    const float STEP = 0.012, PITCH = 0.075;
    highp vec2 at = onBall(m, 0.8 * tilt);
    vec2 here = spring(at, w);
    vec2 slope = 2.6 * (vec2(spring(at + vec2(STEP, 0.0), w).x, spring(at + vec2(0.0, STEP), w).x) - here.x);
    // The spring itself is smooth. Further off the pebbles melt together.
    vec3 skin = pebbles(at / PITCH);
    float wide = max(length(dFdx(at)), length(dFdy(at))) / PITCH;
    float grain = (1.0 - smoothstep(0.18, 0.62, wide)) * (1.0 - smoothstep(0.0, 0.10, here.x)) * smoothstep(0.80, 1.0, here.y);
    slope -= 0.55 * grain * skin.xy;
    vec3 n = normalize(even - b.right * slope.x + b.top * slope.y);
    // Light goes a little way into it, so that the shade is warm and has no hard edge.
    float k = pow(clamp(0.44 + 0.56 * dot(n, LAMP), 0.0, 1.0), 1.15);
    vec3 c = lit(YELLOW, 0.10 + 0.84 * k) * mix(1.0, here.y, 0.9) * (1.0 - 0.34 * grain * (1.0 - smoothstep(0.0, 0.35, skin.z)));
    // The ground keeps the light off below, and gives back a little.
    float under = 1.0 - smoothstep(-0.9, 0.35, dot(even, b.up)), shine = gleam(n, b.back);
    c = c * (1.0 - 0.45 * under) + lin(vec3(1.0, 0.72, 0.16)) * dot(ground(), vec3(0.30, 0.55, 0.15)) * 0.22 * under;
    // It mirrors nothing. It has a wide dull sheen, and is a little paler at the edge.
    c += vec3(1.0, 0.93, 0.74) * 0.16 * (pow(shine, 9.0) + pow(shine, 40.0));
    return c + vec3(1.0, 0.85, 0.5) * 0.10 * sq(1.0 - m.z) * smoothstep(-0.6, 0.6, dot(even, b.up));
}

precision highp float;
