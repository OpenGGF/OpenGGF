// What a ball on the ground has around it: the tiles, its own shadow on them, and the sky over the crest.
#include "spheres/surface.glsl"
#include "spheres/ball.glsl"
uniform vec3 uTileA, uTileB, uSky, uDawn;

// How much light reaches the ground near a ball. q leads there from the ball's middle, in its radii.
float daylight(vec3 q)
{
    float far = max(1.0, dot(q, q)), along = -dot(q, LAMP);
    float miss = sqrt(max(0.0, far - along * along));
    float shadow = (1.0 - smoothstep(0.60, 1.25, miss)) * smoothstep(0.0, 0.6, along);
    return (1.0 - 0.80 * pow(far, -1.5)) * (1.0 - 0.50 * shadow);
}

vec3 tiles(vec2 grid, vec2 per)
{
    vec2 plain = smoothstep(0.45, 1.3, per);
    return mix(lin(uTileA), lin(uTileB), 0.5 - 0.5 * tile(grid, per) * (1.0 - plain.x) * (1.0 - plain.y));
}

vec3 ground() { return 0.5 * (lin(uTileA) + lin(uTileB)); }
vec3 overhead() { return lin(uSky); }

// Axes that stand still on the ground under the ball.
mat3 axes(Ball b)
{
    vec3 east = vec3(uHeading.x, 0.0, -uHeading.y);
    east = normalize(east - b.up * dot(b.up, east));
    return mat3(east, b.up, cross(east, b.up));
}

// Follow a ray that leaves the ball with normal n in the direction w. blur softens the crest, 0.05 a little.
vec3 around(Ball b, vec3 n, vec3 w, float blur)
{
    // Measured from the surface of the ball, so that nothing large cancels out.
    float c = 2.0 * b.tall * (b.radius * max(0.0, 1.0 + dot(b.up, n)) + b.lift) + 0.01;
    float level = sqrt(c);
    float down = -(b.tall * dot(b.up, w) + b.radius * dot(n, w));
    float over = down - level, s = max(down, level);   // a ray above the crest has over < 0
    float t = c / (s + sqrt(max(0.0, s * s - c)));
    vec3 q = n * b.radius + w * t;
    vec2 grid = gridAt(((b.up * b.tall + q) / (b.tall - b.radius - b.lift)).xz);
    vec3 floor_ = tiles(grid, max(fwidth(grid), vec2(0.0001))) * daylight(q / b.radius);
    float high = max(0.0, -over) / b.tall;
    vec3 sky = lin(uSky) * mix(1.0, 0.62, smoothstep(0.0, 0.7, high));
    sky += (0.30 * lin(uDawn) + 0.05) * exp(-high * 7.0) + 0.05 * high;
    return mix(sky, floor_, smoothstep(-blur, blur, over / b.tall));
}
