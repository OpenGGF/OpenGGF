// Stage 2. Above the clouds, where a banded giant rises.
#include "modern/light.glsl"
#include "cd/behind.glsl"
uniform vec3 uBall;        // the giant: its middle and its radius

void main()
{
    highp vec2 ball = vec2(mod(vAt.x - uMoved[0] - uBall.x + 256.0, 512.0) - 256.0, vAt.y);
    // On a very wide screen there are two. The one further out has gone down behind the clouds.
    ball.y -= 66.0 * smoothstep(250.0, 400.0, abs(vAt.x - ball.x - 128.0));
    mediump float down = vAt.y / 128.0, haze = 0.06 + 0.34 * smoothstep(92.0, 128.0, ball.y), low = exp((vAt.y - 128.0) / 9.0);
    mediump vec3 c = mix(lin(vec3(0.16, 0.30, 0.90)), lin(vec3(0.50, 0.70, 1.0)), down * sqrt(down));
    mediump vec4 giant = single(ball, 1.0);
    // All the air between it and us is in front of it.
    c = over(vec4(mix(giant.rgb, c * giant.a, haze), giant.a), c);
    // Mist lies between the banks, and more of it before the farther ones.
    mediump vec3 mist = lin(vec3(0.80, 0.90, 1.0));
    c = over(strip(STRIP0, uMoved[0]), c);
    c = mix(c, mist, 0.55 * low);
    c = over(strip(STRIP1, 0.5 * (uMoved[0] + uMoved[1])), c);
    c = mix(c, mist, 0.40 * low);
    c = over(strip(STRIP2, uMoved[1]), c);
    c = mix(c, mist, 0.35 * low * low);
    outColour = vec4(shown(c), 0.0);
}
