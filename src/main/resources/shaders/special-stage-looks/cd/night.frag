// Stage 5. A city at night, under the ribs of an enormous dome that turns with us.
#include "modern/light.glsl"
#include "cd/behind.glsl"
uniform sampler2D uMap;    // what each dot of the city is
uniform vec3 uBall;        // the dome: its radius, half a rib's width, and the way from one rib to the next, both at the horizon

// The disc's three colours that change are lamps: two that run from green to blue and to yellow, and a red one that breathes.
mediump vec3 lamp(int number)
{
    float u = uTime * 20.0;
    if (number == 47) return vec3(abs(1.0 - 2.0 * fract(u / 28.0)), 0.0, 0.0);
    mediump float way = 1.0 - 2.0 * abs(1.0 - 2.0 * fract(number == 45 ? (u + 0.5) / 26.0 : u / 52.0 + 0.5));
    return vec3(max(-way, 0.0), 1.0, max(way, 0.0));
}

void main()
{
    float high = 128.0 - vAt.y, leans = high / uBall.x;
    mediump vec4 air = exp(-high / vec4(26.0, 18.0, 13.0, 7.0));
    // The light of the streets hangs in the air.
    mediump vec3 c = vec3(0.0015, 0.003, 0.010) + vec3(0.010, 0.040, 0.095) * air.x;
    // Ribs stand closer together the higher they are. Dots here are as large as at the horizon.
    float narrow = sqrt(max(1.0 - leans * leans, 0.05)), turn = (vAt.x - 128.0) / (narrow * uBall.z) - (uMoved[1] + 128.0) / uBall.z;
    mediump vec4 rib = single(vec2((turn - floor(turn + 0.5)) * uBall.z, vAt.y), 1.0 / narrow);
    c = over(vec4(mix(rib.rgb, c * rib.a, 0.5 * air.y), rib.a), c);
    c = over(strip(STRIP1, uMoved[0] * 1.25), c);
    c = mix(c, vec3(0.018, 0.075, 0.160), 0.55 * air.z);
    c = over(strip(STRIP0, uMoved[0]), c);
    mediump float shine = 0.35 * smoothstep(0.25, 0.9, max(c.r, c.g));
    // Lamps are too small to matter in the small picture.
    vec2 on = vec2(vAt.x - uMoved[0], vAt.y);
    mediump vec4 is = uPixel < 0.6 ? texelFetch(uMap, ivec2(int(floor(on.x)) & 511, int(on.y)), 0) : vec4(0.0);
    if (int(is.r * 255.0 + 0.5) == 5) {
        mediump float there = cover(0.40 - length(fract(on) - 0.5), uPixel);
        mediump vec3 light = lin(lamp(int(is.a * 255.0 + 0.5)));
        // One that is off is a dark glass on the wall.
        c = mix(c, light, there * (0.3 + 0.7 * max(light.r, light.g)));
        shine = max(shine, there * max(light.r, light.g));
    }
    c += vec3(0.010, 0.045, 0.085) * air.w;
    outColour = vec4(shown(c), shine);
}
