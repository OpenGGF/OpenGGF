// Ground out of the disc's dots: sandstone split into columns and blocks, leaves on it, and pools. A map says what each dot is
// (cd/kinds.glsl). Needs modern/light.glsl, modern/noise.glsl, modern/billows.glsl, cd/plate.glsl, and both below.

const vec2 SUN = vec2(0.62, -0.78);    // the way to it, high on the right

// Reads the map.
vec4 dot_(ivec2 c);
// How much more light than the disc's the rock gets at a place.
float extra(vec2 at);

vec3 sandstone(float s)
{
    vec3 c = mix(vec3(0.016, 0.007, 0.016), vec3(0.085, 0.030, 0.052), clamp(s + 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.300, 0.145, 0.068), clamp(s, 0.0, 1.0));
    c = mix(c, vec3(0.680, 0.320, 0.095), clamp(s - 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.980, 0.560, 0.150), clamp(s - 2.0, 0.0, 1.0));
    return mix(c, vec3(1.0, 0.900, 0.420), clamp(s - 3.0, 0.0, 1.0));
}

vec3 leaf(float s)
{
    vec3 c = mix(vec3(0.001, 0.012, 0.003), vec3(0.014, 0.070, 0.006), clamp(s + 1.0, 0.0, 1.0));
    c = mix(c, vec3(0.060, 0.280, 0.012), clamp(s, 0.0, 1.0));
    return mix(c, vec3(0.220, 0.560, 0.040), clamp(s - 1.0, 0.0, 1.0));
}

// Sandstone splits into columns, and every column into blocks. How far it stands out at a place, and how much its side of
// the block is turned to the sun.
vec2 relief(vec2 p)
{
    // The cracks lean, and nowhere are they quite straight.
    for (int i = 0; i < 2 * once(); i++) p += (vec2(noise(p * (i == 0 ? 0.0625 : 0.5), i == 0 ? 32.0 : 256.0), noise(p * (i == 0 ? 0.0625 : 0.5) + 31.0, i == 0 ? 32.0 : 256.0)) - 0.5) * (i == 0 ? vec2(7.0, 6.0) : vec2(1.2, 0.9));
    vec2 sum = vec2(0.0);
    for (int i = 0; i < 2 * once(); i++) {
        vec2 size = i == 0 ? vec2(8.0, 11.0) : vec2(3.2, 3.9);
        float column = p.x / size.x, which = float(i) * 31.0, wrap = 512.0 / size.x;
        column += 0.9 * noise(vec2(column, which + 7.0), wrap);
        float own = mod(floor(column), wrap), row = p.y / size.y + 9.0 * hash(vec2(own, 3.0 + which));
        row += 0.9 * noise(vec2(row, own + which), 4096.0);
        vec2 in_ = vec2(fract(column), fract(row)), edge = min(in_, 1.0 - in_) * size, block = vec2(own, floor(row) + which);
        // Most cracks are shallow. Those across are finer than those down.
        float stands = hash(block), deep = hash(block + 9.0), wide = (i == 0 ? 0.9 : 0.5) * (0.4 + 0.6 * deep);
        float crack = max(1.0 - smoothstep(0.0, wide, edge.x), (1.0 - smoothstep(0.0, 0.5 * wide, edge.y)) * 0.7) * smoothstep(0.15, 0.85, deep);
        sum += vec2(0.7 * stands - 0.8 * crack, hash(block + 17.0) - 0.5 + 0.5 * (in_.x - 0.5) - 0.3 * (in_.y - 0.5) - 0.9 * crack) * (i == 0 ? 1.0 : 0.42);
    }
    // It was laid down in thin layers.
    return sum + vec2(0.30, 0.22) * (noise(p * vec2(0.5, 3.4), 256.0) - 0.5) + vec2(0.18, 0.16) * (noise(p * vec2(1.75, 2.1), 896.0) - 0.5);
}

// Heads of leaves, large ones and small ones.
float bush(vec2 p) { return 0.62 * billow(vec3(p / 16.0, 0.37)) + 0.38 * billow(vec3(p.x + p.y, p.y - p.x, 6.5) / 8.0); }

// How much of a place is ground, out of the dots around it. Their light is the light on whole boulders, and its own relief adds
// the rest. c: its light. hazy: how much of what lies around is haze.
float ground(vec2 at, out vec3 c, out float hazy)
{
    vec2 dots = at - 0.5;
    for (int i = 0; i < 2 * once(); i++) {
        vec2 p = at / (i == 0 ? 32.0 : 12.8);
        dots += (vec2(billow(vec3(p, 0.37)), billow(vec3(p.yx, 0.81))) - 0.6) * (i == 0 ? 2.2 : 1.1);
    }
    float all = 0.0001, solid = 0.0, dark = 0.0, rock = 0.0001, dusk = 0.0, leaves = 0.0001, pool = 0.0, foam = 0.0, stones = 0.0001, haze = 0.0;
    ivec2 corner = ivec2(floor(dots)) - 3;
    for (int i = 0; i < 64 * once(); i++) {
        ivec2 p = corner + ivec2(i % 8, i / 8);
        vec4 its = dot_(p);
        int k = kind(its);
        // What stands on the ground doesn't say where it ends.
        if (k > NONE && k < ROCK) continue;
        vec2 off = vec2(p) - dots;
        float far = dot(off, off), weight = exp(-far * 0.72);
        all += weight;
        if (k == HAZE) haze += weight;
        if (k == NONE || k > PLAIN) continue;
        solid += weight;
        if (k == ROCK) { float broad = exp(-far * 0.24); stones += weight; rock += broad; dark += light(its) * broad; }
        if (k == LEAVES) { leaves += weight; dusk += light(its) * weight; }
        if (k == POOL) pool += weight;
        if (k == FOAM) foam += weight;
    }
    // How high it stands here, and a little nearer to the sun.
    float there = solid / all, b[2];
    vec2 h[2];
    for (int i = 0; i < 2 * once(); i++) {
        vec2 near = at + SUN * 0.4 * float(i);
        b[i] = bush(near);
        if (there > 0.1) h[i] = relief(near);
    }
    hazy = haze / all;
    c = vec3(0.0);
    if (there < 0.1) return 0.0;
    float stone_ = (dark / rock - 1.4) * 1.35 + 1.5 + (h[0].x - h[1].x) * 1.5 + h[0].y * 1.5;
    // Rain has left dark streaks on it.
    c = sandstone(stone_ + extra(at) - 1.1 * smoothstep(0.55, 0.85, noise(vec2(at.x * 0.9375, at.y * 0.07), 480.0)));
    float share = leaves / (leaves + stones), green = dusk / leaves + (b[0] - b[1]) * 3.0 + (b[0] - 0.55) * 1.6;
    float grown = cover((share - 0.5 + (b[0] - 0.6) * 0.5) * 2.4, uTexel);
    c = mix(c * (1.0 - 0.5 * smoothstep(0.2, 0.5, share)), leaf(green), grown);
    float water = pool + foam, wet = cover((water / solid - 0.5) * 2.4, uTexel);
    vec3 its = mix(vec3(0.020, 0.420, 0.560), vec3(0.110, 0.780, 0.800), noise(at * vec2(0.21875, 1.6), 112.0));
    c = mix(c, mix(its, vec3(0.92, 0.98, 1.0), smoothstep(0.3, 0.6, foam / max(water, 0.001))), wet);
    return cover((there - 0.5 + grown * (b[0] - 0.6) * 0.4) * 2.4, uTexel);
}
