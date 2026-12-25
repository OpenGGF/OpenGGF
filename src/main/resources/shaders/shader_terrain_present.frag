// Both visible planes snap to this same logical pixel before scrolling.
// Sample with their exact centre rules, including top-origin ties at fractional scales.
uniform sampler2D Terrain;
uniform int PackedPriority;
uniform vec4 Viewport;
out vec4 FragColor;

void main() {
    vec2 p = gl_FragCoord.xy - Viewport.xy;
    ivec2 size = textureSize(Terrain, 0);
    vec2 scaled = p * vec2(size);
    vec2 pos = scaled / Viewport.zw;
    // Ties select the row below the boundary in bottom-origin coordinates.
    // Compare in the original units so rounding the quotient either way
    // on a boundary cannot change the row. Avoid a per-pixel integer divide.
    float boundary = round(pos.y);
    int row = int(boundary) - int(boundary * Viewport.w >= scaled.y);
    FragColor = texelFetch(Terrain, ivec2(int(pos.x), row), 0);
    if (PackedPriority != 0) FragColor.a = 1.0;
}
