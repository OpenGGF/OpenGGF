// Stage 3's ridges, each a silhouette in the haze, and the dark rocks right in front of the base. Between those behind it
// light comes out of the ground.
#include "modern/light.glsl"
#include "modern/noise.glsl"
#include "cd/plate.glsl"

const int ROCK = 41;
const float DOTS = 512.0;

// The disc's blues from dark to white, for the light between the rocks.
float glow(int n) { return n == 39 ? 0.0 : n == 38 ? 1.0 : n % 16 == 0 ? 2.0 : n == 42 ? 7.0 : n == 40 ? 8.0 : float(n - 31); }

vec3 shining(float s)
{
    vec3 c = mix(vec3(0.0, 0.012, 0.30), vec3(0.0, 0.030, 0.75), smoothstep(0.0, 2.5, s));
    c = mix(c, vec3(0.010, 0.120, 1.0), smoothstep(2.0, 4.5, s));
    c = mix(c, vec3(0.070, 0.420, 1.0), smoothstep(4.0, 6.5, s));
    return mix(c, vec3(0.640, 0.950, 1.0), smoothstep(6.0, 8.2, s));
}

// How high it stands out: crests where noise turns round, the small ones on the large ones. There are so many large ones all round.
float spurs(vec2 at, float many)
{
    float sum = 0.0, weight = 0.55, lean = 0.7;
    vec2 p = vec2(at.x * many / DOTS, at.y * 0.065) + 3.0;
    for (int i = 0; i < 5 * once(); i++) {
        float crest = 1.0 - abs(2.0 * noise(p, many) - 1.0);
        sum += crest * crest * weight;
        weight *= 0.55;
        many *= 2.0;
        p = vec2(p.x * 2.0 + p.y * lean, p.y * 2.0) + 5.1;
        lean = -lean;
    }
    return sum;
}

void main()
{
    vec2 at = here();
    bool rocks = uEnds.x > 76.0 && uEnds.x < 100.0;
    // Noise roughens its outline, and draws the light out sideways.
    vec2 coarse = at * 100.0 / DOTS, rough = vec2(cloud(coarse, 100.0, 5 * once(), 0.55), cloud(coarse + 57.0, 100.0, 5 * once(), 0.55)) - 0.5, dots = at - 0.5 + rough * vec2(3.0, 2.6);
    float solid = 0.0, sum = 0.0, lit = 0.0, all = 0.0;
    ivec2 corner = ivec2(floor(dots)) - 2;
    for (int k = 0; k < 36 * once(); k++) {
        ivec2 p = corner + ivec2(k % 6, k / 6);
        int n = number(ivec2(p.x, clamp(p.y, int(uEnds.x), int(uEnds.y) - 1) + 128));
        vec2 off = (vec2(p) - dots) * 0.85;
        float weight = exp(-dot(off, off));
        bool its = uEnds.x < 60.0 ? n % 16 != 0 : uEnds.x < 76.0 ? n == 39 || n == ROCK : n == ROCK;
        all += weight;
        if (its) solid += weight;
        else { sum += glow(n) * weight; lit += weight; }
    }
    float there = cover((solid / all - 0.5) * 2.4, uTexel);
    bool near = uEnds.x > 100.0;
    // Spurs run down from its crest, with gullies in between. What light there is comes from above, and haze lies at its foot.
    vec3 c = uEnds.x < 60.0 ? vec3(0.0, 0.016, 0.50) : uEnds.x < 76.0 ? vec3(0.0, 0.010, 0.31) : vec3(0.0, 0.0035, 0.036);
    if (near) {
        // The light of the water above lies on everything that faces it.
        float up = spurs(at, 33.0) - spurs(at + vec2(-0.47, -0.55), 33.0), crest = 1.0 - smoothstep(0.5, 0.98, solid / all);
        c += vec3(0.002, 0.042, 0.200) * max(0.07 + 1.5 * up + crest * (0.55 + 1.6 * up), 0.0) * (1.0 - 0.75 * smoothstep(114.0, 127.0, at.y));
    } else c *= 1.0 + (spurs(at, 44.0) - spurs(at + vec2(-0.5, -0.7), 44.0)) * 2.6 * (uEnds.x < 76.0 ? 1.0 - smoothstep(uEnds.y - 9.0, uEnds.y - 1.0, at.y) : 1.0);
    if (rocks) {
        vec3 mist = shining(lit > 0.0 ? sum / lit : 0.0) * (0.75 + 0.5 * cloud(at * vec2(51.0 / DOTS, 0.55), 51.0, 4 * once(), 0.55));
        // It lights the rocks from below.
        c += mist * vec3(0.02, 0.06, 0.10) * exp(-max(solid / all - 0.5, 0.0) * 4.0);
        c = mix(mist, c, there);
        there = smoothstep(uEnds.x, uEnds.x + 6.0, at.y + 3.0 * (solid / all) * 2.0);
        there = max(there, cover((solid / all - 0.5) * 2.4, uTexel));
    }
    outColour = vec4(sqrt(c * there), there);
}
