// The night sky: the ROM's colours gathered along the horizon, stars, and its diamonds as cut stones.
#include "modern/scene.glsl"
uniform vec2 uTurned;      // lines the sky has turned to the left, never wrapped, and rolled down the screen
uniform float uWhole;      // 0 for the small one behind the glass, which has no use for what is small
uniform vec3 uGem0, uGem1, uGem2, uGem3;
uniform sampler2D uNoise;
in vec3 vRay;
in vec3 vInto;
in vec2 vOff;
flat in vec4 vEnd;
flat in float vThere;
out vec4 outColour;

const float REPEAT = 341.4; // two of the ROM's sky pictures to every bend, in lines
const float COLUMN = REPEAT / 8.0, LINE = SKY / 8.0;    // from one of its diamonds to the next

vec3 stars(vec2 at, float size, float amount)
{
    vec2 cell = floor(at / size), in_ = at / size - cell;
    float r = hash(cell), q = hash(cell + 71.3), k = hash(cell + 13.7);
    if (r > amount) return vec3(0.0);
    vec2 off = (in_ - vec2(0.2 + 0.6 * q, 0.2 + 0.6 * k)) * size;
    float power = 0.3 + 0.7 * hash(cell + 5.1);
    float twinkle = 0.75 + 0.25 * sin(uTime * (1.0 + 2.0 * q) + r * 60.0);
    float core = exp(-dot(off, off) * 1.6);
    float cross_ = (exp(-abs(off.x) * 3.5) * exp(-abs(off.y) * 0.75) + exp(-abs(off.y) * 3.5) * exp(-abs(off.x) * 0.75)) * step(0.55, power);
    return mix(vec3(0.75, 0.88, 1.0), vec3(1.0, 0.95, 0.85), k) * (core + 0.55 * cross_) * power * twinkle;
}

// A slowly turning eight-sided stone. at is in half-sizes from its middle, y down.
vec4 stone(vec2 at, float turn, vec3 colour, float w)
{
    float room = 1.0 - abs(at.y);
    float a = mod(turn, PI * 0.5), sn = sin(a), cs = cos(a), broad = max(sn, cs);
    float outline = (broad * room - abs(at.x)) / w * 0.7;
    if (outline <= -1.0) return vec4(0.0);
    float q = at.x / max(room, 0.001);
    float face = a - PI * 0.25;
    if (q > sn) face = a + PI * 0.25;
    if (q < -cs) face = a - PI * 0.75;
    vec3 n = vec3(sin(face) * 0.72, at.y < 0.0 ? 0.69 : -0.69, cos(face) * 0.72);
    float key = max(dot(n, vec3(-0.45, 0.65, 0.61)), 0.0), low = max(dot(n, vec3(0.2, -0.9, 0.35)), 0.0);
    float glint = pow(max(dot(n, normalize(vec3(-0.35, 0.35, 0.87))), 0.0), 24.0);
    // The far facets show through the near ones, turning the other way.
    float back = step(0.0, at.x * cos(a * 2.0) + (at.y - 0.1) * 0.6) * 0.5 + step(0.0, abs(at.x) * 1.3 - 0.55 * room) * 0.5;
    vec3 c = colour * (0.14 + 0.85 * key + 0.30 * back) + mix(colour, vec3(1.0, 0.8, 0.5), 0.12) * low * 0.45 + glint * 0.7;
    float seam = min(min(abs(q - sn), abs(q + cs)) * room, abs(at.y));
    c += (colour * 0.6 + 0.06) * exp(-seam * seam / (w * w * 1.5 + 0.0003));
    c += colour * 0.7 * exp(-sq(max(outline, 0.0) * w * 1.4 / 0.05));
    return vec4(c, clamp(outline + 0.5, 0.0, 1.0));
}

void main()
{
    // It hangs round the camera on an upright cylinder, however steep the track is, and so it can roll without end.
    float row = HORIZON - atan(vRay.y, length(vRay.xz)) * 321.0 - uTurned.y;
    vec2 at = vec2(uTurned.x + atan(vRay.x, vRay.z) * 321.0, row);

    vec3 colour = skyLight(row);
    float cloud = texture(uNoise, at / vec2(REPEAT * 1.5, SKY * 1.5)).r, wisp = texture(uNoise, at / vec2(REPEAT * 0.75, SKY * 0.75) + 0.37).r;
    colour *= 0.70 + 0.70 * cloud;
    float night = smoothstep(20.0, 125.0, abs(mod(row - HORIZON + SKY * 0.5, SKY) - SKY * 0.5));
    colour += (lin(uPipe1) * 0.10 + vec3(0.020, 0.006, 0.045)) * smoothstep(0.42, 0.80, cloud * 0.6 + wisp * 0.4) * min(night + 0.2, 1.0);
    if (uWhole > 0.5) colour += (stars(at, 26.0, 0.55) + stars(at + 300.0, 15.0, 0.35) * 0.5) * min(night + 0.35, 1.0);

    // The ROM's great diamond made of diamonds, one to every repeat, tip to tip above and below.
    // The gaps between them are full of smaller stones, far off in the night.
    float w = fwidth(row) + 0.0001, first = floor((row - 2.0) / LINE - 0.5);
    float home = at.x - floor(at.x / REPEAT + 0.5) * REPEAT, column = floor(home / COLUMN + 0.5);
    for (float i = 0.0; i < 2.0; i++) {
        float n = first + i, high = abs(mod(n, 8.0) - 3.5);    // 0.5 in the widest lines, 3.5 at the tips
        bool great = abs(column) < 3.6 - high;
        float seed = mod(column, 8.0) * 3.1 + n * 7.7;
        float size = great ? 1.0 : 0.20 + 0.30 * hash(vec2(seed, 3.0));
        vec3 paint = lin(high > 3.0 ? uGem0 : high > 2.0 ? uGem1 : high > 1.0 ? uGem2 : uGem3);
        vec2 middle = vec2(column * COLUMN, 18.0 + n * LINE + sin(uTime * 0.7 + seed) * 1.2);
        vec4 gem = stone((vec2(home, row) - middle) / vec2(COLUMN * 0.5, 17.0) / size, uTime * 0.35 + seed, great ? paint : paint * 0.6, w / 17.0 / size);
        // They let less of the sky through where it is bright, and so keep their colour.
        colour = mix(colour, gem.rgb + colour * 0.25 * night, gem.a * mix(0.96, 0.86, night));
    }
    // Further on than it is drawn, the pipe has turned away. So its far end is a wall with a rim along the top,
    // as in the ROM, and the sky begins above that, with a soft light where the track goes.
    float light = exp2(-dot(vOff, vOff)) * vThere * uWhole;
    vec2 wall = vInto.xy * (vEnd.z / max(vInto.z, 0.001)) - vEnd.xy;
    float pixel = fwidth(wall.y) + 0.0001;
    vec3 turned = lin(uPipe2) * mix(vec3(0.09, 0.12, 0.18), vec3(0.30, 0.34, 0.44), smoothstep(-0.95, 0.0, wall.y)) + vec3(0.002, 0.004, 0.012);
    turned = mix(turned, lin(uStripe1) * 0.65, cover(wall.y + 0.13, pixel));
    colour = mix(colour, vec3(1.0, 0.61, 0.36), light * 0.55) + vec3(0.30, 0.22, 0.10) * light * light * light;
    colour = mix(colour, turned, cover(min(-wall.y, 1.02 - length(wall)), pixel) * vEnd.w * uWhole);
    outColour = vec4(shown(colour), 0.0);
}
