#include "common/track.glsl"
layout(location = 0) in vec2 aPlace; // pictures past uBase, or 1000 for the wall at the end, and degrees around the pipe
uniform float uBase, uEnd;
uniform float uHoops[32]; // for each hoop, past uBase: the ring's near and far edge, the arrow's base and tip
uniform float uLeans[8];  // how far each ring leans forward for every radius of height, in ring widths
uniform float uHoopsShown; // rings further on than this are not painted
uniform float uSoft;
out vec2 vPlace;
out vec3 vAt;
out float vHeight;          // from -1 on the floor to 0 at the middle of the open top
flat out vec4 vRing;        // the nearest ring: near and far edge, how far it leans for every radius of height, and how much of it shows
flat out vec3 vArrow;       // the nearest arrow: base and tip, and its half width for every picture from the tip
flat out float vLid;        // 1 on the end wall

const float ROW = 0.25;     // the pictures between two rows of corners, as in PlainPipe

void main()
{
    float a = radians(aPlace.y);
    vec2 across = vec2(sin(a), -cos(a));
    vLid = aPlace.x > 999.0 ? 1.0 : 0.0;
    // The wall at the end is as high as this.
    if (vLid > 0.5 && across.y > -0.18) across = vec2(sign(a) * 0.98367, -0.18);
    vPlace = vec2(min(aPlace.x, uEnd), aPlace.y);
    vHeight = across.y;
    vAt = trackPoint(across, uBase + vPlace.x);
    gl_Position = uViewProjection * vec4(vAt, 1.0);

    // The markings are far apart, so a triangle can only meet the ones nearest to its middle. Its last corner decides, and
    // that is always one of those further on.
    float middle = aPlace.x - 0.5 * ROW, toRing = 1e9, toArrow = 1e9;
    vRing = vec4(-100.0, -100.0, 0.0, 0.0);
    vArrow = vec3(-100.0, -100.0, 0.0);
    for (int i = 0; i < 8; i++) {
        vec4 hoop = vec4(uHoops[i * 4], uHoops[i * 4 + 1], uHoops[i * 4 + 2], uHoops[i * 4 + 3]);
        float lean = uLeans[i] * (hoop.y - hoop.x);
        float far = abs(0.5 * (hoop.x + hoop.y) + lean * (across.y + 0.7) - middle);
        if (far < toRing) {
            toRing = far;
            vRing = vec4(hoop.xy, lean, uSoft > 0.5 ? 1.0 - smoothstep(uHoopsShown - 2.0, uHoopsShown, hoop.x) : step(hoop.x, uHoopsShown));
        }
        far = abs(0.5 * (hoop.z + hoop.w) - middle);
        if (far < toArrow && hoop.w > hoop.z) {
            toArrow = far;
            vArrow = vec3(hoop.zw, 5.2 / (hoop.w - hoop.z));
        }
    }
}
