#include "modern/light.glsl"
#include "spheres/horizon.glsl"
in vec2 vPart, vAt;
flat in vec4 vDetail;
out vec4 outColour;

// Contact, then the first few lines of the reflected sphere before the glaze blurs them away.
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
    vec2 p = vPart * vec2(1.54, 1.23);
    float shadow = exp(-sq(p.x) * 1.8 - sq(p.y * 2.95));
    float dark = shadow * (0.43 + 0.23 * exp(-sq(p.x) * 3.0 - sq(p.y * 4.0)));
    vec3 tint = type == 2.0 ? vec3(0.10, 0.28, 1.0) : type == 1.0 ? vec3(0.82, 0.04, 0.08)
              : type == 3.0 ? vec3(0.82, 0.87, 0.99) : vec3(1.0, 0.77, 0.08);
    float reflection = 1.0 - smoothstep(0.78, 1.12, length(p - vec2(0.0, 0.97)));
    reflection *= 0.23 * (1.0 - smoothstep(0.0, 1.1, abs(p.y)));
    float floor_ = smoothstep(0.0, 2.0, insideBall(vAt));
    outColour = vec4(tint * reflection, dark + reflection) * vDetail.y * floor_;
}
