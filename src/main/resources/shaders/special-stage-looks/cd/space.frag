// Stage 1. Light flows through black space in long waves, behind planets, over a sea of crystal.
#include "modern/light.glsl"
#include "cd/behind.glsl"
uniform sampler2D uMap;    // the disc's fifteen colours of the waves are heights. Here they are one smooth slope
uniform vec3 uBall;        // Earth: its middle and its radius

const float ROUND = 63.0;  // steps from one red pulse to the next

precision mediump float;

// A pulse takes seven steps to come up and seven to go, and it fades into the black.
float pulse(highp float steps)
{
    float p = max(0.0, 1.0 - abs(steps) / 7.0);
    return p * p * (3.0 - 2.0 * p);
}

// Fine rays that the light is spun of, as in northern lights. They stand upright where the disc's lines do, and lean with them,
// so they run along with every stream. w: how many dots a pixel covers across them. What would be finer than that evens out.
float rays(highp vec2 at, highp float w)
{
    float sum = 0.0;
    for (int i = 0; i < 3; i++) {
        highp float wide = i == 0 ? 8.0 : i == 1 ? 4.0 : 1.6;
        highp vec2 p = at / vec2(wide, wide * 9.0) + float(i) * 13.7, cell = floor(p);
        vec2 f = p - cell;
        f = f * f * (3.0 - 2.0 * f);
        highp float l = mod(cell.x, 128.0 / wide), r = mod(cell.x + 1.0, 128.0 / wide);
        float here_ = mix(mix(hash(vec2(l, cell.y)), hash(vec2(r, cell.y)), f.x), mix(hash(vec2(l, cell.y + 1.0)), hash(vec2(r, cell.y + 1.0)), f.x), f.y);
        sum += (here_ - 0.5) * clamp(1.5 - w / wide * 2.0, 0.0, 1.0) * (i == 0 ? 0.40 : i == 1 ? 0.35 : 0.25);
    }
    return sum + 0.5;
}

precision highp float;

void main()
{
    // Every line leans on the one above it. The light comes down the slope, two blue pulses and then a red one.
    float x = vAt.x - uMoved[2] * (1.0 - (vAt.y - 0.5) / 64.0);
    float at = mod(textureLod(uMap, vec2(x / 128.0, vAt.y / 128.0), 0.0).r + 7.0 + uTime * 10.0, ROUND), lean = uMoved[2] / 64.0;
    mediump float blue = pulse(at) + pulse(at - 21.0) + pulse(at - 63.0), red = pulse(at - 42.0), spun = rays(vec2(x, vAt.y), uPixel * sqrt(1.0 + lean * lean));
    spun = 0.30 + 2.4 * spun * spun * spun;
    mediump vec3 light = mix(vec3(0.0, 0.0, 0.36), vec3(0.025, 0.11, 1.0), blue * spun) * blue * spun;
    light += mix(vec3(0.36, 0.0, 0.004), vec3(1.0, 0.065, 0.025), red * spun) * red * spun;
    mediump vec4 front = vAt.y < 95.0 ? strip(STRIP0, uMoved[0]) : strip(STRIP1, uMoved[1]);
    // On a very wide screen there are two Earths. The one further out stands before its sun, and only a crescent is left of its day.
    float from = mod(vAt.x - uMoved[0] - uBall.x + 256.0, 512.0) - 256.0, out_ = smoothstep(260.0, 400.0, abs(vAt.x - from - 128.0));
    vec2 q = vec2(from, vAt.y - uBall.y) / uBall.z;
    if (out_ > 0.0 && dot(q, q) < 1.2) {
        mediump float day = dot(vec3(q.x, -q.y, sqrt(max(1.0 - dot(q, q), 0.0))), normalize(mix(vec3(-0.75, 0.31, 0.54), vec3(-0.70, 0.30, -0.65), out_)));
        front.rgb *= mix(1.0, smoothstep(-0.08, 0.30, day), min(out_ * 5.0, 1.0));
    }
    // Of all that stands here only the sun is red. It shines beyond its edge.
    outColour = vec4(shown(over(front, light)), 0.6 * clamp(front.r - 1.6 * front.b, 0.0, 1.0) * front.a);
}
