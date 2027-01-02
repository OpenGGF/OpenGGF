#include "cd/circuit.glsl"
uniform sampler2D uGrid, uEdges, uNatural, uReflection;
uniform vec2 uPictureSize;
uniform mediump vec3 uPool; // deep water, from the same palette as cd/sea.frag
uniform mediump vec3 uStud, uRust, uFleck, uPaver;
uniform vec3 uSweep;          // translation and turn over the shutter interval
in vec2 vScreen;
out vec4 outColour;

float pixel;
mediump float detail;
vec2 longer, shorter;
#if defined(STAGE_6) || defined(STAGE_7)
#define GRANITE
#endif
#include "cd/fittings.glsl"

// The grain moves many times its own width in one picture. Use the two
// principal axes of the pixel swept over the surface. Never smear the map.
void footprint(vec2 dx, vec2 dy, vec2 from)
{
    vec2 motion = uSweep.xy + uSweep.z * vec2(-from.y, from.x);
    float x = dot(dx * dx + dy * dy + motion * motion, vec2(1.0, -1.0)) * 0.5;
    float y = dx.x * dx.y + dy.x * dy.y + motion.x * motion.y;
    float mean = (dot(dx, dx) + dot(dy, dy) + dot(motion, motion)) * 0.5;
    float d = length(vec2(x, y));
    vec2 axis = d < 1e-7 ? vec2(1.0, 0.0) : normalize(x > 0.0 ? vec2(x + d, y) : vec2(y, d - x));
    longer = axis * sqrt(mean + d);
    shorter = vec2(-axis.y, axis.x) * sqrt(max(mean - d, 0.00001));
}

mediump vec4 grain(vec2 tile, vec2 p, float period)
{
    float step_ = (512.0 / 1152.0) / period;
    return textureGrad(uSurfaces, surfaceUV(tile, p / period), longer * step_, shorter * step_);
}

// Map a point to the square made of the four stamps meeting at the nearest
// grid corner. The extra dot around each one supplies both sides of a join.
vec4 field(vec2 p, bool paint)
{
    vec2 q = p / 32.0 + 0.5;
    vec4 tiles = texelFetch(uGrid, clamp(ivec2(q), ivec2(0), ivec2(127)), 0);
    vec2 at = floor((paint ? tiles.ba : tiles.rg) * 255.0 + 0.5);
    vec2 uv = (at * 34.0 + 1.0 + fract(q) * 32.0) / vec2(textureSize(uEdges, 0));
    return textureLod(uEdges, uv, 0.0) * 25.5 - 12.8;
}

vec2 slopeAt(vec2 p, int channel)
{
    vec2 a = vec2(0.9, 0.0);
    vec2 s = vec2(field(p + a, false)[channel] - field(p - a, false)[channel],
                  field(p + a.yx, false)[channel] - field(p - a.yx, false)[channel]);
    return s / max(length(s), 0.0001);
}

// Mip levels below a four-dot footprint already live in uDistant. Two
// samples along the sight line keep a distant stripe narrow across it.
vec4 distanceColour(vec2 p, vec2 dy, float wide, float deep)
{
    float level = max(0.0, log2(max(wide, 0.46 * deep) * 0.25));
    vec2 offset = dy * (0.25 / 4096.0);
    return (textureLod(uDistant, p / 4096.0 + offset, level)
          + textureLod(uDistant, p / 4096.0 - offset, level)) * 0.5;
}

// March only the height of each layer, in map dots. Return the first
// visible surface. The top of a kerb can hide the outer edge of a quay.
const int ROAD = 0, TOP = 1, SIDE = 2, WALL = 3, POOL = 4;
int trace(vec2 floorAt, vec2 ray, float low, out vec2 p, out float z, out vec4 shape)
{
    float travel = 1.0 / length(ray);
#ifdef STAGE_2
    vec4 at = field(floorAt, false);
#else
    z = KERB * low;
    p = floorAt - ray * z;
    shape = field(p, false);
    if (shape.r <= 0.0) return TOP;
    for (int i = 0; i < 6; ++i) {
        float step_ = max(0.03, shape.r) * travel;
        if (step_ >= z) break;
        z -= step_;
        p = floorAt - ray * z;
        shape = field(p, false);
        if (shape.r < 0.06) return SIDE;
    }
    // A grazing ray may be only a fraction closer after each step.
    // If the two ends still straddle the face, intersect the last segment.
    vec4 at = field(floorAt, false);
    if (at.r < 0.0) {
        z *= -at.r / (shape.r - at.r);
        p = floorAt - ray * z;
        shape = field(p, false);
        return SIDE;
    }
#endif
    p = floorAt;
    z = 0.0;
    shape = at;
#ifdef STAGE_2
    if (shape.b < 0.0) return TOP;
#endif
    if (shape.g >= 0.0) return ROAD;
    for (int i = 0; i < 7; ++i) {
        float step_ = max(0.03, -shape.g) * travel;
        if (step_ >= z + SEA * low) break;
        z -= step_;
        p = floorAt - ray * z;
        shape = field(p, false);
        if (shape.g > -0.06) return WALL;
    }
    at = field(floorAt + ray * (SEA * low), false);
    if (at.g > 0.0) {
        z = mix(z, -SEA * low, -shape.g / (at.g - shape.g));
        p = floorAt - ray * z;
        shape = field(p, false);
        return WALL;
    }
    z = -SEA * low;
    p = floorAt - ray * z;
    shape = at;
    return POOL;
}

mediump vec3 painted(vec2 p, vec2 ray, vec4 shape, float low, vec3 view)
{
    vec2 tile = texelFetch(uGrid, ivec2(p / 32.0) + ivec2(0, 128), 0).rg;
    int kind = int(tile.x * 255.0 + 0.5);
    vec4 marks = field(p, true);
    mediump vec4 concrete = grain(CAST, p, 64.0);
    mediump float chip = 2.0 * concrete.r - 1.0;
    mediump vec4 marksOnStone = grain(STAIN, p, 190.0) - 0.5;
    mediump float broad = marksOnStone.r, scuff = marksOnStone.g;
    mediump float shadow = 1.0 - smoothstep(-1.45, 1.45, marks.a);
    mediump vec3 stone = mix(lin(uStone), lin(uShade), shadow);
    mediump float wear = 1.0 - 0.25 * detail * smoothstep(0.1, 0.9, -chip + 1.4 * scuff);
#ifdef GRANITE
    // The crystal faces lose contrast once their own width goes by in
    // less than the shutter interval. Keep their mean tone at speed.
    chip = mix(chip, 0.145, 0.29 * smoothstep(0.42, 1.48, length(longer)));
    // Metal plates and the supports for the mechanisms are polished.
    if (kind != 0) {
        chip *= 0.14;
        concrete.gb = mix(vec2(0.5), concrete.gb, 0.25);
    }
    mediump vec3 flakes = mix(lin(uFleck), lin(uStone), shadow);
    mediump vec3 colour = mix(stone, flakes, chip) * (1.0 + 0.11 * broad + 0.07 * scuff);
    colour = max(colour, stone * 0.32);
#else
    mediump vec3 colour = stone * (1.0 + 0.16 * chip + 0.20 * broad + 0.09 * scuff);
#endif
    vec2 slab = p / 128.0 + vec2(0.0, 0.5);
    vec2 off = abs(fract(slab) - 0.5);
    float seam = (0.5 - max(off.x, off.y)) * 128.0;
    colour *= 1.0 - 0.50 * cover(0.35 - seam, max(pixel, 0.25)) * min(1.0, 0.7 / pixel);
    colour *= 1.0 + 0.18 * cover(0.35 - abs(seam - 1.0), max(pixel, 0.25)) * detail;
#ifndef PHONE
    mediump float slabTone = hash(floor(slab)) - 0.5;
    colour *= 1.0 + 0.09 * slabTone + 0.25 * marksOnStone.a - 0.30 * detail * smoothstep(0.10, 0.42, marksOnStone.b);
#endif
    mediump vec3 white = vec3(0.76, 0.76, 0.73) * wear * (1.0 + 0.10 * chip);
    mediump vec3 yellow = mix(lin(uYellow), lin(uAmber), shadow) * vec3(0.92, 0.80, 1.0) * wear;
#ifdef GRANITE
    white *= 1.0 - 0.37 * shadow;
#endif
    colour = mix(colour, white, cover(-marks.r, pixel));
#ifndef STAGE_6
    colour = mix(colour, yellow, cover(-marks.g, pixel));
#endif
#ifdef STAGE_5
    // The deck's engraved traces have a bright lip and a narrow dark bed.
    colour *= 1.0 + 0.36 * cover(0.48 - abs(marks.b - 0.62), max(pixel, 0.40)) * detail;
    colour = mix(colour, lin(uShade) * 0.40, cover(0.28 - marks.b, max(0.48, pixel)));
#else
    colour = mix(colour, vec3(0.028, 0.026, 0.021), cover(-marks.b, pixel));
#endif
    mediump vec3 n = normalize(vec3((concrete.gb - 0.5) * 1.1 * detail, 1.0));
    colour *= 0.34 + 0.94 * max(dot(n, SUN), 0.0);
    colour += 0.035 * pow(max(dot(n, normalize(SUN - view)), 0.0), 18.0);
    if (kind >= GRATE) colour = fitting(kind, int(tile.y * 255.0 + 0.5), p, ray, low, chip, colour);
    if (kind > 0 && kind < GRATE) colour *= 0.3;
    colour *= 1.0 - 0.45 * exp(-max(shape.r, 0.0) / (1.6 * low + 0.2)) * detail;
#ifdef STAGE_5
    // Let the shadow at the foot of the lip cover one screen pixel.
    colour = mix(lin(uRust) * 0.038, colour, smoothstep(0.0, 1.45 * pixel, shape.r));
#elif defined(STAGE_6)
    colour = mix(lin(uPaver) * 0.09, colour, smoothstep(0.0, 1.45 * pixel, shape.r));
#endif
    return colour;
}

#ifdef STAGE_2
// The gravel bed is a little below the concrete. Its edge can hide the
// first pebbles and casts a short shadow even where the bed is level.
mediump vec3 gravel(vec2 p, vec2 ray, float bank, float low)
{
    vec2 sink = ray * (1.1 * low);
    mediump vec4 pebble = grain(ROUGH, p + sink * 0.5, 64.0);
    vec2 bed = p + sink * (1.0 - pebble.a * detail);
    pebble = grain(ROUGH, bed, 64.0);
    mediump vec3 own = lin(textureLod(uNatural, p / 4096.0, 0.0).rgb);
    mediump float tone = mix(0.64, pebble.r, detail);
    mediump vec3 n = normalize(vec3((pebble.gb - 0.5) * 2.3 * detail, 1.0));
    mediump float edge = smoothstep(0.0, 3.0, bank);
    mediump vec3 pebbles = own * mix(vec3(0.20, 0.22, 0.20), vec3(2.42, 2.33, 2.09), tone * tone);
    pebbles *= (0.43 + 0.98 * max(0.0, dot(n, SUN))) * (0.62 + 0.38 * edge);
    if (bank < 3.0) {
        float side = field(bed, false).b;
        pebbles = mix(pebbles, lin(uShade) * 0.42, cover(side, pixel));
    }
    return pebbles;
}
#elif defined(STAGE_5)
// On the city course a meadow's worth of storage holds the profiles of
// the pipework. Leave two dots of gutter on all sides in the mip levels.
mediump vec4 section(vec2 tile, vec2 q, float level)
{
    return textureLod(uSurfaces, tile + clamp(q, -16.0, 16.0) * (3.5 / 1152.0), level);
}

mediump vec3 raised(int part, vec2 p, vec2 ray, vec4 shape, float z, float low)
{
    mediump vec3 fleck = grain(CAST, p, 29.0).rgb - 0.5;
    mediump float grit = fleck.r;
    mediump vec3 rust = lin(uRust);
    if (part == SIDE) {
        vec2 face = slopeAt(p, 0);
        mediump float edge = smoothstep(0.0, 0.9, z / (KERB * low));
        return rust * (0.16 + 0.69 * max(0.0, dot(face, SUN.xy))) * (0.32 + 0.66 * edge + 0.18 * grit);
    }
    ivec3 info = ivec3(texelFetch(uGrid, ivec2(p / 32.0) + ivec2(0, 128), 0).rgb * 255.0 + 0.5);
    vec2 tile = (vec2(672.0, 96.0) + 128.0 * vec2(info.z & 3, info.z >> 2)) / 1152.0;
    vec2 flip = vec2((info.y & 4) == 0 ? 1.0 : -1.0, 1.0);
    vec2 q = turn((mod(p, 32.0) - 16.0) * flip, info.y & 3);
    vec2 face = q;
    vec2 slope = turn(ray * flip, info.y & 3);
    // Follow the view through the gaps and interpolate the crossing.
    // Fade the displacement out before a single stride could skip a pipe.
    float level = clamp(log2(max(pixel, 0.28 * length(longer)) * 3.5), 0.0, 3.0);
    float room = 16.0 - max(abs(q.x), abs(q.y));
    vec2 step_ = slope * (low * KERB * detail * smoothstep(0.0, 4.0, room) / (6.0 + length(ray)));
    float before = 1.0 - textureLod(uSurfaces, tile + q * (3.5 / 1152.0), level).a;
    for (int i = 1; i <= 6; ++i) {
        float gap = (1.0 - float(i) / 6.0) - section(tile, q + step_, level).a;
        if (gap <= 0.0) {
            q += step_ * (before / max(0.001, before - gap));
            break;
        }
        q += step_;
        before = gap;
    }
    mediump vec4 panel = section(tile, q, level);
    vec2 across = turn(panel.gb * 2.0 - 1.0, (-info.y) & 3) * flip;
    mediump float patina = info.z >= 8 ? 1.0 : 0.27;
    mediump vec3 n = normalize(vec3(across + fleck.gb * (0.92 * patina), sqrt(max(0.014, 1.0 - dot(across, across)))));
    mediump float lit = max(dot(n, SUN), 0.0), height = panel.a;
    mediump vec3 own = lin(textureLod(uNatural, p / 4096.0, 0.0).rgb);
    mediump vec3 paint = mix(own * 1.36, rust * 1.2, 0.45) * vec3(1.0, 0.76, 0.58);
    mediump float wear = grain(STAIN, p, 36.0).g - 0.5;
    paint *= 1.0 + patina * (1.4 * wear + 0.52 * grit);
    mediump vec3 metal = mix(paint, vec3(0.47, 0.49, 0.55), panel.r);
    mediump float hot = max(0.0, dot(n, normalize(SUN - normalize(vec3(ray, -1.0)))));
    metal *= (0.30 + 0.92 * lit) * (0.10 + 1.2 * height + 0.43 * grit);
    metal += (0.10 + 0.38 * panel.r) * pow(hot, 19.0) * detail;
    metal = metal * smoothstep(0.01, 0.48, height) + vec3(0.009, 0.006, 0.008);
    if (info.z == 2 || info.z == 3) {
        // Keep the milled edge circular up close, even between two texels.
        bool glass = info.z == 2;
        vec2 hub = glass ? face + vec2(5, 2) : face;
        float r = length(hub), gap = r - (glass ? 4.8 : 7.2);
        mediump float light = 0.46 - 0.26 * clamp(hub.y / 7.2, -1.0, 1.0) + 0.23 * grit;
        metal = mix(metal, vec3(0.032), cover(1.4 - abs(gap), pixel));
        metal = mix(metal, vec3(light), cover(0.65 - abs(gap - 1.0), pixel));
        metal = mix(metal, vec3(light * 0.83 + 0.15), cover(-gap - 0.46, pixel));
        if (glass) metal = mix(metal, lin(uStud) + 0.08, cover(1.84 - r, pixel));
        else metal *= 1.0 - 0.89 * cover(-rounded(hub, vec2(3.2, 0.85), 0.55), pixel);
    } else if (info.z == 11) {
        // The curved rim around the landing pad crosses four different
        // stamps. Follow the edge of the deck through all four.
        float d = min(2.6, abs(shape.r + 2.6));
        metal = mix(metal, rust * (1.53 - 0.44 * d + 0.5 * grit), cover(5.0 + shape.r, pixel));
    }
    return metal;
}
#elif defined(STAGE_6)
// Square pavers with an enamel face, a recessed joint all around
// and a small brass stud at each corner. The paving follows the
// disc's curved border, including its narrow cuts through a block.
mediump vec3 raised(int part, vec2 p, vec2 ray, vec4 shape, float z, float low)
{
    vec4 marks = field(p, true);
    mediump float shadow = 1.0 - smoothstep(-0.7, 0.6, marks.a - max(0.0, 0.6 + shape.r));
    mediump vec3 green = lin(uPaver) * (1.0 - 0.6 * shadow);
    mediump vec3 gold = mix(lin(uYellow), lin(uAmber), shadow) * vec3(0.92, 0.82, 1.0);
    mediump vec3 face = mix(green, gold, cover(0.65 - marks.g, max(pixel, 0.58)));
    if (part == SIDE) {
        vec2 dir = slopeAt(p, 0);
        return face * (0.23 + 0.74 * max(0.0, dot(dir, SUN.xy))) * (0.26 + 0.72 * z / (KERB * low));
    }
    vec2 q = mod(p, 16.0) - 8.0;
    float rim = max(abs(q.x), abs(q.y)) - 7.35;
    vec2 n = abs(q.x) > abs(q.y) ? vec2(sign(q.x), 0.0) : vec2(0.0, sign(q.y));
    if (shape.r > rim) {
        rim = shape.r;
        n = slopeAt(p, 0);
    }
    mediump float chip = grain(STAIN, p, 37.0).g - 0.5;
    mediump float light = dot(n, SUN.xy);
    mediump vec3 bevel = mix(face, gold, 0.21) * (0.97 + 0.66 * light);
    mediump vec3 tile = mix(face * (1.0 + 0.37 * chip), bevel, cover(rim + 1.18, pixel));
    float pin = length(abs(q) - 6.4);
    tile = mix(tile, gold * (1.25 + light), cover(0.64 - pin, pixel) * detail);
    return mix(tile, green * 0.18, cover(rim, pixel));
}
#else
mediump vec3 raised(int part, vec2 p, vec2 ray, vec4 shape, float z, float low)
{
    mediump vec3 own = lin(textureLod(uNatural, p / 4096.0, 0.0).rgb);
    vec4 marks = field(p, true);
    mediump float shadow = 1.0 - smoothstep(-1.4, 1.4, marks.a);
    mediump vec3 paint = mix(lin(uYellow), lin(uAmber), shadow) * vec3(0.94, 0.80, 1.0);
#ifdef STAGE_7
    // The grass turns are edged like a racetrack. The other rails have
    // blue glass insets, even on the diagonal corners of the platforms.
    // Continue the nearer ink over the rolled edge and down the side.
    mediump float stripe = 1.0 - smoothstep(1.5, 3.0, min(marks.r, marks.b));
    mediump vec3 band = mix(vec3(0.84), lin(uRed), cover((marks.r - marks.b) * 0.5, pixel));
    paint = mix(paint, band * (1.0 - 0.52 * shadow), stripe);
    float stud = -marks.g;
    paint = mix(paint, vec3(0.015), cover(stud + 0.62, pixel));
    paint = mix(paint, lin(uStud) + 0.08, cover(stud + 0.18, pixel));
    own = lin(uLamp) * vec3(0.54, 0.68, 0.68) * (1.0 - 0.45 * shadow);
#endif
    if (part == SIDE) {
        vec2 outward = slopeAt(p, 0);
        float f = z / (KERB * low);
        vec3 n = normalize(vec3(outward, 0.25 + 1.2 * smoothstep(0.6, 1.0, f)));
        mediump vec3 side = shape.b < 0.5 ? own * 0.6 : mix(vec3(0.095, 0.078, 0.045), paint, 0.56 + 0.42 * f);
        return side * (0.5 + 0.5 * f) * (0.34 + 0.94 * max(0.0, dot(n, SUN)));
    }
    mediump float broad = grain(STAIN, p, 190.0).r - 0.5;
    mediump vec3 turf = vec3(0.0);
    mediump float grass = 0.0;
    if (shape.b < 2.1 + pixel) {
#if defined(STAGE_3) || defined(STAGE_4)
        const float reach = 1.08, period = 39.0;
#else
        const float reach = 2.2, period = 64.0;
#endif
        mediump vec4 blade = grain(ROUGH, p, period);
        vec2 lift = ray * reach * low * detail;
        blade = grain(ROUGH, p - lift * (blade.a - 0.15), period);
#ifndef PHONE
        blade = grain(ROUGH, p - lift * (blade.a - 0.15), period);
#endif
        grass = cover((blade.a - 0.35) * (reach + 0.2) * detail - shape.b, pixel);
        mediump float tip = mix(0.62, blade.r, detail);
        mediump vec3 n = normalize(vec3((blade.gb - 0.5) * 1.6 * detail, 1.0));
        mediump float light = (0.34 + 0.94 * max(dot(n, SUN), 0.0)) * (0.55 + 0.45 * smoothstep(0.0, 0.55, blade.a));
        turf = own * mix(vec3(0.20, 0.25, 0.32), vec3(2.6, 2.45, 1.52), 1.15 * tip * tip);
        turf *= (1.0 + 0.44 * broad) * light * (0.52 + 0.48 * smoothstep(0.2, 3.5, -shape.b));
#ifdef STAGE_4
        // The mower ran diagonally, in eight-dot squares. The light
        // diamonds occupy 24 of the 64 dots. At speed blend back to
        // that mean over the same swept footprint as the blades.
        vec2 cut = abs(mod(p + 4.0, 8.0) - 4.0);
        float sweep = length(longer);
        mediump float check = cover((3.5 - cut.x - cut.y) * 0.7071, max(pixel, 0.65 * sweep));
        turf *= mix(0.46 + 1.44 * check, 1.0, smoothstep(1.8, 5.6, sweep));
#endif
        if (grass >= 1.0) return turf;
    }
    vec2 outward = slopeAt(p, 0);
    mediump float bevel = exp(-abs(shape.r) * 1.15), chip = 2.0 * grain(CAST, p, 64.0).r - 1.0;
    mediump float wear = smoothstep(0.35, 0.95, -chip * 0.6 + 1.5 * broad + 0.55 * bevel) * detail;
    mediump vec3 kerb = mix(paint * (1.0 + 0.10 * chip + 0.15 * broad), lin(uStone) * 0.8, 0.55 * wear);
    vec3 n = normalize(vec3(outward * bevel * 1.3, 1.0));
    float along = abs(outward.x) > abs(outward.y) ? p.y : p.x;
    float joint = abs(mod(along + 12.0, 24.0) - 12.0);
    kerb *= 1.0 - 0.48 * cover(0.18 - joint, max(pixel, 0.3)) * detail;
#ifdef STAGE_4
    float lamp = -marks.r;
    kerb = mix(kerb, vec3(0.024), cover(0.84 + lamp, pixel));
    kerb = mix(kerb, lin(uStud) + 0.07, cover(0.12 + lamp, pixel));
#endif
    return mix(kerb * (0.34 + 0.94 * max(0.0, dot(n, SUN))), turf, grass);
}
#endif

#ifdef STAGE_7
// One two-dot cross in each stamp. Broaden each arm separately over
// the moving footprint. The two halves of the cubic together integrate
// to one radius, so a softened line still has two dots' worth of light.
mediump float poolGrid(vec2 p)
{
    vec2 width = max(vec2(pixel), sqrt(longer * longer + shorter * shorter));
    vec2 radius = clamp(width * 4.0, 2.0, 16.0);
    vec2 d = abs(mod(p, 32.0) - 16.0);
    vec2 line = (2.0 / radius) * (1.0 - smoothstep(vec2(0.0), radius, d));
    return line.x + line.y - line.x * line.y;
}
#endif

mediump vec3 quay(vec2 p, float z, float low, vec3 view)
{
    vec2 inward = -slopeAt(p, 1);
    float depth = -z / low, f = depth / SEA;
    float along = abs(inward.x) > abs(inward.y) ? p.y : p.x;
#ifdef STAGE_7
    // A rolled steel tray on flanged feet. Between the feet the grid
    // continues under the platform, in the shadow of the overhang.
    vec2 ray = -view.xy / view.z;
    vec2 under = p + ray * ((SEA - depth) * low + 12.0 / max(1.0, length(ray) / 1.5));
    mediump vec3 dark = mix(lin(uPool) * 0.24, vec3(0.16), poolGrid(under));
    float leg = mod(along, 32.0) - 16.0;
    float flange = smoothstep(1.7, 2.1, abs(depth - 5.25));
    float radius = 3.1 + 1.55 * flange;
    float t = clamp(leg / radius, -1.0, 1.0);
    mediump vec3 metal = mix(lin(uStone), vec3(0.36, 0.43, 0.46), 0.53);
    mediump vec3 foot = metal * (0.16 + 0.58 * sq(1.0 - abs(t + 0.32)) + 0.42 * flange);
    foot *= (0.4 + 0.6 * smoothstep(2.1, 5.5, depth)) * (1.0 - 0.63 * smoothstep(7.6, SEA, depth));
    mediump vec3 gap = mix(dark, foot, cover(radius - abs(leg), pixel));
    mediump float light = 0.44 + 0.70 * max(0.0, dot(inward, SUN.xy));
    mediump vec3 lip = metal * light * (0.35 + 0.92 * cover(1.5 - depth, pixel / low));
    return mix(gap, lip, cover(2.55 - depth, pixel / low));
#else
    mediump float streak = grain(STAIN, vec2(along, depth * 0.17), 23.0).r - 0.5;
    mediump float chip = grain(CAST, vec2(along, depth), 48.0).r - 0.5;
    mediump float groove = cover(0.45 - abs(depth - 4.6), pixel / low);
    mediump float joint = cover(0.45 - abs(mod(along + 16.0, 32.0) - 16.0), pixel);
    mediump vec3 c = mix(lin(uStone) * 0.62, lin(uShade) * 0.55, 0.35 + 0.5 * f) * (1.0 + 0.4 * chip + 0.9 * streak);
    c *= 1.0 - 0.6 * max(groove, joint);
    c = mix(c, vec3(0.030, 0.045, 0.030), 0.75 * smoothstep(0.55, 0.95, f + 0.25 * streak));
    vec3 n = vec3(inward, 0.05);
    mediump vec3 trim = mix(lin(uStone), vec3(0.50), 0.5) * (0.85 + 0.40 * chip);
    trim *= vec3(0.5) + overhead(reflect(view, n), 0.45);
    mediump float net = grain(WAVES, vec2(along, depth * 1.6) + vec2(2.0, 3.0) * uTime, 40.0).r;
    mediump vec3 bounce = lin(textureLod(uNatural, (p + inward * 6.0) / 4096.0, 0.0).rgb)
                * (0.15 + 0.6 * sq(net)) * smoothstep(0.15, 1.0, f);
    return mix(c * (1.0 - 0.45 * f), trim, cover(1.7 - depth, pixel / low))
            * (0.34 + max(0.0, dot(n, SUN))) + bounce;
#endif
}

mediump vec3 pool(vec2 p, vec2 ray, float bank, float low, vec3 view)
{
    mediump float calm = exp(-length(p - uEye.xy) / 420.0);
    vec2 swell = grain(WAVES, p + vec2(2.0, 3.0) * uTime, 152.0).gb
               + grain(WAVES, p.yx - vec2(2.1, 0.8) * uTime, 118.0).gb - 1.0;
#ifndef PHONE
    swell += (grain(WAVES, p + vec2(-1.4, 0.86) * uTime, 49.0).gb - 0.5) * 0.35 * calm;
#endif
    swell *= mix(0.35, 1.0, calm);
    vec2 bed = p + ray * (12.0 / max(1.0, length(ray) / 1.5));
    vec2 dive = bed + swell * 6.0;
    mediump vec4 caustic = grain(WAVES, dive + 0.64 * uTime, 64.0);
    mediump float net = caustic.r;
#ifndef PHONE
    net *= 0.55 + 0.75 * grain(WAVES, dive.yx - 0.69 * uTime, 53.0).r;
#endif
    mediump vec3 deep = lin(uPool);
    mediump vec3 own = lin(textureLod(uNatural, p / 4096.0, 0.0).rgb);
#ifdef STAGE_5
    // Traffic lights in the black water beyond the barrier. Their
    // positions belong to the course, even as the reflections turn.
    vec4 lamp = field(p, true);
    mediump vec3 bottom = deep + vec3(1.0, 0.58, 0.02) * cover(-lamp.r, pixel)
            + lin(uRed) * cover(-lamp.g, pixel) + lin(uLamp) * cover(-lamp.b, pixel)
            + lin(uStud) * cover(-lamp.a, pixel);
#elif defined(STAGE_2)
    // The wide, deep channels have a dark bottom. Reflected clouds
    // and a little green light from the rails move over it.
    mediump vec3 bottom = deep * (0.84 + 0.56 * swell.x + 0.37 * net * detail);
    bottom *= 0.42 + 0.58 * smoothstep(0.0, 14.0 * low + 1.0, bank);
#elif defined(STAGE_7)
    // White joints in the crimson tiles on the bed. They bend much less
    // than the caustics, and stay visible in the shade of the platforms.
    mediump float sun = smoothstep(-1.6, 1.6, field(p, true).a);
    mediump float open = smoothstep(0.0, 11.0 * low + 0.5, bank);
    mediump vec3 tile = deep * vec3(1.45, 1.0, 1.0) * (0.92 + 0.35 * net * detail + 0.16 * swell.x);
    mediump vec3 bottom = mix(tile, vec3(1.38, 1.12, 1.15), poolGrid(bed + swell * 2.0));
    bottom *= 0.24 + 0.76 * sun * open;
#elif defined(STAGE_6)
    // Dark wine along the quay and a clear purple pool beyond.
    mediump vec3 bottom = mix(own, deep, 0.45) * (0.78 + 0.57 * net + 0.36 * swell.x);
    bottom *= 0.24 + 0.76 * smoothstep(0.0, 17.0 * low + 1.0, bank);
#elif defined(STAGE_3) || defined(STAGE_4)
    // Points of sky in the deep blue. Filter both the glints and their
    // reflections through the same moving footprint as the waves.
    mediump vec3 bottom = mix(own, deep, 0.36) * (0.72 + 0.39 * net * detail);
    bottom += vec3(0.21, 0.68, 0.88) * caustic.a * (0.38 + 1.55 * net) * detail;
#else
    mediump vec3 bottom = mix(own, deep, 0.23) * (0.41 + 2.45 * mix(0.18, net, detail)) * mix(0.4, 1.0, smoothstep(0.0, 14.0 * low + 1.0, bank));
#endif
    vec3 n = normalize(vec3(swell * 0.22, 1.0)), r = reflect(view, n);
    mediump float fresnel = pow(1.0 - clamp(dot(-view, n), 0.0, 1.0), 5.0);
    // Let the colour at depth come through even under white clouds.
    // The quay and lamp reflections are on the surface, above the tint.
    mediump vec3 sky = overhead(r, 0.48) * (0.034 + 0.966 * deep);
#ifndef PHONE
    // The opposite quay, upside down. Only look as high as the lip.
    vec2 run = r.xy / max(r.z, 0.05);
    float up = 0.0, s = bank, stepSize = 1.0 / max(length(run), 0.05);
    for (int i = 0; i < 4; ++i) {
        up += max(s, 0.05) * stepSize;
        if (up > SEA * low) break;
        s = -field(p + run * up, false).g;
        if (s < 0.10) {
#ifdef STAGE_7
            sky = quay(p + run * up, up - SEA * low, low, vec3(r.xy, -max(r.z, 0.05)));
#else
            sky = mix(lin(uShade) * 0.12, lin(uStone) * 0.30, up / (SEA * low)) + own * 0.1;
#endif
            break;
        }
    }
#endif
    vec2 wobble = vec2(dot(swell, uRight.xy), dot(swell, uForward.xy)) * vec2(0.012, 0.030) * (0.3 + low);
    mediump vec4 reflected = textureLod(uReflection, vScreen + wobble, 0.0);
    sky = mix(sky, lin(reflected.rgb), reflected.a);
#ifdef STAGE_7
    // Keep the reflected light of the green banks from muddying the red.
    mediump vec3 colour = mix(bottom, sky * vec3(1.0, 0.25, 0.63), 0.045 + fresnel * 0.34);
#else
    mediump vec3 colour = mix(bottom, sky, min(fresnel * 0.84 + 0.07, 0.62));
#endif
    mediump float foam = exp(-max(bank, 0.0) / (1.3 * low + 0.1));
    colour = mix(colour, own * 0.8 + 0.12, foam * 0.35 * detail);
    mediump float hot = max(dot(normalize(vec3(swell * 0.40, 1.0)), normalize(SUN - view)), 0.0);
    return colour + vec3(1.0, 0.97, 0.9) * pow(hot, 280.0) * 0.8 * detail * calm;
}

void main()
{
    float down = 96.0 - 224.0 * vScreen.y;
    vec2 direction = uForward.xy + uRight.xy * ((2.0 * vScreen.x - 1.0) / uLens2.x);
    vec2 ray = direction * (128.0 / max(0.05, down));
    vec2 floorAt = uEye.xy + uEye.z * ray;
    // Near water sees the bottom. Far water sees the sky. At the map edge,
    // keep looking straight into the same sea, which extends to the horizon.
    if (any(lessThan(floorAt, vec2(0.0))) || any(greaterThanEqual(floorAt, vec2(4096.0)))) {
        outColour = vec4(textureLod(uReflection, vScreen, 0.0).rgb, 0.0);
        return;
    }

    float wide = uEye.z * 224.0 / (down * uPictureSize.y);
    vec2 dy = ray * wide;
    float deep = length(dy), farMix = smoothstep(2.5, 7.0, deep);
    vec3 view = normalize(vec3(ray, -1.0));
    mediump vec3 colour = vec3(0.0);
    mediump float haze = 0.14;
    if (farMix < 1.0) {
        pixel = max(0.75 * (wide + 0.5 * deep), 0.06);
        detail = 1.0 - smoothstep(0.35, 1.5, deep);
        footprint(uRight.xy * wide, dy, floorAt - (uEye.xy + 64.0 * uForward.xy));
        vec2 p;
        vec4 shape;
        float z, low = reliefAt(length(floorAt - uEye.xy));
        int part = trace(floorAt, ray, low, p, z, shape);
        if (part == ROAD) colour = painted(p, ray, shape, low, view);
        else if (part == POOL) colour = pool(p, ray, -shape.g, low, view);
        else if (part == WALL) colour = quay(p, z, low, view);
#ifdef STAGE_2
        else colour = gravel(p, ray, -shape.b, low);
#else
        else colour = raised(part, p, ray, shape, z, low);
#endif
        if (part == POOL) haze = 0.012;
        else if (shape.a >= -0.5) {
            float nearMetal = max(0.0, shape.a) / low;
            mediump float light = max(0.0, exp(-nearMetal / 5.0) - 0.08);
            colour *= 1.0 - 0.66 * exp(-nearMetal / 2.2);
            colour += lin(uLamp) * (colour + 0.03) * light * 0.16;
        }
    }
    mediump float distanceHaze = pow(1.0 + view.z, 6.0);
    mediump vec3 sky = horizon(vScreen.x);
    colour = shown(mix(colour, sky, haze * distanceHaze));
    if (farMix > 0.0) {
        mediump vec4 far = distanceColour(floorAt, dy, wide, deep);
        mediump float mist = 0.06 + 0.10 * distanceHaze + 0.44 * exp(-down * 0.25);
        mediump float water = smoothstep(0.06, 1.0, far.a);
        // The reflection has already passed through shown(). Rolling off
        // its lights a second time leaves a faint edge in a white sky.
        mediump vec3 sea = textureLod(uReflection, vScreen, 0.0).rgb;
#ifdef STAGE_5
        // The black water has no ink of its own. Its lamps and the
        // fraction of deck in this pixel are already in the same mip.
        mediump vec3 farLight = lin(far.rgb) * (1.0 - mist) + mix(sky * mist, lin(sea), water);
        colour = mix(colour, sqrt(farLight), farMix);
#else
        mediump vec3 land = mix(lin(far.rgb), sky, mist);
        colour = mix(colour, mix(sqrt(land), sea, water), farMix);
#endif
    }
    outColour = vec4(colour, 0.0);
}
