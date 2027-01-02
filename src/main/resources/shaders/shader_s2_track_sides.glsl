// Sonic 2's special stage track past both edges of the console's 256 columns, for wider screens.
// The console's own columns are left alone: this only fills the ones beside them.
uniform sampler2D Sides;      // palette entry / 255 for every dot of every picture's two sides; 0 is see-through
uniform sampler2D Palette;
uniform int PaletteRow;       // where the four native palette lines start
uniform vec4 DrawViewport;
uniform int LogicalWidth;
uniform int Left;             // the first of the console's columns
uniform int Side;             // dots on each side
uniform ivec2 Picture;        // the corner of the picture to show
uniform int Mirrored;
out vec4 FragColor;

void main()
{
    // Counted from the console's first column. The track is made of dots two columns wide and two lines high.
    int x = int(floor((gl_FragCoord.x - DrawViewport.x) * float(LogicalWidth) / DrawViewport.z)) - Left;
    int line = int(floor((DrawViewport.y + DrawViewport.w - gl_FragCoord.y) * 112.0 / DrawViewport.w));
    if (x >= 0 && x < 256) discard;
    if (Mirrored == 1) x = 255 - x;
    int dot_ = x < 0 ? Side - 1 - (-1 - x) / 2 : Side + (x - 256) / 2;
    int entry = int(texelFetch(Sides, Picture + ivec2(dot_, line), 0).r * 255.0 + 0.5);
    if (entry == 0) discard;
    FragColor = vec4(texelFetch(Palette, ivec2(entry & 15, PaletteRow + (entry >> 4)), 0).rgb, 1.0);
}
