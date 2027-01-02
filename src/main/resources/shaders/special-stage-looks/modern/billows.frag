// A block full of round bumps, cut into 64 slices that lie in rows of eight, for modern/billows.glsl. It repeats in every direction.
// Red is how high the bumps stand in a slice, and green in the next one.
#include "modern/light.glsl"
out vec4 outColour;

const float CELLS = 8.0;

vec3 scattered(vec3 p)
{
    p = fract(mod(p, CELLS) * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}

// Round scattered points lie balls, with sharp valleys in between. 1 in the middle of one, and less the farther out.
float balls(vec3 p)
{
    vec3 i = floor(p);
    float near = 9.0;
    for (int k = 0; k < 27; k++) {
        vec3 cell = i + vec3(float(k % 3), float(k / 3 % 3), float(k / 9)) - 1.0, to = cell + scattered(cell) - p;
        near = min(near, dot(to, to));
    }
    return 1.0 - sqrt(near);
}

void main()
{
    ivec2 at = ivec2(gl_FragCoord.xy), slice = at / 66;
    vec3 p = vec3(vec2(at - slice * 66) - 0.5, float(slice.y * 8 + slice.x)) / 64.0 * CELLS;
    outColour = vec4(balls(p), balls(p + vec3(0.0, 0.0, CELLS / 64.0)), 0.0, 1.0);
}
