// Triangle strip order: bottom-left, bottom-right, top-left, top-right.
out vec2 vTexCoord;

void main()
{
    // Some ES drivers miscompile a local position array indexed by gl_VertexID.
    // Derive the same four corners directly from the low two bits.
    vTexCoord = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    gl_Position = vec4(vTexCoord * 2.0 - 1.0, 0.0, 1.0);
}
