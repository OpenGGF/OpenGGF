precision mediump float;

// Smooth noise from -1 to 1.
float grains(vec2 p)
{
    vec2 i = floor(p), f = p - i;
    f *= f * (3.0 - 2.0 * f);
    return 2.0 * mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + 1.0), f.x), f.y) - 1.0;
}

// What the star's polished rim shows in the direction w: a bright room above, a dark line at the horizon, and the ground.
vec3 polished(Ball b, vec3 w)
{
    float high = dot(w, b.up);
    vec3 room = vec3(0.34, 0.37, 0.44) + vec3(0.62, 0.62, 0.60) * smoothstep(0.0, 0.9, high);
    return mix(ground() * 0.6 + 0.05, room, smoothstep(-0.04, 0.10, high)) * (1.0 - 0.62 * exp(-sq((high + 0.02) * 7.0)));
}

// The bumper: a ball of blasted steel, and in it a star of red enamel with a polished rim. Each arm has a ridge along
// its middle. The star stays upright even when the ground turns.
vec3 steel(Ball b, highp vec3 m, vec3 even, float w, float tilt)
{
    const float FIFTH = 2.0 * PI / 5.0, GRAIN = 0.022;
    highp vec2 p = onBall(m, tilt) * 1.03;
    // The blasting leaves it dull, in fine grains. Light from every side runs together.
    float wide = max(length(dFdx(p)), length(dFdy(p))) / GRAIN;
    vec2 rough = vec2(grains(p / GRAIN), grains(p / GRAIN + 57.3)) * (1.0 - smoothstep(0.40, 1.00, wide)) * 0.10;
    vec3 n = normalize(even + b.right * rough.x + b.top * rough.y);
    float high = dot(reflect(-b.back, n), b.up), shine = gleam(n, b.back), up = dot(even, b.up);
    vec3 above = vec3(0.50, 0.53, 0.60) + overhead() * 0.12;
    vec3 below = mix(vec3(dot(ground(), vec3(0.30, 0.55, 0.15))), ground(), 0.6) * 0.46 + 0.08;
    vec3 c = mix(below, above, smoothstep(-0.75, 0.55, high)) * (0.62 + 0.50 * smoothstep(-0.5, 0.9, dot(n, LAMP)));
    c *= mix(0.55, 1.0, smoothstep(-0.95, 0.2, up));
    c += vec3(1.0, 0.98, 0.95) * (0.30 * pow(shine, 8.0) + 0.34 * pow(shine, 22.0));
    c += (0.10 + 0.25 * above) * pow(1.0 - m.z, 3.0) * smoothstep(-0.5, 0.5, up);

    // Find the nearest arm, and which way its side faces. x across, y down.
    float angle = atan(p.x, -p.y + 0.00001) + 0.5 * FIFTH, arm = floor(angle / FIFTH) * FIFTH, turn = angle - arm - 0.5 * FIFTH;
    highp float r = length(p);
    float d = (0.72 - r * (cos(turn) + 2.64 * abs(sin(turn)))) / 2.82, pixel = max(w, 0.9 * fwidth(r));
    vec2 side = vec2(turn < 0.0 ? -0.9352 : 0.9352, -0.3542);
    side = vec2(cos(arm) * side.x - sin(arm) * side.y, sin(arm) * side.x + cos(arm) * side.y);
    vec3 slope = normalize(even - (b.right * side.x - b.top * side.y) * 0.75);
    c = mix(c, polished(b, reflect(-b.back, slope)), cover(d + 0.036, pixel));

    vec2 lamp = vec2(dot(LAMP, b.right), -dot(LAMP, b.top)), along = p / max(r, 0.001);
    float face = clamp(r * sin(turn) / max(w, 0.012), -1.0, 1.0) * dot(vec2(-along.y, along.x), lamp);
    vec3 red = lit(RED, clamp(0.51 + 0.17 * dot(even, LAMP) + 0.20 * face, 0.0, 1.0));
    red += vec3(1.0, 0.75, 0.70) * (0.10 * pow(shine, 8.0) + 0.22 * pow(shine, 60.0));
    return mix(c, red, cover(d, pixel));
}

precision highp float;
