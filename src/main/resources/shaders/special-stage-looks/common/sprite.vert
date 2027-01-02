layout(location = 0) in vec4 aPlace;   // centre in clip space / w, z = depth, w = unused
layout(location = 1) in vec4 aBasis;   // half width (right) and half height (down) vectors in clip space
layout(location = 2) in vec4 aRect;    // atlas x, y, width, height in texels
layout(location = 3) in vec4 aTint;    // multiply, alpha
layout(location = 4) in vec4 aGlow;    // colour to mix in, amount
out vec2 vTexel;
flat out vec4 vRect;
out vec4 vTint;
out vec4 vGlow;

void main()
{
    vec2 corner = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1));
    vec2 side = corner * 2.0 - 1.0;
    // One spare texel all round, so edges can be softened outside the picture.
    vec2 grow = (aRect.zw + 2.0) / aRect.zw;
    vec2 at = aPlace.xy + aBasis.xy * side.x * grow.x + aBasis.zw * side.y * grow.y;
    gl_Position = vec4(at, aPlace.z, 1.0);
#ifdef RAW_COLOURS
    // Local coordinates give a moving edge the same precision wherever the
    // sprite landed in the atlas. Keep the half-pipe's sampling unchanged.
    vTexel = corner * (aRect.zw + 2.0) - 1.0;
#else
    vTexel = aRect.xy - 1.0 + corner * (aRect.zw + 2.0);
#endif
    vRect = aRect;
    vTint = aTint;
    vGlow = aGlow;
}
