uniform sampler2D uSky;
uniform sampler2D uPalette;
uniform vec2 uScroll;
uniform float uWidth;
in vec2 vScreen;
out vec4 outColour;

vec3 star(vec2 at)
{
    int entry = int(texelFetch(uSky, ivec2(mod(at, vec2(textureSize(uSky, 0)))), 0).r * 255.0 + 0.5);
    return texelFetch(uPalette, ivec2(entry, 0), 0).rgb;
}

void main()
{
    vec2 at = vec2((vScreen.x - 0.5) * uWidth + 160.0 - uScroll.x, (1.0 - vScreen.y) * 224.0 + uScroll.y) - 0.5;
    vec2 blend = clamp((fract(at) - 0.5) / fwidth(at) + 0.5, 0.0, 1.0);
    vec2 base = floor(at);
    vec3 top = mix(star(base), star(base + vec2(1, 0)), blend.x);
    vec3 bottom = mix(star(base + vec2(0, 1)), star(base + vec2(1, 1)), blend.x);
    outColour = vec4(mix(top, bottom, blend.y), 1.0);
}
