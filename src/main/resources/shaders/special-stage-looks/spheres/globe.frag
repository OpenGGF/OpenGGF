// The planet: a globe of coloured glass. Panes in the stage's two colours lie in a lattice of brass, and a star is cut
// into the back of each, like those of the half-pipe.
#include "modern/light.glsl"
#include "spheres/surface.glsl"
uniform mediump vec3 uTileA, uTileB, uSky, uDawn;
in vec2 vScreen;
out mediump vec4 outColour;

const float BAR = 0.015, PLATE = 0.043;                   // half a bar, and half the diagonal of a plate, in cells
const mediump vec3 KEY = vec3(-0.3504, 0.6207, 0.7014);   // a wide soft light over the crest, to the left
const mediump vec3 BRASS = vec3(1.0, 0.68, 0.25);

precision mediump float;

// Shallow cuts from the middle of a pane to its corners and sides. Which way the glass leans here, and how near a ridge.
vec3 star(vec2 p, float blur)
{
    vec2 h = fract(vec2(p.x + p.y, p.x - p.y)) - 0.5, g = abs(h);
    float u = clamp((g.x - g.y) / blur + 0.5, 0.0, 1.0), toValley = 0.5 - max(g.x, g.y);
    vec2 leans = 0.7071 * (vec2(1.0, 1.0) * sign(h.x) * u + vec2(1.0, -1.0) * sign(h.y) * (1.0 - u));
    return vec3(leans * clamp(toValley / blur, 0.0, 1.0), exp(-sq((g.x - g.y) / (0.012 + 0.7 * blur))));
}

precision highp float;

void main()
{
    vec3 way, n;
    float inside = meet(vScreen, way, n), pixel = max(0.0001, fwidth(inside));
    vec2 grid = gridAt(n.xz), step_ = max(fwidth(grid), vec2(0.0005)), r = way.xy - 2.0 * dot(n, way) * n.xy;

    // From here on it is colours and light.
    precision mediump float;
    float rim = exp(-abs(inside) * 0.84), there = cover(inside, pixel);
    vec3 sky = vec3(0.0), crest = (0.23 + 0.26 * lin(uDawn)) * rim;
    if (there < 1.0) {
        sky = lin(uSky) * mix(1.0, 0.60, smoothstep(0.0, 90.0, -inside)) + vec3(0.003, 0.006, 0.020);
        sky += (lin(uDawn) * 0.13 + vec3(0.015, 0.023, 0.046)) * exp(-abs(inside) / 14.0);
        // Over the crest there is nothing else.
        if (there <= 0.0) {
            outColour = vec4(shown(sky + crest), 0.70 * rim);
            return;
        }
    }

    // The grid's own axes here: east, south and up. The lamp and the line of sight in them.
    vec3 up = n, east = vec3(uHeading.x, 0.0, -uHeading.y), south = -vec3(uHeading.y, 0.0, uHeading.x);
    mat3 own = mat3(normalize(east - up * dot(up, east)), normalize(south - up * dot(up, south)), up);
    vec3 lamp = KEY * own, look = way * own;
    vec2 per = step_, local = fract(grid) - 0.5, edge = 0.5 - abs(fract(grid) - 0.5), side = sign(local);
    vec3 paint = mix(lin(uTileA), lin(uTileB), 0.5 - 0.5 * tile(grid, per));
    // Lines thinner than a few pixels are left out rather than let crawl.
    float size = max(per.x, per.y), fine = clamp(0.030 / size - 0.5, 0.0, 1.0), shows = 1.0 - smoothstep(0.012, 0.050, size);

    // The cuts lie as deep as the glass is thick, and under them a mosaic of four by four. Every facet shifts its own
    // piece of it. All of it belongs to its pane, so nothing slides or dances when the globe turns.
    vec2 sinks = look.xy * inversesqrt(1.0 - dot(look.xy, look.xy) / 2.25);
    vec3 cut = star(local + sinks * 0.067, per.x + per.y + 0.004);

    // Light gathers in the globe on the side away from the lamp, and fades towards the crest.
    vec3 leaves = vec3(look.xy + 0.20 * cut.xy, 0.0);
    float flat_ = dot(leaves, leaves);
    leaves.z = sqrt(max(0.03, 1.0 - flat_));
    float seen = dot(leaves, lamp) * inversesqrt(max(1.0, flat_ + 0.03)), away = smoothstep(0.02, 0.17, 1.0 - up.y), gathers = sq(max(seen, 0.0));
    float glow = 0.46 + 0.34 * smoothstep(-0.1, 1.0, seen) + 0.34 * gathers * gathers * gathers;
    glow *= (1.0 - 0.30 * dot(local, lamp.xy)) * mix(1.02, 0.66, away);
    if (shows > 0.0) glow *= 1.0 + shows * (0.10 * cut.z + 0.06 * tile((local + sinks * 0.14 + cut.xy * 0.05) * 4.0, 4.0 * per + 0.03));
    vec3 deep = paint * paint * 0.66 + paint * 0.10 + lin(uSky) * 0.012;
    vec3 colour = mix(deep, paint, smoothstep(0.25, 1.0, glow)) * (0.42 + 0.62 * glow);
    colour += (paint * 0.16 + 0.06) * smoothstep(0.90, 1.4, glow);

    // Beside the lattice the glass lies in its shade, on the side of the lamp. Its cut edge holds a line of light.
    if (fine > 0.0) {
        vec2 towards = side * lamp.xy, shade = exp(-max(edge - BAR, 0.0) / (0.012 + 0.06 * max(towards, 0.0)));
        colour *= 1.0 - 0.62 * fine * max(shade.x, shade.y);
        vec2 from = (edge - BAR - 0.017) / max(vec2(0.0055), per);
        vec2 line = exp(-from * from) * (1.0 - 0.65 * smoothstep(-0.5, 0.3, towards));
        colour += (colour * 0.55 + 0.03) * max(line.x, line.y) * fine;
    }

    // A clear glaze lies over all of it. It mirrors long soft lights, and the sky more and more towards the crest.
    float soft = 0.26 * exp(-sq((r.y - 0.36) * 4.5)) + 0.34 * exp(-sq((r.y - 0.40) * 24.0)) + 0.22 * exp(-sq((r.y - 0.55) * 20.0));
    colour += (colour * 0.8 + 0.10) * soft * (1.0 - smoothstep(-0.55, 0.95, r.x));
    float gloss = 0.04 + 0.36 * sq(sq(max(1.0 + look.z, 0.0)));
    colour = mix(colour, (lin(uSky) + lin(uDawn) * exp(-sq(r.y * 2.5))) * (0.175 + 0.52 * paint), gloss);

    // The lattice: round bars, and at every crossing a small plate with four sloping sides.
    vec2 frame = clamp((BAR - edge) / per + 0.5, 0.0, 1.0);
    float plate = PLATE - edge.x - edge.y, lattice = max(max(frame.x, frame.y), cover(plate, per.x + per.y));
    if (lattice > 0.0) {
        vec2 across = -side * edge / BAR, tilt = 1.5 * (frame.x > frame.y ? vec2(across.x, 0.0) : vec2(0.0, across.y));
        float foot = length(tilt) / 1.5, shoulder = 0.85, seam = 0.0;
        if (plate > 0.0) {
            float top = cover(plate - 0.020, per.x + per.y);
            tilt = -0.42 * side * (1.0 - top);
            foot = mix(0.9 - plate * 25.0, 0.25, top);
            shoulder = 0.40;
            seam = 0.35 * exp(-sq((plate - 0.020) / (0.003 + size))) * fine;
        }
        float lit = 0.5 + 0.5 * dot(normalize(up + own * vec3(tilt, 0.0) * fine), KEY);
        vec3 brass = BRASS * (0.06 + 0.56 * lit * lit * lit) + (BRASS * 0.75 + 0.22) * exp(-sq((lit - 0.97) / 0.035)) * shoulder;
        brass = brass * (1.0 - 0.62 * smoothstep(0.55, 1.0, mix(0.35, foot, fine))) + BRASS * seam;
        colour = mix(colour, brass * mix(1.05, 0.62, away), lattice);
    }
    outColour = vec4(shown(mix(sky, colour, there) + crest), 0.70 * rim);
}
