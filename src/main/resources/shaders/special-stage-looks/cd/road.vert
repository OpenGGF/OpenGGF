// Only the lower 96 lines. Opaque machines have already written depth.
out vec2 vScreen;
void main()
{
    vScreen = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1) * (96.0 / 224.0));
    gl_Position = vec4(vScreen * 2.0 - 1.0, 0.99999, 1.0);
}
