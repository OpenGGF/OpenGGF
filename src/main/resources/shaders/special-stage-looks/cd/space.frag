// Stage 1. Light flows through black space in long waves, behind planets, over a sea of crystal.
#include "modern/light.glsl"
#include "cd/behind.glsl"
uniform sampler2D uMap;    // the disc's fifteen colours of the waves are heights. Here they are one smooth slope
uniform vec3 uBall;        // Earth: its middle and its radius

// A pulse takes seven steps to come up and seven to go.
float pulse(float steps) { return max(0.0, 1.0 - abs(steps) / 7.0); }

void main()
{
    // Every line leans on the one above it. The light comes down the slope, two blue pulses and then a red one.
    float x = vAt.x - uMoved.z * (1.0 - (vAt.y - 0.5) / 64.0);
    float t = mod(textureLod(uMap, vec2(x / 128.0, vAt.y / 128.0), 0.0).r + 7.0 + uTime * 10.0, 63.0);
    vec3 light = lin(vec3(pulse(t - 42.0), 0.0, pulse(t) + pulse(t - 21.0) + pulse(t - 63.0)));
    vec4 front = vAt.y < 95.0 ? strip(STRIP0, uMoved.x) : strip(STRIP1, uMoved.y);
    // On a very wide screen there are two Earths. The one further out stands before its sun, and only a crescent is left of its day.
    float from = mod(vAt.x - uMoved.x - uBall.x + 256.0, 512.0) - 256.0, out_ = smoothstep(260.0, 400.0, abs(vAt.x - from - 128.0));
    vec2 q = vec2(from, vAt.y - uBall.y) / uBall.z;
    if (out_ > 0.0 && dot(q, q) < 1.2) {
        float day = dot(vec3(q.x, -q.y, sqrt(max(1.0 - dot(q, q), 0.0))), normalize(mix(vec3(-0.75, 0.31, 0.54), vec3(-0.70, 0.30, -0.65), out_)));
        front.rgb *= mix(1.0, smoothstep(-0.08, 0.30, day), min(out_ * 5.0, 1.0));
    }
    // Of all that stands here only the sun is red. It shines beyond its edge.
    outColour = vec4(shown(over(front, light)), 0.6 * clamp(front.r - 1.6 * front.b, 0.0, 1.0));
}
