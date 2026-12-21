// Packed terrain only. The host bounds the fixed-point row calculation.
// shader_terrain_present.frag handles other dimensions and overlay alpha.
uniform sampler2D Terrain;
uniform vec4 Viewport;
uniform ivec2 RowStep;
out vec4 FragColor;

void main() {
    vec2 p = gl_FragCoord.xy - Viewport.xy;
    // Keep the plane shader's division. Reciprocal rounding affects column ties.
    int column = int((p.x * float(textureSize(Terrain, 0).x)) / Viewport.z);
    // Round down at the half-step to select the lower row on exact boundaries.
    int row = (int(p.y) * RowStep.x + RowStep.y) >> 22;
    FragColor = vec4(texelFetch(Terrain, ivec2(column, row), 0).rgb, 1.0);
}
