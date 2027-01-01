// How many logical pixels inside the limb. The discriminant is zero on
// the limb, so dividing by its gradient gives the distance near it.
uniform float uWidth;
uniform vec3 uEye;
uniform vec2 uRadius;

float insideBall(vec2 at)
{
    vec2 ray = at / uEye.z;  // from the middle of the picture, y down
    float slope = (uEye.x - uEye.y) * sqrt(0.5);
    float b = (uEye.x + uEye.y) * sqrt(0.5) + slope * ray.y;
    float d = b * b - (1.0 + dot(ray, ray)) * uRadius.y;
    vec2 gradient = vec2(0.0, b * slope) - ray * uRadius.y;
    return d * (0.5 * uEye.z) / max(length(gradient), 1.0);
}

// The depth of a solid ring or stone measures its distance from the crest.
// Reveal its lower edge through the horizon as it rolls into view.
uniform vec2 uPictureSize;
uniform float uOver;
bool behindCrest()
{
    vec2 at = (gl_FragCoord.xy / uPictureSize - 0.5) * vec2(uWidth, -224.0);
    float room = (0.5 - gl_FragCoord.z) * uOver;
    return insideBall(at) > max(0.0, room);
}
