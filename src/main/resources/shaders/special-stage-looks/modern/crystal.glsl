// A glass ball with a glowing crystal grown inside it, as the blue spheres and the lamps over the half-pipe are. Needs
// modern/light.glsl and spheres/ball.glsl. Ten pairs of faces, none quite where a perfect crystal has them.
precision mediump float;
const int PAIRS = 10;
const float SIZE = 0.74, DENSE = 1.5, GLASS = 1.5;
// Its faces end sharply, so look at two points in each pixel, unless the pixels are too small to tell.
#ifdef PHONE
const float LOOKS = 1.0;
#else
const float LOOKS = 2.0;
#endif
const vec3 FACES[PAIRS] = vec3[PAIRS](
    vec3(0.640, 0.560, 0.526), vec3(-0.500, 0.690, 0.523), vec3(0.560, -0.470, 0.682), vec3(0.650, 0.500, -0.572),
    vec3(0.100, 0.400, 0.911), vec3(-0.120, -0.300, 0.946), vec3(0.960, -0.080, 0.268), vec3(0.880, 0.140, -0.454),
    vec3(0.300, 0.950, 0.087), vec3(-0.440, 0.890, -0.120));
const mat3 TIPPED = mat3(0.866, 0.354, -0.354, -0.470, 0.833, -0.317, 0.171, 0.426, 0.880);   // no face lies flat

// Follow a line inside the crystal to the face where it gets out, and give that face's normal. near: how close it is to
// the next face.
vec3 leave(inout vec3 at, vec3 way, out float near)
{
    // The way to each face is a quotient. Which one is less can be told without dividing, and that is much quicker.
    vec2 first = vec2(9.0, 1.0), next = first;
    vec3 n = vec3(0.0);
    for (int i = 0; i < PAIRS; i++) {
        float along = dot(FACES[i], way), s = along < 0.0 ? -1.0 : 1.0;
        vec2 t = vec2(SIZE - s * dot(FACES[i], at), max(abs(along), 0.0001));
        if (t.x * first.y < first.x * t.y) { next = first; first = t; n = s * FACES[i]; } else if (t.x * next.y < next.x * t.y) next = t;
    }
    at += way * (first.x / first.y);
    near = next.x / next.y - first.x / first.y;
    return n;
}

// What lights the crystal, in its own axes. The second lamp hangs behind us.
struct Lights { vec3 up, lamp, second; };
const vec3 SECOND = vec3(0.72, 0.30, -0.626);

// How bright it is where a ray ends up: lit ground, darker right under the ball, a dark sky with the lamp in it, and a
// weaker lamp behind us.
float shines(vec3 way, Lights l)
{
    float high = dot(way, l.up);
    return mix(0.72, 0.07, smoothstep(-0.12, 0.12, high)) * mix(0.25, 1.0, smoothstep(-0.98, -0.55, high))
         + 2.1 * exp(-11.0 * (1.0 - dot(way, l.lamp))) + 1.5 * exp(-13.0 * (1.0 - dot(way, l.second))) + 0.35 * exp(-sq(high * 6.0));
}

// The light that comes back to us along a line of sight, and how much we see of the one that burns in the middle of the
// crystal. The crystal is denser than the glass around it, so every face in front shows its own piece of the inside.
vec2 glitter(vec3 from, vec3 way, Lights l)
{
    float near;
    vec3 at = from - way * dot(from, way), face = -leave(at, -way, near);
    float light = shines(reflect(way, face), l) * (0.05 + 0.60 * sq(sq(1.0 - max(dot(way, face), 0.05))));
    light += 0.16 * exp(-sq(near / 0.028));   // an edge in front
    way = normalize(refract(way, -face, 1.0 / DENSE));
    float left = 1.0, burns = 0.0;
    for (int i = 0; i < 2 && left > 0.1; i++) {
        burns += left * exp(-12.0 * (dot(at, at) - sq(dot(at, way))));   // by how close this stretch passes
        vec3 n = leave(at, way, near);
        float c = dot(way, n), k = 1.0 - sq(DENSE * GLASS) * (1.0 - c * c), out_ = sqrt(max(k, 0.0));
        float gone = i == 1 ? 1.0 : k > 0.0 ? 0.94 * (1.0 - sq(sq(1.0 - out_)) * (1.0 - out_)) : 0.0;
        light += left * gone * shines(normalize(DENSE * GLASS * way + (out_ - DENSE * GLASS * c) * n), l);
        left *= 1.0 - gone;
        way = reflect(way, n);
    }
    return vec2(min(light, 1.6), burns);
}

// The same for a point of the ball. right, top and back are how we see the crystal, in its own axes. w is a pixel.
vec2 inside(vec2 at, vec3 right, vec3 top, vec3 back, Lights l, float w)
{
    vec2 found = vec2(0.0);
    for (float i = 0.5; i < LOOKS; i++) {
        vec2 p = at + (2.0 * i - LOOKS) * w * vec2(0.125, 0.375);
        p *= min(1.0, 0.995 / length(p));
        vec3 from = right * p.x + top * p.y + back * sqrt(1.0 - dot(p, p));
        found += glitter(from, refract(-back, from, 1.0 / GLASS), l) / LOOKS;
    }
    return found;
}

// How bright the ball is there, a little over 1 at most. Its glass gathers the lamp's light on the side away from it.
float brightness(float light, float facing, float r)
{
    float q = 0.08 + 0.80 * light * (0.62 + 0.55 * smoothstep(0.1, 0.95, 0.5 - 0.5 * facing)) + 0.22 * exp(-4.2 * (1.0 + facing));
    return q * (1.0 - 0.45 * smoothstep(0.74, 1.0, r));
}

float box(vec2 p, vec2 b, float r) { vec2 q = abs(p) - b + r; return r - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0); }

// The glass around it. m is the normal as we see it: to the right, up and towards us. n is the same one where LAMP hangs,
// mirror is where a line of sight goes from there, seen is what it meets, and tint the ball's colour.
vec3 glazed(vec3 c, vec3 tint, vec3 m, vec3 n, vec3 mirror, vec3 seen)
{
    // The polish mirrors more and more towards the edge.
    float graze = 1.0 - m.z, gloss = 0.045 + 0.80 * pow(graze, 4.5), r = length(m.xy);
    c = c * (1.0 - gloss) + seen * gloss * mix(tint, vec3(1.0), smoothstep(0.45, 1.0, graze)) * 0.9;
    // The lamp is a long window to the upper left, brightest at one end. A crescent of light comes from the other side.
    float toward = dot(mirror, LAMP);
    vec2 at = vec2(dot(mirror, ACROSS), dot(mirror, ALONG)) / max(toward, 0.08);
    float window = smoothstep(-0.07, 0.07, box(at, vec2(0.56, 0.23), 0.18)) * mix(1.0, 0.25, smoothstep(-0.50, 0.65, at.x));
    vec2 hot = at + vec2(0.20, 0.0);
    c += vec3(1.0, 0.98, 0.94) * (0.45 * window + 0.70 * exp(-16.0 * dot(hot, hot))) * step(0.0, toward);
    float crescent = smoothstep(0.80, 0.92, r) * (1.0 - smoothstep(0.93, 0.985, r));
    return c + mix(tint, vec3(1.0), 0.35) * 0.30 * crescent * smoothstep(0.55, 0.95, dot(n, vec3(0.7071, 0.35, -0.6133)));
}

precision highp float;
