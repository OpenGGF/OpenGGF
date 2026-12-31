// Top-left corner and signed size in clip space. Y increases down the reels.
uniform vec4 WindowRect;
out vec2 windowUV;

void main()
{
    windowUV = vec2(float(gl_VertexID & 1), 1.0 - float((gl_VertexID >> 1) & 1));
    gl_Position = vec4(WindowRect.xy + windowUV * WindowRect.zw, 0.0, 1.0);
}
