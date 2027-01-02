// Some lines of the picture from edge to edge, behind everything that has been drawn.
uniform float uWidth;      // dots across the picture
uniform vec3 uLines;       // the first one, the one after the last, and how many the picture has
out vec2 vAt;              // column and line of the disc's picture, which is 256 wide and stands in the middle

void main()
{
    vec2 at = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    vAt = vec2((at.x - 0.5) * uWidth + 128.0, mix(uLines.y, uLines.x, at.y));
    gl_Position = vec4(at.x * 2.0 - 1.0, 1.0 - 2.0 * vAt.y / max(uLines.z, 1.0), 0.99999, 1.0);
}
