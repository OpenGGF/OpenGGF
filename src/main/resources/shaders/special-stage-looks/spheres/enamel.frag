// Vitrified checker tiles, each with a fine raised edge and a diamond under the glaze.
#include "modern/light.glsl"
#include "spheres/surface.glsl"
uniform vec3 uTileA, uTileB, uSky, uDawn;
in vec2 vScreen;
out vec4 outColour;

void main()
{
    vec2 grid;
    surface(vScreen, grid);
    vec2 at = (vScreen - 0.5) * vec2(uWidth, -224.0);
    float inside = insideBall(at);
    float pixel = max(0.0001, fwidth(inside));
    vec2 per = max(fwidth(grid), vec2(0.00001));

    float high = smoothstep(0.0, 90.0, -inside);
    vec3 sky = lin(uSky) * mix(1.0, 0.60, high) + vec3(0.003, 0.006, 0.020);
    sky += (lin(uDawn) * 0.13 + vec3(0.015, 0.023, 0.046)) * exp(-abs(inside) / 14.0);

    // Use the same one-pixel coverage as 3D High. Lose the seam before the tile itself.
    vec2 local = fract(grid) - 0.5;
    vec2 edge = 0.5 - abs(local);
    vec2 odd = (1.0 - 2.0 * mod(floor(grid), 2.0)) * min(vec2(1.0), 2.0 * edge / per);
    vec3 paint = mix(lin(uTileA), lin(uTileB), 0.5 - 0.5 * odd.x * odd.y);
    float across = at.x / 205.0;
    float top = exp(-sq(across * 0.88) - sq((inside - 19.0) / 74.0));
    float light = 0.75 + 0.28 * top + 0.14 * exp(-sq(across));
    vec3 colour = paint * light + (0.011 + 0.022 * top) * vec3(0.55, 0.67, 1.0);

    // A lighter panel. The two parallel cuts are a single even rim at every angle.
    float panel = 0.315 - abs(local.x) - abs(local.y);
    float w = max(0.0001, fwidth(panel));
    float inlay = cover(panel, w), lip = inlay - cover(panel - 0.012, w);
    float detail = 1.0 - smoothstep(0.012, 0.036, max(per.x, per.y));
    colour *= 1.0 + detail * (0.085 * inlay + 0.075 * lip);
    vec2 seam = (1.0 - smoothstep(vec2(0.0), vec2(0.019) + per * 0.65, edge)) * min(vec2(1.0), 0.014 / per);
    vec2 bevel = (1.0 - smoothstep(vec2(0.0), vec2(0.010) + per * 0.55, abs(edge - 0.016))) * min(vec2(1.0), 0.011 / per);
    float cutIn = max(seam.x, seam.y);
    colour *= 1.0 - 0.65 * cutIn;
    float shine = dot(bevel, vec2(0.55, 0.80) - 0.37 * sign(local));
    colour += (0.065 + 0.095 * top) * shine * vec3(1.0, 0.93, 0.81);
    // Broad reflection from the upper left, then a narrow illuminated lip.
    colour += vec3(0.065, 0.073, 0.086) * top * exp(-sq((inside + 0.12 * at.x - 17.0) / 21.0));
    float rim = exp(-abs(inside) * 0.84);
    colour = mix(sky, colour, cover(inside, pixel));
    colour += (0.23 + 0.26 * lin(uDawn)) * rim;
    outColour = vec4(shown(colour), 0.70 * rim);
}
