layout(location = 0) in vec4 aPlace;   // middle from the eye, kind
layout(location = 1) in vec4 aShape;   // half width, half height, turn, age 0..1
layout(location = 2) in vec4 aColour;  // colour, and how much it hides what is behind it
layout(location = 3) in float aSeed;
uniform mat4 uViewProjection;
uniform vec2 uLens2;                   // clip space per unit at distance 1, for what is to be round on the screen
out vec2 vDisc;
flat out vec4 vColour;
flat out vec3 vKind;                   // kind, age, seed

void main()
{
    vDisc = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
    vec2 off = vDisc * aShape.xy;
    float c = cos(aShape.z), s = sin(aShape.z);
    vec4 at = uViewProjection * vec4(aPlace.xyz, 1.0);
    // It stands a little in front, so that the floor does not cut it in half.
    vec4 front = uViewProjection * vec4(aPlace.xyz * (1.0 - min(0.4 / length(aPlace.xyz), 0.5)), 1.0);
    at.xy += vec2(off.x * c - off.y * s, off.x * s + off.y * c) * uLens2;
    at.z = front.z / front.w * at.w;
    vColour = aColour;
    vKind = vec3(aPlace.w, aShape.w, aSeed);
    gl_Position = at;
}
