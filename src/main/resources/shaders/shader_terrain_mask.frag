// Each logical texel retains the greater of the two plane priority codes.
// Match the ordinary high-tile mask, including the palette line in green.
uniform sampler2D Terrain;
out vec4 FragColor;

void main() {
    float code = texelFetch(Terrain, ivec2(gl_FragCoord.xy), 0).a;
    if (code < 0.49) discard;
    float palette = clamp(round((code - 0.5) * 8.0), 0.0, 3.0);
    FragColor = vec4(1.0, palette / 3.0, 0.0, 1.0);
}
