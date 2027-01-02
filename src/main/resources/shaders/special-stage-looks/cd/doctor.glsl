// Stage 8's face, as CdDoctor measures it on the disc. Columns count from its middle, and it is the same on both sides.
uniform float uFace[40];

const float LOW = -99.0;       // where a part has nothing
const vec3 LIGHT = vec3(-0.30, 0.58, 0.757);    // the way to it: high, in front of him, a little to our left

// The skull: its middle line, half its width, half its height.
#define SKULL vec3(uFace[0], uFace[1], uFace[2])
// A lens: how far out its middle is, its line, half its width and half its height.
#define LENS vec4(uFace[4], uFace[5], uFace[6], uFace[7])
// The tip of the nose: its line, half its width and half its height. Then the first line of its bridge, and half its width.
#define TIP vec3(uFace[8], uFace[9], uFace[10])
#define BRIDGE vec2(uFace[11], uFace[12])
// An ear: how far out, its line and half its height.
#define EAR vec3(uFace[13], uFace[14], uFace[15])

// The upper edge of the moustache, so far out.
float edge(float u)
{
    u *= 0.01;
    return uFace[20] + u * (uFace[21] + u * (uFace[22] + u * (uFace[23] + u * uFace[24])));
}

// What the world around throws on him: the deep blue above, the white horizon behind him and the blue sea below. r: where from.
vec3 world(vec3 r)
{
    vec3 c = mix(vec3(0.020, 0.060, 0.620), vec3(0.005, 0.008, 0.160), smoothstep(0.15, 0.9, r.y));
    c = mix(vec3(0.650, 0.900, 1.000), c, smoothstep(0.0, 0.34, r.y));
    return mix(mix(vec3(0.040, 0.130, 0.420), vec3(0.010, 0.040, 0.200), smoothstep(-0.1, -0.9, r.y)), c, smoothstep(-0.03, 0.03, r.y));
}
