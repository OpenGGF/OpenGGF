// The low-resolution track over the sky. Its pixels stay square-edged at any size.
uniform sampler2D uPicture;
in vec2 vScreen;
out vec4 outColour;

void main()
{
    vec2 size = vec2(textureSize(uPicture, 0)), at = vScreen * size - 0.5;
    vec2 blend = clamp((fract(at) - 0.5) / fwidth(at) + 0.5, 0.0, 1.0);
    outColour = texture(uPicture, (floor(at) + 0.5 + blend) / size);
}
