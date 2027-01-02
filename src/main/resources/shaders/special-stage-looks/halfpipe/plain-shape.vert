#include "halfpipe/track.glsl"
layout(location = 0) in vec4 aPlace; // a ball: x, y, place along the track, radius (negative for yellow). A rail: x (1 for its ledge), start, end, 0
uniform vec2 uLens; // the projection's x and y scale
uniform vec3 uRight, uAhead; // the camera's right and forward
out float vBall;
out vec2 vDisc;
out vec3 vAt;
out vec3 vUp;

void main()
{
    vBall = aPlace.w;
    vec3 position, right, up, forward;
    trackPose(aPlace.z, position, right, up, forward);
    vUp = normalize(vec3(dot(up, uRight), dot(up, cross(uAhead, uRight)), -dot(up, uAhead)));
    if (aPlace.w != 0.0) {
        vDisc = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
        vAt = trackPoint(aPlace.xy, aPlace.z);
        vec4 at = uViewProjection * vec4(vAt, 1.0);
        // A flat disc facing the camera, a little wider than tall like the ROM's.
        at.xy += vDisc * abs(aPlace.w) * vec2(1.05, 1.0) * uLens;
        // As near as the ball's front, so that it hides the end of its rail. The ROM shows the bottom balls of an
        // arch whole, although they stand half inside the wall, and the wall in front of them is up to a tenth nearer.
        float away = length(vAt), nearer = abs(aPlace.w);
        if (abs(aPlace.x) > 0.93) nearer = max(nearer, min(away * 0.1, 0.45));
        vec4 front = uViewProjection * vec4(vAt * (1.0 - nearer / away), 1.0);
        at.z = front.z / front.w * at.w;
        gl_Position = at;
    } else {
        vDisc = vec2(0.0);
        float along = mix(aPlace.y, aPlace.z, float(gl_VertexID / 2) / 8.0);
        float edge = float(gl_VertexID & 1);
        if (abs(aPlace.x) == 1.0) {
            // A ledge from the middle of the bar to the rim. On hills the sky would show between them.
            vAt = trackPoint(vec2(aPlace.x * mix(0.912, 1.0, edge), 0.023), along);
        } else {
            // A round bar on the rim, bending with it: a ribbon as wide as the bar that always faces the camera.
            vec3 middle = trackPoint(vec2(aPlace.x, 0.024), along);
            vec3 onward = trackPoint(vec2(aPlace.x, 0.024), along + 0.05) - middle;
            vAt = middle + normalize(cross(onward, middle)) * 0.056 * (edge * 2.0 - 1.0);
        }
        gl_Position = uViewProjection * vec4(vAt, 1.0);
    }
}
