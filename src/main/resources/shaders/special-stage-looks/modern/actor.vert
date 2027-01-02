layout(location = 0) in vec2 aPlace;   // middle in clip space
layout(location = 1) in vec4 aSeen;    // opacity; how clear the middle is, and how that changes to the right and down
layout(location = 2) in vec4 aBasis;   // half width and half height (down) in clip space
layout(location = 3) in vec4 aRect;    // corner in the atlas, width and height, in texels
layout(location = 4) in vec4 aLight;   // where the light comes from (y down), its strength, fine dark edge
layout(location = 5) in vec2 aOutline; // the strength of a broad outline, 0 for a dark one to 1 for a light one
uniform float uOutlines;               // 1 while the broad outlines are drawn
uniform float uDepth;
out vec2 vPart;
flat out ivec4 vRect;
out vec2 vSeen;
flat out vec4 vLight;
flat out vec2 vOutline;

void main()
{
    vPart = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
    if (uOutlines > 0.5 && aOutline.x == 0.0) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    gl_Position = vec4(aPlace + aBasis.xy * vPart.x + aBasis.zw * vPart.y, uDepth, 1.0);
    vRect = ivec4(aRect + 0.5);
    vSeen = vec2(aSeen.x, aSeen.y + aSeen.z * vPart.x + aSeen.w * vPart.y);
    vLight = aLight;
    vOutline = aOutline;
}
