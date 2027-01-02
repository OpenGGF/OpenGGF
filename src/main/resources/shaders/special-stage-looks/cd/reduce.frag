// Join the stamps at 1/8 scale. Each input texel already averages 8x8 dots.
uniform sampler2D uGrid;
uniform sampler2D uAtlas;
out vec4 outColour;

void main()
{
    ivec2 p = ivec2(gl_FragCoord.xy);
    int slot = int(texelFetch(uGrid, p / 4, 0).a);
    ivec2 corner = ivec2(slot % 16, slot / 16) * 6;
    outColour = texelFetch(uAtlas, corner + 1 + p % 4, 3);
}
