// The water behind the course. It lies flat and runs out to the horizon, and the sky stands in it upside down.
#include "modern/light.glsl"
#include "modern/noise.glsl"
uniform sampler2D uSky;    // the sky, small and soft, from the horizon upwards
uniform mediump vec3 uFar, uNear;  // its own colour at the horizon and close by
uniform mediump float uMirror;     // how much of the sky it throws back
uniform mediump vec2 uRun;         // after how many lines it has its own colour, and how many are lost in the light at the horizon
uniform vec3 uEye;         // where Sonic is on the map, and how high the camera stands
uniform vec2 uAngle;       // sine and cosine of its turn
uniform float uWidth;      // dots across the picture
uniform float uPixel;      // lines to a pixel
uniform float uTime;       // seconds
in vec2 vAt;
out mediump vec4 outColour;

// The swell leans one way and the other. What is finer than a pixel evens out.
mediump vec2 swell(vec2 p, float cell, float reach)
{
    float far = reach * 1.5 / cell;
    mediump float there = 1.0 / (1.0 + min(far * far, 100.0));
    p /= cell;
    return there < 0.02 ? vec2(0.0) : (vec2(noise(p, 4096.0), noise(p + 51.7, 4096.0)) - 0.5) * there;
}

void main()
{
    float down = max(vAt.y - 128.0, 0.2), scale = uEye.z / down, reach = 128.0 * scale * uPixel / down;
    vec2 side = uAngle.yx, ahead = vec2(uAngle.x, -uAngle.y);
    vec2 p = uEye.xy + side * (128.5 - vAt.x) * scale + ahead * (128.0 * scale - 192.0);
    mediump vec2 lean = swell(p + uTime * vec2(9.0, 5.0), 34.0, reach) + 0.6 * swell(p.yx - uTime * vec2(6.0, 11.0), 13.0, reach);
    mediump float facing = down / length(vec3(vAt.x - 128.0, down, 128.0)), away = 1.0 - clamp(facing + 0.18 * lean.y, 0.0, 1.0);
    mediump float mirror = 0.03 + 0.97 * sq(sq(away)) * away, close_ = smoothstep(0.0, uRun.x, down);
    vec2 up = vec2((vAt.x - 128.0) / uWidth + 0.5, down * 1.3 / 128.0) + lean * vec2(0.04, 0.18);
    mediump vec3 own = mix(lin(uFar), lin(uNear), close_) * (0.85 + 0.6 * lean.x);
    mediump vec3 sky = lin(textureLod(uSky, clamp(up, vec2(0.0), vec2(1.0, 0.98)), 0.0).rgb);
    mediump vec3 c = mix(own, sky * 0.8 + own * 0.35, mirror * uMirror);
    outColour = vec4(shown(mix(vec3(1.0), c, smoothstep(0.0, max(uRun.y, 0.01), down))), 0.0);
}
