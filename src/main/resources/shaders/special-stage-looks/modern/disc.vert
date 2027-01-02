// A screen-facing circular detail. Its centre is relative to the middle of the stage, in game pixels.
layout(location = 0) in vec4 aPlace;   // x, y, half-width, half-height
layout(location = 1) in vec4 aDetail;  // type, amount visible, depth, seed
uniform vec2 uScale;
out vec2 vPart, vAt;
flat out vec4 vDetail;

void main()
{
    vPart = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
    vAt = aPlace.xy + aPlace.zw * vPart;
    vDetail = aDetail;
    gl_Position = vec4(vAt * uScale, aDetail.z, 1.0);
}
