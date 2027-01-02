out vec2 vScreen; // 0..1, bottom left to top right

void main()
{
    vScreen = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    gl_Position = vec4(vScreen * 2.0 - 1.0, 0.999999, 1.0);
}
