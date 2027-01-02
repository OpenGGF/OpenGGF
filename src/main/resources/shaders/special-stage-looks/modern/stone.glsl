// Light goes into a cut stone, meets the facets at the back and comes out again.
#include "modern/light.glsl"
uniform vec3 uTone0, uTone1, uTone2, uTone3;   // the ROM's own colours for it, dark to light
uniform vec3 uGemRight, uGemUp, uGemFront;
in vec3 vPoint;
in vec3 vAt;
in vec3 vEdge;
flat in vec3 vNormal;

vec3 toWorld(vec3 v) { return uGemRight * v.x + uGemUp * v.y + uGemFront * v.z; }

vec3 tone(float light)
{
    float at = clamp(light, 0.0, 1.0) * 3.0;
    return at < 1.0 ? mix(uTone0, uTone1, at) : at < 2.0 ? mix(uTone1, uTone2, at - 1.0) : mix(uTone2, uTone3, at - 2.0);
}

// Lights and darks all around the stone, sharp enough for every facet to pick one.
float around(vec3 r) { return smoothstep(-0.25, 0.40, sin(r.x * 5.3 + 1.1) * cos(r.y * 6.1 - 0.6) + 0.35 * r.y); }

// The two tiers of facets at the back. Weight their light, not their normals.
float facet(vec3 ray, float angle, float outer)
{
    vec2 side = vec2(cos(angle), sin(angle));
    vec3 exitFace = normalize(vec3(side, 0.9));
    vec3 inner = reflect(ray, normalize(vec3(side, -0.8)));
    vec3 rim = reflect(ray, normalize(vec3(side, -1.5)));
    return mix(around(toWorld(reflect(inner, exitFace))), around(toWorld(reflect(rim, exitFace))), outer);
}

vec4 stone()
{
    vec3 view = normalize(vAt);
    vec3 v = vec3(dot(view, uGemRight), dot(view, uGemUp), dot(view, uGemFront)), n = normalize(vNormal);
    // Three looks inside, one for each part of the light, give the stone its fire.
    vec3 fire = vec3(0.0);
    for (int i = 0; i < 3; i++) {
        vec3 in_ = refract(v, n, 0.60 - 0.025 * float(i));
        vec3 q = vPoint + in_ * ((vPoint.z + 0.35) / max(-in_.z, 0.15));
        // Filter each internal edge over a screen pixel. Take the derivatives
        // before choosing a sector, so the wrap at half a turn is invisible.
        const float step_ = PI / 6.0;
        vec2 dx = dFdx(q.xy), dy = dFdy(q.xy);
        float radius = length(q.xy);
        float outer = cover(radius - 0.52, max(length(vec2(dFdx(radius), dFdy(radius))), 0.00001));
        float edge = floor(atan(q.y, q.x) / step_ + 0.5) * step_;
        vec2 across = vec2(-sin(edge), cos(edge));
        float pixel = length(vec2(dot(dx, across), dot(dy, across)));
        float side = cover(dot(q.xy, across), max(pixel, 0.00001));
        fire[i] = mix(facet(in_, edge - 0.5 * step_, outer), facet(in_, edge + 0.5 * step_, outer), side);
    }
    float light = dot(fire, vec3(0.3, 0.45, 0.25));
    vec3 colour = tone(0.01 + 0.52 * light) * (0.78 + 0.36 * fire) + uTone1 * 0.05;
    // The polished outside: one facet or another always catches a lamp.
    vec3 r = toWorld(reflect(v, n));
    float facing = clamp(-dot(v, n), 0.0, 1.0);
    colour += (uTone2 * 0.4 + 0.6) * smoothstep(0.72, 0.90, dot(r, normalize(vec3(-0.35, 0.80, 0.10)))) * 0.55;
    colour += uTone2 * 0.35 * pow(1.0 - facing, 3.0);
    vec3 e = vEdge / max(fwidth(vEdge), vec3(1e-5));
    colour += (uTone2 * 0.42 + 0.05) * (1.0 - smoothstep(0.4, 1.6, min(e.x, min(e.y, e.z))));
    return vec4(shown(colour), 0.05 + 0.15 * light);
}
