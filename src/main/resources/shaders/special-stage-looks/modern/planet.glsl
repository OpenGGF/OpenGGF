// A planet in sunlight. Needs modern/light.glsl.
struct Sunlight {
    vec3 from;     // the sun
    vec2 dusk;     // where the night begins and where it is full day, by the sun's height
    vec3 air;      // the colour of the air along its rim
    vec3 halo;     // the light around it
    float far;     // how far that reaches, in units of q
};

// q runs from -1 to 1 across it, y down. ground: the light its surface gives back. w: a pixel.
// The colour is multiplied by how much it hides, as light.
vec4 planet(vec2 q, vec3 ground, Sunlight sun, float w)
{
    float r2 = dot(q, q), r = sqrt(r2), z = sqrt(max(1.0 - r2, 0.0));
    float high = dot(vec3(q.x, -q.y, z), sun.from), day = smoothstep(sun.dusk.x, sun.dusk.y, high);
    float edge = cover(1.0 - r, w);
    vec3 c = ground * (0.0015 + day * (0.72 + 0.28 * max(high, 0.0))) + sun.air * pow(1.0 - z, 2.6) * day;
    float beyond = max(r - 1.0, 0.0), toward = clamp(dot(vec2(q.x, -q.y), sun.from.xy) / max(r, 0.001) * 0.7 + 0.45, 0.0, 1.0);
    return vec4(c * edge + sun.halo * pow(exp(-beyond / sun.far) * toward, 1.6) * (1.0 - edge), edge);
}
