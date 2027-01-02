// Halves the picture. The first step keeps only what glows; the later ones blur as they go.
uniform sampler2D uPicture;
uniform vec4 uStep;   // one texel of the source, 1 for the first step, strength
in vec2 vScreen;
out mediump vec4 outColour;

mediump vec3 take(vec2 off)
{
    mediump vec4 c = texture(uPicture, vScreen + off * uStep.xy);
    return uStep.z > 0.5 ? c.rgb * c.a : c.rgb;
}

void main()
{
    mediump vec3 c = take(vec2(0.0)) * 4.0 + take(vec2(-1.0, -1.0)) + take(vec2(1.0, -1.0)) + take(vec2(-1.0, 1.0)) + take(vec2(1.0, 1.0));
    outColour = vec4(c / 8.0 * uStep.w, 1.0);
}
