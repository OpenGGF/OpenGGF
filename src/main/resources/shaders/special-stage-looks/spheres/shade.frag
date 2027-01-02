#include "modern/light.glsl"
#include "spheres/around.glsl"
in vec2 vPart, vAt;
flat in vec4 vDetail;
flat in vec3 vCentre;
flat in vec4 vStands;
flat in vec3 vSize;
flat in float vStays;
flat in mediump vec4 vGlow;
flat in float vRed;
uniform mediump vec3 uStone;
out mediump vec4 outColour;

// What a ball does to the glazed ground below it: shade, the lamp's shadow, and its own image upside down.
void main()
{
    float type = vDetail.x;
    if (type == 0.0) {
        // Both runners have the same shadow. Use the distance to the closer centre.
        float apart = vDetail.w;
        vec2 at = vPart * vec2(20.0, 17.0 + apart);
        at.y = abs(at.y) - apart;
        float r = length(at / vec2(16.0, 13.5));
        outColour = vec4(0.0, 0.0, 0.0, 0.5 * (1.0 - smoothstep(0.78, 1.22, r)));
        return;
    }
    // Nothing of it reaches the corners.
    float reach = length(vPart);
    if (reach >= 1.0) {
        outColour = vec4(0.0);
        return;
    }
    // Where this pixel looks at the ground. Put the ground just under the ball.
    vec2 ray = vAt / uEye.z, yz = vec2(1.0 + ray.y, 1.0 - ray.y) * sqrt(0.5);
    float tall = vStands.w - vSize.x;
    float b = dot(yz, uEye.xy), c = dot(uEye.xy, uEye.xy) - tall * tall;
    float d = b * b - (1.0 + dot(ray, ray)) * c;
    vec3 way = vec3(ray.x, -yz.x, yz.y);
    vec3 look = way * (c / (b + sqrt(max(0.0, d))));   // from the camera to the ground
    vec3 q = (look - vCentre) / vSize.x, up = normalize(look + vec3(0.0, uEye.x, -uEye.y));
    float above = smoothstep(0.0, 2.0, insideBall(vAt));
    precision mediump float;
    float dark = 1.0 - daylight(q);
    dark *= 1.0 - smoothstep(1.9, 2.3, reach * 2.3);

    float ground = above * vDetail.y * vStays;
    if (type == 4.0) {
        // A ring stands on one point of its rim.
        float foot = exp(-1.9 * max(0.0, dot(q, q) - 1.0));
        outColour = vec4(vec3(0.95, 0.66, 0.07) * 0.14, 0.52) * foot * ground;
        return;
    }

    if (type > 10.0) {
        // The ground picks up the light through the stone. The Super Emerald
        // rests on its point, so its contact shadow is tighter.
        vec3 foot = q + vStands.xyz;
        float pool = exp(-(type == 13.0 ? 4.5 : 2.1) * dot(foot, foot));
        float spill = 0.17 * dark * (1.0 - pool);
        outColour = vec4(uStone * spill, 0.66 * dark + 0.40 * pool) * ground;
        return;
    }

    // Glass bundles the lamp's light into the middle of its shadow, in its own colour.
    float below = -dot(q, LAMP), spot = exp(-9.0 * max(0.0, dot(q, q) - below * below)) * smoothstep(0.7, 1.2, below);
    spot *= type < 3.0 ? 0.68 : 0.0;

    // The line of sight after the glaze. The image is sharp at the foot and fades with height.
    way = normalize(way);
    highp vec3 sight = reflect(way, up);
    highp float along = -dot(q, sight);
    float miss = length(q + sight * along);
    float soft = 0.03 + 0.10 * max(0.0, along);
    float image = (1.0 - smoothstep(1.0 - soft, 1.0 + soft, miss)) * step(0.0, along);
    float grazing = 1.0 + dot(way, up);
    float mirror = image * (0.20 + 0.45 * grazing * grazing) * (1.0 - smoothstep(0.6, 2.6, along));
    vec3 tint = type < 3.0 ? mix(vec3(0.07, 0.20, 0.86), vec3(0.72, 0.03, 0.05), vRed)
              : type == 3.0 ? vec3(0.52, 0.53, 0.56) : vec3(0.80, 0.50, 0.06);
    // A crystal also lights the glass it stands on.
    float pool = 0.0;
    if (type < 3.0) {
        float far = max(1.0, dot(q, q));
        pool = ground * (1.0 - smoothstep(1.5, 2.3, reach * 2.3)) / (far * sqrt(far));
        dark *= 1.0 - 0.45 * pool;
    }
    dark *= ground;
    mirror *= ground;
    spot *= ground * (1.0 - mirror);
    float reflection = mirror * (0.55 + 0.45 * smoothstep(-1.0, -0.2, -miss));
    outColour = vec4(tint * (reflection + spot), 1.0 - (1.0 - dark) * (1.0 - mirror) * (1.0 - 0.08 * pool));
    outColour.rgb += (type > 1.0 && type < 2.0 ? glowOf(turning(type, length(q))) : vGlow.rgb) * 0.50 * pool * (1.0 - mirror);
}
