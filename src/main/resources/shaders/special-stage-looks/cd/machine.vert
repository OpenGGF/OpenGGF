#include "cd/circuit.glsl"
layout(location = 0) in vec3 aPoint;
layout(location = 1) in vec3 aFace;
layout(location = 2) in vec3 aSurface;  // finish, ambient light, moving piece
layout(location = 3) in vec4 aPlace;    // map position, quarter turn or radius, part
layout(location = 4) in vec4 aAction;   // travel, flash, blade angle, phase
uniform int uMirror;
uniform float uBehind;
out vec3 vPosition, vNormal, vLocal;
out float vLight;
flat out ivec2 vPart;
flat out vec4 vPlace, vAction;

void main()
{
    int part = int(aPlace.w);
    vec3 p = aPoint, n = aFace;
    float move = aSurface.z;
    if (move == -1.0 || part == 0) {
        float c = cos(aAction.z), s = sin(aAction.z);
        p.xy = mat2(c, s, -s, c) * p.xy;
        n.xy = mat2(c, s, -s, c) * n.xy;
    } else if (move == -2.0) p.x -= aAction.x;
    else if (move == -3.0) p.x += aAction.x;
    else if (move == -4.0) p.y -= aAction.x;
    else p.z += move * aAction.x; // pad and every turn of the spring
    // The belt lights and the seams of the enamel turn with the craft.
    vLocal = part == 0 ? aPoint : p;
    if (part == 0) {
        p *= aPlace.z;
        p.z += aAction.x;
    } else {
        if (part == 1 || part == 2) {
            float hit = aAction.x * clamp(p.z / 9.0, 0.0, 1.0);
            if (part == 1) p.y *= 1.0 + 0.20 * hit;
            else p.xy *= 1.0 + 0.17 * hit;
            p.z *= 1.0 - (part == 1 ? 0.20 : 0.10) * aAction.x;
        }
        int q = (4 - int(aPlace.z)) & 3;
        p.xy = turn(p.xy, q);
        n.xy = turn(n.xy, q);
    }
    p.xy += aPlace.xy;
    float low = reliefAt(length(p.xy - uEye.xy));
    if (part != 0) {
        p.z *= low;
        n.z /= max(low, 0.35);
    }
    vPosition = p;
    vNormal = normalize(n);
    vLight = aSurface.y;
    vPart = ivec2(part, int(aSurface.x));
    vPlace = aPlace;
    vAction = aAction;
    if (uMirror != 0) p.z = -2.0 * SEA * low - p.z;
    gl_Position = uViewProjection * vec4(p - uEye, 1.0);
    if (part == 0) {
        // A craft keeps the disc's shape wherever it is on the screen. Seen
        // truly, one at the side of a wide picture is twice as wide.
        vec4 middle = uViewProjection * vec4(aPlace.xy - uEye.xy, -uEye.z, 1.0);
        gl_Position.x += middle.x / middle.w * (gl_Position.w - middle.w);
    }
    if (part == 0 && uMirror == 0) {
        // Sonic has priority over the saucers even as they meet. Compress
        // only their nearest depths behind him, keeping their own ordering.
        // Machines on the ground keep their true depth and can hide him.
        float w = gl_Position.w;
        gl_Position.z += uViewProjection[3].z * (w / max(w, uBehind + w * 0.1) - 1.0);
    }
}
