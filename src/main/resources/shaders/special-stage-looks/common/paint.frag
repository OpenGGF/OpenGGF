// One of the ROM's pictures in the colours of the moment.
uniform sampler2D uEntries; // palette entries
uniform sampler2D uPalette; // 256 colours
uniform bool uClear;        // whether entry 0 is see-through
out vec4 outColour;

void main()
{
    int entry = int(texelFetch(uEntries, ivec2(gl_FragCoord.xy), 0).r * 255.0 + 0.5);
    outColour = entry == 0 && uClear ? vec4(0.0) : vec4(texelFetch(uPalette, ivec2(entry, 0), 0).rgb, 1.0);
}
