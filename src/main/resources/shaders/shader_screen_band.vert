layout(location = 0) in vec4 Tile;
uniform mat4 ProjectionMatrix;
uniform vec3 Atlas;
uniform vec2 ViewportY;
out vec2 v_texCoord;
flat out vec3 v_band;

void main()
{
    int position = int(abs(Tile.x));
    int pattern = int(Tile.y);
    vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1);
    vec2 origin = vec2((position & 16383) - 8, 224 - (position >> 14));
    vec2 pos = origin + corner * 8.0;
    if (Tile.x > 0.0) {
        // Intersect with the same integer framebuffer edges as the scissor.
        // Start with the full tile when calculating the cropped UV fraction.
        float edge = (corner.y == 0.0 ? Tile.z : Tile.w) - ViewportY.x;
        pos.y = clamp(edge * 224.0 / ViewportY.y, origin.y, origin.y + 8.0);
        corner.y = (pos.y - origin.y) * 0.125;
    }
    gl_Position = ProjectionMatrix * vec4(pos, 0.0, 1.0);

    vec2 pixel = vec2(pattern & 255, (pattern >> 8) & 255) * 8.0;
    // PatternAtlas.UV_INSET_PIXELS and InstancedPatternRenderer's screen-order flips.
    vec2 lo = (pixel + Atlas.z) / Atlas.xy;
    vec2 hi = (vec2(ivec2(pixel) + 8) - Atlas.z) / Atlas.xy;
    bvec2 flip = bvec2((pattern & 65536) != 0, (pattern & 131072) == 0);
    v_texCoord = mix(mix(lo, hi, flip), mix(hi, lo, flip), corner);
    v_band = vec3(Tile.zw, float(pattern >> 18));
}
