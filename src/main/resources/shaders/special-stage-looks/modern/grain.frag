// Repainting a ROM picture, step one, a texel for each of its pixels: which way the lines around it run,
// as a vector at twice their angle that is longer the surer it is, and whether there are any at all.
uniform sampler2D uSheet;   // for each pixel its colour, and its material * 16 + shade (0 where it is clear)
uniform vec4 uPicture;      // the picture's corner on the sheet, its width and height, in pixels
out vec4 outColour;

vec4 pixel(ivec2 at)
{
    if (any(lessThan(at, ivec2(0))) || any(greaterThanEqual(at, ivec2(uPicture.zw)))) return vec4(0.0);
    vec4 p = texelFetch(uSheet, ivec2(uPicture.xy) + at, 0);
    return p.a == 0.0 ? vec4(0.0) : vec4(p.rgb, 1.0);
}

void main()
{
    ivec2 here = ivec2(gl_FragCoord.xy) - ivec2(uPicture.xy);
    vec3 run = vec3(0.0);
    float any_ = 0.0;
    for (int y = -2; y <= 2; y++) {
        for (int x = -2; x <= 2; x++) {
            ivec2 at = here + ivec2(x, y);
            vec4 a = pixel(at + ivec2(-1, -1)), b = pixel(at + ivec2(1, -1)), c = pixel(at + ivec2(-1, 1)), d = pixel(at + 1);
            vec4 gx = 2.0 * (pixel(at + ivec2(1, 0)) - pixel(at - ivec2(1, 0))) + b - a + d - c;
            vec4 gy = 2.0 * (pixel(at + ivec2(0, 1)) - pixel(at - ivec2(0, 1))) + c - a + d - b;
            vec3 g = vec3(dot(gx, gx), dot(gx, gy), dot(gy, gy));
            float w = max(1.0 - float(x * x + y * y) / 6.25, 0.0);
            run += w * w * g;
            any_ += g.x + g.z;
        }
    }
    vec2 twice = vec2(run.x - run.z, 2.0 * run.y) / (run.x + run.z + 0.0001);
    outColour = vec4(twice * 0.5 + 0.5, any_ > 0.0 ? 1.0 : 0.0, 1.0);
}
