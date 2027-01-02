// A corner of the pipe or of a hoop on it, with all of its light that changes slowly.
#include "halfpipe/scene.glsl"
out vec2 vPlace;       // s, degrees around the pipe
out vec3 vAt;          // from the eye
out vec3 vView;        // the same, in the pipe's own right, up and forward
out mediump vec4 vGlass;       // the glass here, and in alpha the lamplight
out mediump vec4 vEnamel;      // the enamel here, and in alpha how much the glass hides
out float vRoll;       // how far round the rolled lip, in radians
flat out float vLip;   // 1 for a triangle of the lip; its last corner decides, the one further right

// As in Shapes: how far the frame stands off the glass, half the width of the lip, and where the wall ends.
const float RAISED = 0.013, LIP = 0.026, RIM_TOP = 91.3;
const vec3 INK = vec3(0.031, 0.043, 0.139);

void surface(float s, float degrees, float height, float roll)
{
    float a = radians(degrees), side = abs(degrees);
    vec2 wall = vec2(sin(a), -cos(a)), along = vec2(-wall.y, wall.x) * sign(degrees);
    vec2 across = wall * (1.0 - RAISED * height + LIP * (1.0 - cos(roll))) + along * LIP * sin(roll);
    vec3 p, r, u, f;
    trackPose(s, p, r, u, f);
    vAt = p + r * across.x + u * across.y;
    vView = vec3(dot(vAt, r), dot(vAt, u), dot(vAt, f));
    gl_Position = uViewProjection * vec4(vAt, 1.0);
    vPlace = vec2(s, degrees);
    vRoll = roll;
    vLip = roll > 0.0 || degrees <= -RIM_TOP ? 1.0 : 0.0;

    float d = length(vAt), light = lamplight(s), grazing = sq(1.0 - clamp(dot(vView.xy, wall) / d, 0.0, 1.0));
    // Pools of light under the arches lead the eye along. Between them, and far off, the glass is deep.
    float near = 1.0 - smoothstep(1.0, 5.5, s - uNow), key = 0.62 * near + 0.18 * cos(a) + 0.14 * min(light, 1.2) + 0.09;
    vec3 glass = mix(uPipe2 * vec3(0.51, 0.62, 0.84) + INK * 0.25, uPipe1 * 0.90, smoothstep(0.02, 0.72, key));
    glass = mix(glass, uPipe0, smoothstep(0.50, 1.05, key));
    glass = lin(mix(glass, vec3(0.105, 0.25, 0.63), 0.19 * grazing)) * (0.94 + 0.20 * light);
    vec3 enamel = mix(mix(lin(uStripe0), lin(uStripe1), smoothstep(2.4, 4.6, d)), lin(uStripe2), smoothstep(4.4, 8.0, d));
    enamel *= (1.14 - 0.24 * smoothstep(3.0, 8.0, d) + 0.30 * light) * (0.93 + 0.07 * cos(a * 1.2));
    // The rails light the rim below them.
    float lit = raillight(s) * exp((side - 90.0) * 0.13);
    vGlass = vec4(glass + (glass * 0.8 + lin(uYellow) * 0.12) * lit, light);
    vEnamel = vec4(enamel + (enamel * 0.7 + lin(uYellow) * 0.14) * lit, clamp(mix(0.72, 0.84, dot(uPipe0, vec3(0.33))) + 0.16 * grazing, 0.0, 1.0));
}
