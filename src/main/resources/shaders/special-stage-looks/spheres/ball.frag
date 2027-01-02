uniform sampler2D uPalette;
uniform int uFirst;
uniform bool uFine;
#include "spheres/surface.glsl"
in vec2 vScreen;
out vec4 outColour;

void main()
{
    vec3 way, n;
    float d = meet(vScreen, way, n);
    vec2 grid = gridAt(n.xz);
    vec2 parity = 1.0 - 2.0 * mod(floor(grid), 2.0);
    // Soften only one output pixel at a colour boundary. Evaluate the
    // derivatives the same way on both sides of a resolution change.
    vec2 edge = 0.5 - abs(fract(grid) - 0.5);
    vec2 coverage = min(vec2(1.0), 2.0 * edge / max(fwidth(grid), vec2(1e-5)));
    parity *= mix(vec2(1.0), coverage, float(uFine));
    if (d < 0.0) discard;
    vec3 first = texelFetch(uPalette, ivec2(uFirst, 0), 0).rgb;
    vec3 second = texelFetch(uPalette, ivec2(uFirst ^ 4, 0), 0).rgb;
    outColour = vec4(mix(first, second, 0.5 - 0.5 * parity.x * parity.y), 1.0);
}
