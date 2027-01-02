#include "halfpipe/scene.glsl"
uniform vec3 uLens;        // half the picture in tangents, and the horizon's place
uniform vec2 uLean;        // cosine and sine of how far the camera leans
uniform vec3 uRight, uUp, uForward;
out vec3 vRay;             // right, up and ahead of the camera as it would be without its lean
out vec3 vInto;            // the way out into the world, in the right, up and forward of the pipe's far end
out vec2 vOff;             // from where the track runs out of sight, in the size of the light there
flat out vec4 vEnd;        // the middle of that end in the same terms, and 1 for a look straight into it
flat out float vThere;     // how much light is there

// That end lies straight on from the track 20.5 pictures ahead, and just short of where the solid part of the track
// stops. So it stays while a bend comes up in front of it, until that is solid too.
const float FROM = 20.5, ON = 4.2 * UNITS;

void main()
{
    vec2 at = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
    vec2 off = vec2(at.x * uLens.x, (at.y - uLens.z) * uLens.y);
    vRay = vec3(off.x * uLean.x + off.y * uLean.y, off.y * uLean.x - off.x * uLean.y, 1.0);
    vec3 ray = uForward + uRight * off.x + uUp * off.y, p, r, u, f;
    trackPose(uNow + FROM, p, r, u, f);
    p += f * ON;
    vInto = vec3(dot(ray, r), dot(ray, u), dot(ray, f));
    vEnd = vec4(dot(p, r), dot(p, u), dot(p, f), smoothstep(0.9945, 0.9986, dot(normalize(p), f)));
    float ahead = dot(p, uForward);
    vThere = smoothstep(0.55, 0.85, ahead / length(p));
    vOff = (off - vec2(dot(p, uRight), dot(p, uUp)) / max(ahead, 0.1)) * 321.0 / vec2(27.0, 18.0);
    gl_Position = vec4(at, 0.99999, 1.0);
}
