// One rib of the dome over stage 5's city: a box of steel plates in red paint, as it looks at the horizon. The city lights it from below.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"
uniform vec3 uBall;        // the dome's radius, and half a rib's width at the horizon

const float PLATES = 34.0; // dots from one collar to the next

float bar(float d, float soft) { return 1.0 - smoothstep(-soft, soft, d); }

// How far it stands out, in dots. x: across. s: up along the rib.
float relief(float x, float s)
{
    float k = mod(s + 9.0, PLATES), side = abs(x), half_ = uBall.y;
    float up = 1.6 * bar(half_ - 4.2 - side, 0.5);                                  // a beam along either edge
    up = max(up, 1.0 * bar(max(side - 2.6, abs(k - 19.0) - 11.0), 0.35));           // a duct up the middle
    up -= 1.1 * bar(max(abs(side - 7.0) - 3.0, abs(k - 19.0) - 9.5), 0.4);          // a sunken field on either side of it
    for (int i = 0; i < 3; i++) up = max(up, 0.9 * bar(max(side - half_ + 4.0, abs(k - 10.0 - 9.0 * float(i)) - 0.55), 0.3));
    up = max(up, 2.6 * bar(abs(k - 2.8) - 2.8, 0.35));                              // the collar where two plates meet
    vec2 bolt = vec2(mod(x + 1.5, 3.0) - 1.5, abs(k - 2.8) - 1.5);
    up += 0.5 * bar(length(bolt) - 0.55, 0.25) * bar(abs(k - 2.8) - 2.6, 0.1);
    bolt = vec2(side - half_ + 2.0, mod(k, 2.4) - 1.2);
    return up + 0.35 * bar(length(bolt) - 0.45, 0.25) * step(5.6, k);
}

void main()
{
    vec2 at = here();
    float high = 128.0 - at.y, x = at.x, s = uBall.x * asin(min(high / uBall.x, 1.0)), half_ = uBall.y;
    const float E = 0.12;
    float h = relief(x, s);
    vec3 n = normalize(vec3(h - relief(x + E, s), h - relief(x, s + E), E * 1.3));
    // What stands higher close by takes light away.
    float shut = 0.0;
    for (int i = 0; i < 8 * once(); i++) {
        float a = float(i) * PI / 4.0;
        shut += max(relief(x + cos(a) * 1.3, s + sin(a) * 1.3) - h, 0.0);
    }
    float near = exp(-sq(high / 60.0)), wear = cloud(vec2(x, s) * vec2(0.5, 0.22), 4096.0, 5, 0.6);
    vec3 paint = mix(vec3(0.62, 0.020, 0.014), vec3(0.30, 0.016, 0.012), smoothstep(0.42, 0.75, wear));
    float below = max(dot(n, normalize(vec3(0.0, -0.75, 0.65))), 0.0), left = max(dot(n, normalize(vec3(-0.85, -0.1, 0.5))), 0.0);
    float gleam = pow(max(dot(n, normalize(vec3(-0.25, -0.45, 1.0))), 0.0), 40.0);
    vec3 c = paint * (near * (0.20 + 1.15 * below) + 0.10 * left * (0.1 + near)) * exp(-shut * 0.28);
    c += vec3(1.0, 0.25, 0.18) * gleam * near * 0.10;
    // A lamp on either side of each collar.
    float k = mod(s + 9.0, PLATES), lamp = length(vec2(abs(x) - 5.5, k - 7.6));
    c = mix(c, vec3(1.0, 0.16, 0.10), bar(lamp - 0.6, uTexel)) + vec3(0.8, 0.05, 0.03) * exp(-lamp * 1.1) * 0.35;
    float wide = half_ + 0.7 * bar(abs(k - 2.8) - 2.8, 0.2), there = cover(wide - abs(x), uTexel);
    outColour = vec4(sqrt(min(c, 1.0)) * there, there);
}
