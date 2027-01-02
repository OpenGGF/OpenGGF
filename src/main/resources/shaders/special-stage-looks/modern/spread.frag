// Doubles the picture again, blurred, over the size above it.
uniform sampler2D uPicture;
uniform vec4 uStep;
in vec2 vScreen;
out mediump vec4 outColour;

void main()
{
    vec2 t = uStep.xy;
    mediump vec3 c = texture(uPicture, vScreen + vec2(-2.0, 0.0) * t).rgb + texture(uPicture, vScreen + vec2(2.0, 0.0) * t).rgb
            + texture(uPicture, vScreen + vec2(0.0, -2.0) * t).rgb + texture(uPicture, vScreen + vec2(0.0, 2.0) * t).rgb
            + 2.0 * (texture(uPicture, vScreen + vec2(-1.0, -1.0) * t).rgb + texture(uPicture, vScreen + vec2(1.0, -1.0) * t).rgb
            + texture(uPicture, vScreen + vec2(-1.0, 1.0) * t).rgb + texture(uPicture, vScreen + vec2(1.0, 1.0) * t).rgb);
    outColour = vec4(c / 12.0 * uStep.w, 1.0);
}
