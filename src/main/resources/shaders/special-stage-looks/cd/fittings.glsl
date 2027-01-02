// The fittings of CdCourse.Part. Dimensions are in map dots, measured from the
// middle of the stamp, turned into the orientation in which its art was drawn.
const int GRATE = 8, SLOTS = 9, DRAIN = 10, LID = 11, HALF_GRATE = 12,
          JOINT = 13, QUAY = 14, SLOT = 15, STRIPES = 16, ROLLERS = 17, END = 18, CHANNEL = 19,
          NOTCH = 20, CLAMP = 21, RAM = 22, VENT = 23, RIM = 24, TRUSS = 25, GIRDER = 26, BRACKET = 27,
          LADDER = 28, PLATE = 29, FLUTE = 30, TREAD = 31, PAIR = 32;

float rounded(vec2 p, vec2 extent, float radius)
{
    vec2 d = abs(p) - extent + radius;
    return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - radius;
}

mediump float edgeOf(vec2 p, vec2 halfSize, float radius)
{
    return cover(-rounded(p, halfSize, radius), pixel);
}

// How far down a hole the line of sight meets the far wall. The order
// matters at a corner since only one side can be in the light.
vec2 walls(vec2 p, vec2 halfSize, vec2 slope)
{
    return (halfSize - p * sign(slope)) / max(abs(slope), 0.0001);
}

void cut(inout mediump vec3 colour, vec2 p, vec2 extent, float radius, float depth, float lip,
         vec2 slope, vec2 sun, mediump vec3 base)
{
    float d = rounded(p, extent, radius);
    colour *= 1.0 + 0.18 * cover(lip - d, pixel);
    if (d >= pixel) return;
    vec2 limits = walls(p, extent, slope);
    float z = min(limits.x, limits.y);
    mediump float edge = z < depth ? 0.48 - 0.20 * z / depth : 0.25;
    mediump float light = edgeOf(p + (slope + sun) * min(z, depth), extent, radius);
    mediump float facing = limits.x < limits.y ? -sign(slope.x) * sun.x : -sign(slope.y) * sun.y;
    mediump float shade = edge + light * (z < depth ? max(facing, 0.0) : 0.64);
    colour = mix(colour, base * shade, cover(-d, pixel));
}

void grate(inout mediump vec3 colour, vec2 p, vec2 extent, vec2 slope, float low, mediump float chip)
{
    float d = rounded(p, extent, 0.8);
    if (d < pixel) {
        vec2 hit = walls(p, extent, slope);
        float z = min(hit.x, hit.y) / low;
        mediump vec3 inside = vec3(0.027, 0.03, 0.036) * (1.0 - smoothstep(0.0, 30.0, z))
                * (1.0 + 0.6 * step(0.5, fract(z / 6.0)));
        if (z > 30.0) inside = 0.006 + lin(uLamp) * 0.065;
        vec2 q = vec2(p.x + p.y, p.x - p.y) * 0.7071;
        vec2 run = vec2(slope.x + slope.y, slope.x - slope.y) * (1.6 * 0.7071 * low);
        vec2 bar = abs(mod(q, 5.0) - 2.5);
        vec2 wall = min(abs(mod(q + run, 5.0) - 2.5), abs(mod(q + run * 0.5, 5.0) - 2.5));
        inside = mix(inside, vec3(0.095, 0.10, 0.115), cover(0.54 - min(wall.x, wall.y), pixel));
        inside = mix(inside, vec3(0.43, 0.45, 0.48) * (1.0 + 0.2 * chip), cover(0.56 - min(bar.x, bar.y), pixel));
#ifdef GRANITE
        // At speed the pixel crosses the bright edge of a bar and sees
        // into the dark shaft in one exposure. Keep the frame itself sharp.
        inside = mix(inside, vec3(0.18, 0.19, 0.21), 0.68 * smoothstep(0.35, 1.82, length(longer)));
#endif
        colour = mix(colour, inside, cover(-d, pixel));
    }
    colour = mix(colour, mix(lin(uStone), vec3(0.36), 0.6), cover(0.88 - abs(d - 0.7), pixel));
}

mediump vec3 fitting(int kind, int angle, vec2 p, vec2 slope, float low, mediump float chip, mediump vec3 colour)
{
    vec2 flip = vec2((angle & 4) == 0 ? 1.0 : -1.0, 1.0);
    vec2 c = turn((mod(p, 32.0) - 16.0) * flip, angle & 3);
    vec2 run = turn(slope * flip, angle & 3);
    vec2 sun = turn(SUN.xy / SUN.z * flip, angle & 3);
    mediump vec3 steel = mix(lin(uStone), vec3(0.33, 0.34, 0.36), 0.54) * (1.0 + 0.22 * chip);
    if (kind == GRATE) {
        grate(colour, c, vec2(14.4), run, low, chip);
#if defined(STAGE_1) || defined(GRANITE)
    } else if (kind == SLOTS) {
#ifdef GRANITE
        mediump vec3 plate = colour;
#endif
        cut(colour, vec2(mod(c.x, 8.0) - 4.0, c.y), vec2(2.35, 13.2), 1.6, 2.8 * low,
                0.8, run, sun, mix(lin(uShade), vec3(0.085), 0.25) * (0.9 + 0.3 * chip));
#ifdef GRANITE
        // A row of four openings. Only motion across the slots costs contrast.
        float runAcross = abs(turn(longer * flip, angle & 3).x);
        colour = mix(colour, plate * 0.55, 0.59 * smoothstep(0.34, 1.72, runAcross));
#endif
#endif
#ifdef STAGE_2
    } else if (kind == END || kind == CHANNEL) {
        // A narrow blue trough below a rolled steel lip. The straight
        // pieces meet the rounded ends without an edge across the trough.
        vec2 off = c - vec2(0.0, kind == END ? 21.0 : 0.0);
        vec2 size = vec2(6.6, 32.0);
        float d = rounded(off, size, 6.6);
        colour = mix(colour, steel * (0.55 + 0.52 * sign(off.x) * sun.x), cover(1.6 - d, pixel));
        cut(colour, off, size, 6.6, 2.2 * low, 0.55, run, sun, vec3(0.012, 0.048, 0.88));
        colour += vec3(0.008, 0.034, 0.22) * cover(-1.0 - d, pixel);
    } else if (kind == ROLLERS) {
        // Two long bevels between the four treads down either side.
        vec2 off = vec2(abs(c.x), c.y);
        bool tread = off.x > 8.0;
        if (tread) off.y = mod(off.y + 4.0, 8.0) - 4.0;
        off.x -= tread ? 12.0 : 4.5;
        vec2 size = vec2(3.2, tread ? 3.2 : 15.0);
        float d = rounded(off, size, tread ? 0.8 : 2.7);
        mediump float light = 0.72 + 0.39 * smoothstep(-3.2, 1.6, off.x * sign(c.x) * sun.x);
        colour = mix(vec3(0.03, 0.034, 0.048), steel * light, cover(-d, pixel));
        colour += 0.29 * cover(0.54 - abs(d + 0.9), pixel) * smoothstep(0.0, 1.6, -off.y);
#elif defined(STAGE_1)
    } else if (kind == DRAIN) {
        colour = mix(colour, steel * 0.9, cover(8.2 - abs(c.x), pixel));
        cut(colour, vec2(c.x, mod(c.y, 4.0) - 2.0), vec2(6.9, 0.95), 0.35, 5.0 * low, 0.3, run, sun, vec3(0.022));
    } else if (kind == JOINT) {
        cut(colour, c, vec2(0.75, 20), 0.1, 2.0 * low, 0.7, run, sun, vec3(0.03));
        cut(colour, c + vec2(1.6, 0.5), vec2(2.5, 6.2), 0.8, 3.5 * low, 0.8, run, sun, vec3(0.02));
    } else if (kind == SLOT) {
        cut(colour, c - vec2(0.0, 0.3), vec2(14.2, 2.2), 0.6, 4.5 * low, 0.8, run, sun, vec3(0.018));
    } else if (kind == STRIPES) {
        float lane = c.x - 8.6;
        float stripe = abs(mod(abs(c.y) + lane * 0.95 - 3.5, 16.0) - 8.0);
        mediump vec3 warning = mix(vec3(0.03), lin(uYellow) * vec3(0.94, 0.8, 1.0), cover(4.0 - stripe, pixel));
        colour *= 1.0 - 0.62 * exp(-max(-lane, 0.0) * 1.4);
        colour = mix(colour, warning * (1.0 + 0.16 * chip), cover(lane, pixel));
        float brace = max(max(abs(c.y) - 6.6, -0.2 - c.x), max(abs(c.y) * 0.45 - c.x * 0.89 - 1.65, c.x - 8.4));
        float bolt = length(vec2(c.x - 4.4, abs(c.y) - 12.6)) - 1.7;
        float d = min(brace, bolt);
        colour *= 1.0 - 0.65 * exp(-max(0.0, d) * 1.5);
        colour = mix(colour, steel * (0.76 + 0.48 * smoothstep(-1.45, -0.2, d)), cover(-d, pixel));
    } else if (kind == HALF_GRATE) {
        grate(colour, c + vec2(7.0, 0.0), vec2(6.6, 14.4), run, low, chip);
#else
    } else if (kind == NOTCH) {
        // A shallow socket on the edge of a slab, flanked by two pins.
        vec2 off = c - vec2(0.0, 23.2);
        float w = 7.3 + 0.73 * clamp(c.y - 10.0, 0.0, 4.0);
        cut(colour, off, vec2(w, 13.5), 1.2, 4.5 * low, 0.62, run, sun, vec3(0.025));
        float pin = length(vec2(abs(c.x) - 13.4, c.y - 11.5));
        colour = mix(colour, vec3(0.76 - 0.68 * smoothstep(0.52, 0.98, pin)), cover(1.1 - pin, pixel));
#ifdef GRANITE
    } else if (kind == RIM || kind == STRIPES) {
        // One continuous warning band around the two outside corners.
        float d = (kind == RIM ? c.y : min(c.x, c.y)) + 8.0;
#else
    } else if (kind == RAM || kind == VENT || kind == RIM) {
        float d = c.y + 8.0;
#endif
        float stripe = abs(mod(c.x + d + 4.0, 16.0) - 8.0);
        mediump vec3 yellow = lin(uYellow) * vec3(0.95, 0.80, 1.0);
        mediump vec3 warning = mix(vec3(0.024), yellow, cover(4.0 - stripe, pixel));
        colour = mix(colour, warning * (1.0 + 0.22 * chip), cover(-d, pixel));
        colour = mix(colour, steel * (1.0 - 0.62 * sign(d)), cover(0.9 - abs(d), pixel));
#ifdef GRANITE
        float pin = length(vec2(mod(c.x, 16.0) - 8.0, c.y + 5.4));
        if (kind == STRIPES) pin = min(pin, length(vec2(c.x + 5.4, c.y - 8.0)));
        colour = mix(colour, vec3(0.57 - 0.49 * smoothstep(0.37, 0.94, pin)), cover(1.2 - pin, pixel));
    } else if (kind == RAM || kind == VENT) {
        // A plate over a pair of louvres, or the press with its ribbed
        // rams, a blue indicator and a lug that runs in the middle.
        bool press = kind == RAM;
        vec2 q = c + vec2(0.0, press ? 0.0 : 9.0);
        vec2 size = press ? vec2(6.4, 6.4) : vec2(14.5, 6.5);
        vec2 r = vec2(abs(c.x), c.y);
        vec2 vents = r - (press ? vec2(11.0, 0.0) : vec2(10.3, 7.6));
        float socket = rounded(vents, press ? vec2(4.7, 6.6) : vec2(5.3, 8.2), 0.7);
        float band = mod(vents.y + 2.0, 4.0) - 2.0;
        mediump float shine = smoothstep(-1.5, 1.32, -band) * cover(1.63 - abs(band), pixel);
        mediump float ridge = mix(0.37, shine, detail);
        colour = mix(colour, steel * (0.11 + 1.8 * ridge), cover(-socket, pixel));
        if (press) {
            float guide = rounded(q + vec2(0.0, 5.6), vec2(3.3, 9.9), 1.0);
            colour = mix(colour, steel * 0.14, cover(-guide, pixel));
            colour = mix(colour, lin(uStud) + 0.08, cover(-guide - 1.36, pixel));
        }
        float panel = rounded(q, size, press ? 2.1 : 0.85);
        colour = mix(colour, vec3(0.026), cover(1.4 - panel, pixel));
        colour = mix(colour, steel * (0.70 + 0.68 * smoothstep(-1.8, 0.0, panel)), cover(-panel, pixel));
        float pin = length(abs(q) - size + 2.3);
        colour = mix(colour, vec3(0.83 - 0.76 * smoothstep(0.43, 0.92, pin)), cover(1.06 - pin, pixel));
#else
        if (kind == VENT) {
            vec2 q = c - vec2(0.0, -1.0);
#ifdef STAGE_4
            grate(colour, q + vec2(0.0, 3.6), vec2(7.5, 3.0), run, low, chip);
#else
            if (abs(q.y) < 4.5) cut(colour, vec2(q.x, mod(q.y + 1.5, 3.0) - 1.5), vec2(7.6, 0.82),
                    0.52, 3.2 * low, 0.35, run, sun, vec3(0.034));
#endif
        } else if (kind == RAM) {
            vec2 q = c - vec2(0.0, 4.0);
            cut(colour, q, vec2(6.3, 10.4), 1.6, 3.4 * low, 1.0, run, sun, vec3(0.024));
            mediump float shine = exp(-0.48 * abs(q.x + 1.9));
            colour = mix(colour, steel * (0.43 + 1.52 * shine), edgeOf(q, vec2(3.8, 8.0), 1.5));
            colour = mix(colour, steel * (0.48 + 0.72 * shine), edgeOf(q + vec2(0, 8), vec2(8.8, 3.8), 1.6));
        } else {
            float pin = length(vec2(mod(c.x, 8.0) - 4.0, c.y + 4.8));
            colour = mix(colour, steel * (1.9 - 1.7 * smoothstep(0.5, 1.0, pin)), cover(1.2 - pin, pixel));
        }
#endif
#ifdef STAGE_5
    } else if (kind == PAIR) {
        cut(colour, vec2(mod(c.x, 16.0) - 8.0, c.y), vec2(7.05, 2.05), 0.65, 4.0 * low,
                0.60, run, sun, vec3(0.033));
    } else if (kind == HALF_GRATE) {
        grate(colour, vec2(mod(c.x, 16.0) - 8.0, c.y - 9.0), vec2(7.3, 6.0), run, low, chip);
#endif
#if defined(STAGE_4) || defined(STAGE_5)
    } else if (kind == LADDER) {
        // Two runs of rungs with a rail at either edge and a spine down
        // the middle. The next stamp continues the same dark channel.
        vec2 q = vec2(mod(c.x, 16.0) - 8.0, mod(c.y, 4.0) - 2.0);
        vec2 end = walls(q, vec2(6.6, 1.40), run);
        float toward = end.x < end.y ? sign(run.x) * sun.x : sign(run.y) * sun.y;
        mediump float side = 0.13 + max(0.0, -toward) * 0.38;
        float drop = max(0.0, min(end.x, end.y));
        mediump vec3 wall = steel * side * exp(-drop / (1.4 * low)) + 0.009;
        // A pixel travelling across the rungs can see several of them
        // during one exposure. The pair of long rails stays sharp.
        float blur = max(pixel, abs(turn(longer * flip, angle & 3).y));
        mediump float rung = cover(abs(q.y) - 1.4, blur);
        rung = mix(rung, 0.30, smoothstep(1.6, 4.0, blur));
        mediump float rail = cover(abs(q.x) - 6.6, pixel);
        steel = mix(steel, vec3(0.32, 0.35, 0.40), 0.62);
        mediump float sheen = 0.95 + 0.40 * sign(q.y) * sun.y * detail / (1.0 + blur);
        colour = mix(wall, steel * sheen, rung);
        colour = mix(colour, steel * (1.22 + 0.48 * sign(q.x) * sun.x), rail);
    } else if (kind == FLUTE || kind == TREAD) {
        // Half a pair of long recesses. Turn the other half around to
        // meet these without a joint, with or without anti-slip bars.
        vec2 off = vec2(mod(c.x, 16.0) - 8.0, c.y - 16.0);
        float d = rounded(off, vec2(5.1, 29.2), 2.3);
        mediump float light = 0.44 + 0.40 * sign(off.x) * sun.x;
        colour = mix(colour, steel * light, cover(0.77 - abs(d), pixel));
        colour *= 1.0 - 0.13 * cover(-d, pixel);
        if (kind == TREAD && off.y > -8.0) {
            float bar = abs(mod(off.y + 0.5, 2.0) - 1.0);
            colour = mix(colour, vec3(0.035), cover(0.52 - bar, pixel) * cover(-d + 0.6, pixel));
        }
    } else if (kind == PLATE) {
        vec2 off = abs(c);
        float m = max(off.x, off.y);
        vec2 normal = sign(c) * (off.x > off.y ? vec2(1, 0) : vec2(0, 1));
        mediump float face = smoothstep(2.6, 4.6, m) - smoothstep(12.5, 14.5, m);
        mediump vec3 plate = steel * (0.85 - 0.65 * face * dot(normal, sun));
        float joint = min(abs(off.x - off.y) * 0.7071, abs(m - 13.5));
        colour = mix(plate, steel * 0.12, cover(0.47 - joint, max(0.40, pixel)) * smoothstep(2.8, 3.9, m));
        colour = mix(colour, vec3(0.045), cover(1.0 - length(off - 8.2), pixel));
#elif defined(STAGE_7)
    } else if (kind == HALF_GRATE) {
        grate(colour, c - vec2(8.0, 0.0), vec2(6.8, 14.4), run, low, chip);
    } else if (kind == LADDER || kind == FLUTE) {
        bool steps = kind == LADDER;
        float period = steps ? 3.0 : 8.0;
        float line = mod(c.y + period * 0.5, period) - period * 0.5;
        float edge = steps ? max(abs(c.x) - 7.6, abs(c.y) - 9.1) : abs(c.y) - 12.0;
        float blur = max(pixel, abs(turn(longer * flip, angle & 3).y));
        mediump float groove = cover(0.63 - abs(line), blur);
        mediump float lip = cover(0.42 - abs(line - 0.95), blur);
        mediump vec3 bars = steel * (0.84 - 0.66 * groove + 0.64 * lip);
        colour = mix(colour, bars, cover(-edge, pixel));
        if (steps) colour *= 1.0 - 0.68 * cover(0.48 - abs(abs(c.x) - 7.6), pixel);
    } else if (kind == CLAMP || kind == BRACKET) {
        float radius = length(c);
        float rim = radius - (kind == CLAMP ? 11.8 : 13.9);
        colour = mix(colour, steel * 0.17, cover(0.75 - rim, pixel));
        mediump float shine = 0.84 + 0.055 * dot(c, sun) * cover(2.2 + rim, pixel);
        colour = mix(colour, steel * shine, cover(-rim, pixel));
        if (kind == CLAMP) {
            float notch = min(length(vec2(abs(c.x) - 3.1, c.y + 2.9)), length(c - vec2(0, 3.2)));
            colour = mix(colour, vec3(0.014), cover(1.2 - notch, pixel));
            float ring = radius - 8.7;
            colour *= 1.0 - 0.68 * cover(0.72 - abs(ring), pixel);
            colour += 0.18 * cover(0.42 - abs(ring - 1.1), pixel);
            float bolt = length(abs(c) - vec2(8.0, 11.5));
            colour = mix(colour, steel * (0.24 + 1.45 * smoothstep(0.58, 1.14, bolt)), cover(1.57 - bolt, pixel));
        } else {
            float ridge = min(c.y, (c.x + c.y) * 0.7071);
            colour *= 1.0 - 0.73 * cover(0.70 - abs(abs(ridge) - 2.0), pixel);
        }
    } else if (kind == TRUSS || kind == GIRDER) {
        // The apron between the row of blue studs and the platform.
        vec2 edge = vec2(abs(c.x) - 10.8, c.y - 3.0);
        vec2 off = kind == TRUSS ? vec2(edge.x, abs(edge.y + 3.7) - 2.7) : edge;
        vec2 span = kind == TRUSS ? vec2(2.65, 1.13) : vec2(1.22, 7.4);
        cut(colour, off, span, 0.48, 3.4 * low, 0.41, run, sun, vec3(0.018));
        colour *= 1.0 - 0.71 * cover(0.52 - abs(abs(c.x) - 5.8), pixel);
        if (kind == GIRDER) {
            float tie = max(abs(c.x) - 5.8, abs(c.y - 1.0) - 0.93);
            colour = mix(colour, steel * (1.1 - 0.5 * sign(c.y - 1.0)), cover(-tie, pixel));
        }
#elif defined(STAGE_3)
    } else if (kind == CLAMP) {
        vec2 off = c - vec2(0, 1.8);
        float d = rounded(off, vec2(9.6, 8.2), 2.8);
        float rib = abs(mod(off.y - 0.5, 4.2) - 2.1);
        mediump vec3 slat = steel * (0.55 + 0.95 * smoothstep(0.3, 1.35, rib));
        colour = mix(colour, slat, cover(6.1 - abs(off.y), pixel));
        colour = mix(colour, vec3(0.025), cover(-d, pixel));
        colour = mix(colour, steel * (0.54 + 0.72 * smoothstep(-0.8, 1.5, off.y)), cover(-d - 2.0, pixel));
        cut(colour, off + vec2(0, 1), vec2(5.4, 1.9), 1.1, 2.0 * low, 0.44, run, sun, vec3(0.063));
    } else if (kind == TRUSS || kind == GIRDER || kind == BRACKET) {
        // The frame around the outside of the course.
        float rail = abs(mod(c.x, 16.0) - 8.0);
        float crossbar = abs(abs(c.x) - abs(c.y)) * 0.7071;
        float tie = min(crossbar, 15.0 - max(abs(c.x), abs(c.y)));
        float bar = kind == GIRDER ? rail - 5.2 : tie - (kind == TRUSS ? 0.81 : 3.2);
        colour = mix(vec3(0.017), steel * (0.38 + 0.55 * smoothstep(-0.6, 1.7, -bar)), cover(-bar, pixel));
        if (kind == BRACKET) colour = mix(colour, lin(uLamp), cover(3.0 - length(c), pixel));
#endif
#endif
#if !defined(STAGE_2) && !defined(STAGE_4)
#ifdef GRANITE
    } else if (kind == LID || kind == PLATE) {
        vec2 off = c, size = vec2(14.6), toBolt = abs(c) - 11.6;
#else
    } else if (kind == LID || kind == QUAY) {
        // The plates set into the stone at the edge of the water have a pair
        // of bolts each. The square access covers have one in each corner.
        vec2 off = kind == LID ? c : vec2(mod(c.x, 16.0) - 8.0, c.y - 12.2);
        vec2 size = kind == LID ? vec2(14.6) : vec2(7.5, 3.3);
        vec2 toBolt = abs(off) - (kind == LID ? vec2(11.6) : vec2(5.3, 0.0));
#endif
        float d = rounded(off, size, 0.8);
        colour *= 1.0 - 0.65 * exp(-max(d, 0.0) * 1.5);
        vec2 e = abs(off) - size;
        mediump float light = dot(sign(off) * (e.x > e.y ? vec2(1, 0) : vec2(0, 1)), sun);
        colour = mix(colour, steel * (1.0 + light * smoothstep(-1.2, 0.0, d)), cover(-d, pixel));
        float bolt = length(toBolt);
        colour = mix(colour, vec3(0.04 + 0.25 * smoothstep(0.35, 0.85, bolt)), cover(0.95 - bolt, pixel));
#ifndef STAGE_1
        if (kind == LID) {
            float ring = abs(length(c) - 7.2);
            colour = mix(colour, steel * (0.15 + 1.65 * smoothstep(0.25, 0.96, ring)), cover(1.5 - ring, pixel));
        }
#endif
#endif
    }
    return colour;
}
