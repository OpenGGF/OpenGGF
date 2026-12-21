// Both visible planes snap to this same logical pixel before scrolling.
// Sample with their exact centre rules, including top-origin ties at fractional scales.
uniform sampler2D Terrain;
uniform vec4 Viewport;
out vec4 FragColor;

void main() {
    vec2 p = gl_FragCoord.xy - Viewport.xy;
    ivec2 size = textureSize(Terrain, 0);
    int x = int(floor((p.x * float(size.x)) / Viewport.z));
    int top = int((Viewport.w - p.y) * float(size.y)) / int(Viewport.w);
    FragColor = texelFetch(Terrain, ivec2(x, size.y - 1 - top), 0);
}
