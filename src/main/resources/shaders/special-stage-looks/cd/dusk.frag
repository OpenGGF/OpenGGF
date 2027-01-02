// Stage 7. A planet hangs over towers of steel and a great pyramid, and behind rocks and pipes there is light at the horizon.
#include "modern/light.glsl"
#include "cd/behind.glsl"
#include "cd/kinds.glsl"
#include "modern/star.glsl"
uniform sampler2D uMap;    // stars in the farther plane, and lamps in the nearer one
uniform vec3 uBall;        // the planet: its middle and its radius

precision mediump float;

// The night, and how the light at the horizon comes up in it: green first, then yellow, then white.
vec3 air(highp float high)
{
    vec3 c = mix(vec3(0.002, 0.104, 0.002), vec3(0.0, 0.070, 0.003), smoothstep(40.0, 128.0, high));
    return mix(c, vec3(1.0), 1.0 - vec3(smoothstep(8.0, 28.0, high), smoothstep(17.0, 33.0, high), smoothstep(5.5, 14.0, high)));
}

precision highp float;

// How much higher the light reaches there, in lines. Repeats as the towers do.
float layers(vec2 p)
{
    float sum = 0.0;
    for (int i = 0; i < 2; i++) {
        vec2 at = p * (i == 0 ? vec2(1.0 / 64.0, 1.0 / 5.0) : vec2(1.0 / 32.0, 1.0 / 2.2)) + float(i) * 7.0, cell = floor(at);
        mediump vec2 f = at - cell;
        f = f * f * (3.0 - 2.0 * f);
        float wrap = i == 0 ? 8.0 : 16.0, l = mod(cell.x, wrap), r = mod(cell.x + 1.0, wrap);
        sum += (mix(mix(hash(vec2(l, cell.y)), hash(vec2(r, cell.y)), f.x), mix(hash(vec2(l, cell.y + 1.0)), hash(vec2(r, cell.y + 1.0)), f.x), f.y) - 0.5) * (i == 0 ? 5.0 : 2.6);
    }
    return sum;
}

// The disc's blue lamps, whose colour takes turns. They are too small to matter in the small picture.
mediump vec4 lamp(vec2 at)
{
    mediump vec4 is = uPixel < 0.6 && at.y > 24.0 ? texelFetch(uMap, ivec2(int(floor(at.x)) & 511, int(at.y)), 0) : vec4(0.0);
    if (kind(is) != LAMP || abs(is.a * 255.0 - 31.0) > 0.5) return vec4(0.0);
    mediump float pulse = 0.5 + 0.5 * cos((uTime - 0.667) * (2.0 * PI / 1.2));
    return vec4(mix(vec3(0.005, 0.060, 0.700), vec3(0.120, 0.480, 1.0), pulse), 1.0) * cover(0.36 - length(fract(at) - 0.5), uPixel);
}

void main()
{
    float y = vAt.y, high = 128.0 - y;
    // Long thin layers of mist lie in the light at the horizon.
    if (high < 44.0) high += layers(vec2(vAt.x - uMoved[1], high)) * smoothstep(0.0, 14.0, high);
    mediump vec3 light = air(high), c = light;
    if (y < 78.0) {
        vec2 on = vec2(vAt.x - uMoved[0], y), cell = floor(on);
        mediump vec4 star = texelFetch(uMap, ivec2(int(cell.x) & 511, 128 + int(cell.y)), 0);
        if (kind(star) == STAR) {
            vec2 off = cell + floor(star.gb * 16.0 - 7.5) + 0.5 - on;
            float own = hash(floor(on + off));
            mediump float large = step(star.a * 255.0, 25.5);
            c += starLight(off * 1.6, 0.45 + 0.55 * large, uTime, own, fract(own * 7.0), 0.5) * vec3(0.75, 1.0, 0.45) * (0.7 + large);
        }
        // On a very wide screen there are two planets. The one further out has gone up out of sight.
        vec2 ball = vec2(mod(vAt.x - uMoved[0] - uBall.x + 256.0, 512.0) - 256.0, y);
        ball.y += 78.0 * smoothstep(250.0, 400.0, abs(vAt.x - ball.x - 128.0));
        if (ball.y < 78.0) c = over(single(ball, 1.0), c);
    }
    if (y > 24.0 && y < 112.0) c = over(strip(STRIP0, uMoved[1]), c);
    c = mix(c, light, exp(-max(112.0 - y, 0.0) / 6.0));
    mediump vec4 blue = lamp(vec2(vAt.x - (y < 112.0 ? uMoved[1] : uMoved[3]), y));
    if (y < 112.0) c = over(blue, c);
    mediump vec4 rocks = y > 80.0 ? strip(STRIP1, uMoved[2]) : vec4(0.0);
    c = over(rocks, c);
    if (y > 111.0) c = over(strip(STRIP2, uMoved[3]), c);
    if (y < 112.0) blue *= 1.0 - rocks.a;
    else c = over(blue, c);
    outColour = vec4(shown(c), blue.b);
}
