// Apply the current palette before averaging. Transparent dots contribute
// neither colour nor coverage, so the water below shows through at joins.
uniform sampler2D uEntries;
uniform sampler2D uPalette;
uniform int uStamps;
out vec4 outColour;

void main()
{
    ivec2 p = ivec2(gl_FragCoord.xy);
    if (uStamps != 0) {
        // Mirror eight dots into the gutter. Each of mip levels 0..3 then
        // filters right to the join without picking up another drawing.
        ivec2 q = p % 48 - 8;
        q = max(q, -q - 1);
        p = p / 48 * 32 + min(q, 63 - q);
    }
    int i = int(texelFetch(uEntries, p, 0).r * 255.0 + 0.5);
    if (i == 0 && uStamps == 0 && p.y >= 128) i = 32; // backdrop behind plane B
    outColour = i == 0 ? vec4(0.0) : texelFetch(uPalette, ivec2(i, 0), 0);
}
