// Reads the block that modern/billows.frag paints. One side of it is 1 long, and eight bumps wide.
uniform sampler2D uBillows;

float billow(vec3 p)
{
    p = fract(p);
    float z = p.z * 64.0, slice = floor(z);
    vec2 two = textureLod(uBillows, (vec2(mod(slice, 8.0), floor(slice / 8.0)) * 66.0 + 1.0 + p.xy * 64.0) / 528.0, 0.0).rg;
    return mix(two.x, two.y, z - slice);
}
