// The two planes still have the disc's scanlines. Each scrolls in fractions of a dot.
uniform sampler2D uBackground; // front (128 rows), back (224 rows, including the water)
uniform sampler2D uScroll;
uniform float uWidth;
uniform int uFixed;
in vec2 vScreen;
out vec4 outColour;

vec2 crisp(vec2 p, vec2 size)
{
    vec2 base = floor(p - 0.5) + 0.5;
    return base + clamp((p - base - 0.5) / size + 0.5, 0.0, 1.0);
}

void main()
{
    vec2 p = vec2((vScreen.x - 0.5) * uWidth + 128.0, (1.0 - vScreen.y) * 224.0);
    vec2 size = fwidth(p);
    if (p.y >= 128.0) {
        // The water behind the floor is only one screen wide.
        vec2 at = crisp(vec2(mod(p.x, 256.0), 128.0 + p.y), size);
        outColour = texture(uBackground, vec2(clamp(at.x, 0.5, 255.5), at.y) / vec2(512.0, 352.0));
        return;
    }
    vec2 shift = texelFetch(uScroll, ivec2(int(p.y), 0), 0).rg;
    vec2 x = crisp(p.xx - shift, size.xx);
    if (uFixed != 0) {
        // Stage 8 holds the outer tile on each side, including its pattern.
        x = 8.0 * clamp(floor(x / 8.0), 0.0, 31.0) + mod(x, 8.0);
        x = clamp(x, 0.5, 255.5);
    }
    float y = float(int(p.y)) + 0.5;
    vec4 a = texture(uBackground, vec2(x.x, y) / vec2(512.0, 352.0));
    vec4 b = texture(uBackground, vec2(x.y, y + 128.0) / vec2(512.0, 352.0));
    outColour = a + (1.0 - a.a) * b;
}
