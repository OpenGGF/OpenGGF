// The console's palette fade for colours that did not come from its palette. It moves one channel
// at a time: blue, green, red up from black; red, green, blue down to black; red, green, blue up
// to white; all three together down from white, or red, green, blue on Sonic CD.
uniform mediump vec2 uFade; // x: 0 none, 1 from black, 2 to black, 3 and 5 from white, 4 to white; y: 0..3 channels moved

precision mediump float;

vec3 romFade(vec3 c)
{
    float left = uFade.y;
    if (uFade.x < 0.5) return c;
    if (uFade.x < 1.5) {
        float b = min(c.b, left);
        float g = min(c.g, left - b);
        return vec3(min(c.r, left - b - g), g, b);
    }
    if (uFade.x < 2.5) {
        float r = max(c.r - left, 0.0);
        left -= c.r - r;
        float g = max(c.g - left, 0.0);
        left -= c.g - g;
        return vec3(r, g, max(c.b - left, 0.0));
    }
    if (uFade.x < 3.5) return max(c, vec3(1.0 - left));
    if (uFade.x > 4.5) return max(c, min(vec3(1.0, 2.0, 3.0) - left, 1.0));
    float r = min(c.r + left, 1.0);
    left -= r - c.r;
    float g = min(c.g + left, 1.0);
    left -= g - c.g;
    return vec3(r, g, min(c.b + left, 1.0));
}

precision highp float;
