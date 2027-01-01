#include "modern/stone.glsl"
#include "spheres/horizon.glsl"
uniform bool uChaos;
uniform float uTilt;
out vec4 outColour;

// Reflections from twelve facets under the pale table. Lose the fine
// rays towards the centre where several of them would share a pixel.
vec3 tableLight(vec3 eye, float glare)
{
    vec2 q = vPoint.xy;
    const float step_ = PI / 6.0;
    float angle = floor(atan(q.y, q.x + 1e-6) / step_ + 0.5) * step_;
    vec2 across = vec2(-sin(angle), cos(angle));
    float pixel = max(length(vec2(dot(dFdx(q), across), dot(dFdy(q), across))), 1e-5);
    float d = dot(q, across);
    vec3 ray = refract(-eye, vec3(0, 0, 1), 0.58);
    float light = mix(facet(ray, angle - step_ * 0.5, 0.0), facet(ray, angle + step_ * 0.5, 0.0), cover(d, pixel));
    float reach = smoothstep(1.0, 5.0, length(q) / pixel);
    float line = cover(0.013 - abs(d), pixel) * reach;
    vec3 pale = mix(uTone3, vec3(1.0), 0.015 + 0.12 * reach * light);
    // Keep the rays cut into the pale face even when it meets the light.
    pale = mix(pale, vec3(1.0), glare * (0.095 + 0.86 * (1.0 - smoothstep(-0.25, 0.31, q.y))));
    return mix(pale, mix(uTone2, vec3(1.0), light * (1.0 - 0.77 * glare)), line * 0.58);
}

vec4 chaos()
{
    // The z components give the true tilt even when the silhouette is stretched.
    vec3 eye = vec3(0.0, uGemUp.z, uGemFront.z);
    vec3 vertical = vec3(0.0, eye.z, -eye.y);
    float flash = around(toWorld(reflect(-eye, vNormal)));
    float up = dot(vertical, vNormal);

    // From above, the far edge is the darkest part of the crown.
    vec3 ring = tone(0.13 + 0.32 * flash - 0.35 * up);
    float glare = smoothstep(0.045, 0.28, uTilt);
    // Pale lip beneath the table, with the sides in shade.
    float sides = smoothstep(0.48, 0.74, abs(vNormal.x));
    vec3 rim = mix(ring * 0.84, uTone3 * (0.66 + 0.34 * flash), smoothstep(0.40, 0.88, -up));
    ring = mix(ring, mix(rim, ring * 0.54, sides), glare);
    ring += glare * (1.0 - sides) * 0.43 * uTone2 * smoothstep(0.47, 0.8, up);
    vec3 table = tableLight(eye, glare);
    vec3 face = vNormal.z > 0.99 ? table : ring;

    // Side on, a dark cap over a bright waist and a pale lower half.
    vec3 body = tone(0.35 + 0.31 * flash - 0.47 * smoothstep(0.35, 0.65, up));
    vec3 pale = mix(uTone3, vec3(1.0), 0.04 + 0.38 * flash);
    vec3 side = mix(body, pale, smoothstep(0.0, 0.22, -up));
    vec3 colour = mix(face, side, smoothstep(0.28, 0.96, -uTilt));

    vec3 e = vEdge / max(fwidth(vEdge), vec3(1e-5));
    float edge = 1.0 - smoothstep(0.25, 1.6, min(e.x, min(e.y, e.z)));
    colour += (uTone3 * (0.025 + 0.044 * flash) + 0.012) * edge;
    return vec4(shown(colour), 0.05 + 0.15 * flash);
}

void main()
{
    outColour = uChaos ? chaos() : stone();
    if (behindCrest()) discard;
}
