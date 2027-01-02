#include "cd/circuit.glsl"
uniform int uMirror;
in vec3 vPosition, vNormal, vLocal;
in float vLight;
flat in ivec2 vPart;
flat in vec4 vPlace, vAction;
out vec4 outColour;

const int STEEL = 0, RUBBER = 1, LAMP = 2, BLUE = 3, BRIGHT = 4, BOLT = 5,
    DOME = 6, STAR = 7, PAD = 8, WHITE = 9, YELLOW = 10, PLATE = 11, GLASS = 12,
    DARK = 13, BLADE = 14, HUB = 15, JAW = 16, PIT = 17, TRIM = 18,
    ENAMEL = 19, LENS = 20, RIB = 21, BEAD = 22;

// Below-ground pieces can only be seen through the top of their own shaft.
bool underStone(vec3 ray)
{
    vec2 at = vPosition.xy - ray.xy * (vPosition.z - 0.9 * reliefAt(length(ray.xy))) / ray.z - vPlace.xy;
    return vPart.x == 3 ? dot(at, at) > (23.85 * 23.85) : max(abs(at.x), abs(at.y)) > 13.4;
}

precision mediump float;

void main()
{
    int part = vPart.x, finish = vPart.y;
    highp vec3 ray = vPosition - uEye;
    if ((part == 3 || part == 5) && vLocal.z < 0.6 && underStone(ray)) discard;
    if (uMirror != 0) ray.z = vPosition.z + uEye.z + 2.0 * SEA * reliefAt(length(ray.xy));
    highp vec3 facing = normalize(vNormal);
    vec3 eye = normalize(-ray), n = facing;
    float hit = vAction.y;
    float fine = clamp(1.35 - length(ray.xy) / 260.0, 0.0, 1.0);
    highp vec2 at = abs(facing.z) > 0.6 ? vPosition.xy : vec2(dot(vPosition.xy, vec2(-facing.y, facing.x)), vLocal.z);
    highp float lod = clamp(log2(max(length(ray) * 0.016, 1.0)), 0.0, 5.0);
    vec3 sand = textureLod(uSurfaces, surfaceUV(CAST, at / 40.0), lod).rgb - 0.5;
    float broad = textureLod(uSurfaces, surfaceUV(STAIN, vPosition.xy / 73.0), lod).r - 0.5;
    float grain = sand.r * fine, gloss = 0.35, metal = 0.0;
    vec3 base, glow = vec3(0.0);
    vec3 steel = mix(lin(uShade), vec3(0.34), 0.55);

    if (finish == RUBBER || finish == PAD) {
        base = (finish == PAD ? vec3(0.96, 0.017, 0.004) : lin(uRed) * vec3(0.80, 1.5, 1.0) + 0.005);
        base *= 1.0 + 0.20 * grain + 0.25 * broad;
        if (finish == PAD) base *= 1.0 - 0.18 * cover(0.35 - abs(length(vLocal.xy) - 5.6), max(0.25, lod));
        glow = base * hit * 0.86;
        gloss = 0.41;
    } else if (finish == LAMP) {
        // Four bulbs behind the frosted plate.
        highp float d = mod(vLocal.x, 7.0) - 3.5;
        float bulbs = exp(-d * d / 5.0 - vLocal.y * vLocal.y / 9.0);
        float edge = smoothstep(11.6, 13.6, abs(vLocal.x)), top = smoothstep(0.1, 0.9, n.z);
        base = mix(vec3(0.30), lin(uLamp), 0.7) * 0.5;
        glow = lin(uLamp) * mix(0.34, (0.55 + 0.37 * bulbs) * (1.0 - edge * 0.25), top) + 0.14 * bulbs * top;
        glow = mix(glow, vec3(1.35, 1.30, 1.22), hit * 0.88);
        gloss = 0.5;
    } else if (finish == BLUE) {
        base = vec3(0.01, 0.03, 0.2);
        glow = mix(vec3(0.05, 0.16, 1.0), vec3(0.7, 0.85, 1.3), hit);
    } else if (finish == DOME) {
        base = vec3(0.010, 0.025, 0.34);
        glow = vec3(0.01, 0.035, 0.42) * (0.35 + 0.9 * exp(-dot(vLocal.xy, vLocal.xy) / 40.0)) * (1.0 + 2.5 * hit);
        gloss = 0.84;
    } else if (finish == STAR) {
        base = mix(vec3(1.0, 0.57, 0.05), vec3(1.0, 0.94, 0.8), smoothstep(0.20, 0.95, dot(n, SUN)));
        glow = base * (0.30 - 0.015 * length(vLocal.xy)) + vec3(1.0, 0.85, 0.5) * hit;
    } else if (finish == WHITE) {
        base = vec3(0.72, 0.71, 0.67);
    } else if (finish == YELLOW) {
        base = mix(lin(uAmber), lin(uYellow), 0.78) * vec3(0.95, 0.8, 1.0) * (1.0 + 0.20 * grain + 0.2 * broad);
        gloss = 0.43;
    } else if (finish == GLASS) {
        float run = 0.5 + 0.5 * sin(vLocal.y * 0.17 + vAction.w);
        float top = smoothstep(0.3, 0.95, n.z);
        base = lin(uLamp) * 0.35;
        glow = lin(uLamp) * (0.35 + 0.57 * top) * (0.55 + 0.6 * sq(run)) + 0.16 * top * pow(run, 6.0);
        glow = mix(glow, vec3(0.95, 1.12, 1.15), hit * 0.72);
        gloss = 0.62;
    } else if (finish == HUB) {
        base = vec3(0.6);
        glow = vec3(1.0, 0.92, 0.62) * (0.8 + hit);
    } else if (finish == PIT) {
        highp float rib = abs(fract(vLocal.z / 5.0) - 0.5);
        base = vec3(0.05, 0.05, 0.06) * (0.6 + 0.8 * smoothstep(0.1, 0.25, rib));
        if (part == 5) glow = vec3(0.44, 0.03, 0.005) * smoothstep(6.0, 30.0, -vLocal.z);
        gloss = 0.07;
    } else if (finish == ENAMEL) {
        base = mix(vec3(0.27, 0.15, 0.80), vec3(0.045, 0.29, 0.91), max(0.0, vAction.w));
        base *= 0.75 + 0.4 * smoothstep(0.3, 1.4, vLocal.z);
        highp float angle = fract(atan(vLocal.y, vLocal.x + 0.00001) * 4.0 / PI);
        highp float seam = min(abs(angle - 0.5) * length(vLocal.xy) * PI / 4.0, abs(vLocal.z - 1.1));
        base *= 1.0 - 0.42 * cover(0.008 - seam, 0.015) * step(0.8, vLocal.z);
        gloss = 0.69;
    } else if (finish == RIB || finish == LENS || finish == BEAD) {
        base = vec3(0.26);
        if (finish == BEAD) {
            highp float lamp = floor(atan(vLocal.y, vLocal.x) * (10.0 / PI) + 0.5);
            base = vec3(0.25, 0.18, 0.04);
            glow = vec3(1.0, 0.73, 0.12) * mix(0.12, 1.2, abs(mod(lamp, 2.0) - hit));
        } else if (finish == LENS) glow = vec3(0.18, 0.38, 0.95);
        else glow = (vAction.w == 0.0 ? vec3(1.0, 0.83, 0.12) : vec3(0.80, 0.88, 1.0))
                  * (0.68 + 0.28 * hit);
    } else if (finish == DARK) {
        base = vec3(0.012);
    } else {
        base = vec3(0.060, 0.065, 0.080);
        metal = 0.55;
        if (finish == BRIGHT || finish == BOLT) {
            base = vec3(0.46, 0.475, 0.50);
            metal = finish == BRIGHT ? 0.75 : 0.88;
            gloss = finish == BRIGHT ? 0.34 : 0.5;
        } else if (finish == PLATE) base = steel;
        else if (finish == BLADE) base = mix(steel, vec3(0.62), 0.6);
        else if (finish == TRIM) base = vec3(0.60);
        else if (finish == JAW) {
            base = mix(lin(uShade), vec3(0.24), 0.35);
            highp vec2 q = vec2(vLocal.x + vLocal.y, vLocal.x - vLocal.y) * (0.7071 / 3.4);
            highp vec2 f = abs(fract(q) - 0.5) * 3.4;
            if (mod(floor(q.x) + floor(q.y), 2.0) > 0.5) f = f.yx;
            highp float bump = length(max(f - vec2(0.0, 1.05), 0.0));
            base *= 1.0 + 0.55 * cover(0.42 - bump, max(0.24, lod)) * fine;
            metal = 0.35;
        }
        base *= 1.0 + 0.4 * grain + 0.38 * broad;
    }
    float dirt = part == 0 ? 0.0 : 0.45 * clamp(0.9 * (1.0 - vLight)
            + 0.35 * (1.0 - smoothstep(0.0, 2.5, vLocal.z)) + 0.6 * broad, 0.0, 1.0);
    base = mix(base, vec3(0.055, 0.05, 0.04), dirt);
    gloss *= 1.0 - 0.5 * dirt;
    n = normalize(n + vec3(sand.gb, 0.0) * 0.095 * fine * (1.0 - step(0.55, gloss)));
    float key = max(dot(n, SUN), 0.0), hot = max(dot(n, normalize(SUN + eye)), 0.0);
    vec3 ground = lin(textureLod(uDistant, (vPosition.xy + n.xy * 12.0) / 4096.0, 2.0).rgb);
    vec3 fill = mix(ground * 0.6, vec3(0.36, 0.38, 0.43), 0.5 + 0.5 * n.z) * vLight;
    vec3 colour = base * (1.0 - 0.85 * metal) * (key * vec3(0.98, 0.92, 0.85) * smoothstep(0.0, 0.45, vLight) + fill);
    vec3 r = reflect(-eye, n);
    vec3 world = mix(ground * 0.6, overhead(r, gloss), smoothstep(-0.25, 0.25, r.z));
    float fresnel = pow(1.0 - clamp(dot(eye, n), 0.0, 1.0), 5.0);
    colour += base * metal * world * (0.45 + 0.9 * vLight);
    colour += (1.0 - metal) * (0.025 + 0.4 * fresnel * gloss) * world * (0.3 + 0.7 * vLight);
    colour += mix(vec3(1.0), base * 1.6, metal) * pow(hot, 10.0 + 150.0 * sq(gloss))
              * (0.05 + 0.7 * sq(gloss)) * smoothstep(0.3, 0.8, vLight);
    // The sill, bulbs and rubber against a grazing view can all fit in one
    // pixel. Fade into the filtered colour before we stop drawing this mesh.
    if (part != 0 && uMirror == 0 && length(ray.xy) > 540.0) {
        float faded = smoothstep(540.0, 1060.0, length(ray.xy));
        vec3 farColour = lin(textureLod(uDistant, vPosition.xy / 4096.0, 1.7).rgb);
        colour = mix(colour, farColour, faded);
        glow *= 1.0 - faded;
    }
    float bloom = smoothstep(0.34, 1.12, max(glow.r, max(glow.g, glow.b)));
    outColour = vec4(shown(colour + glow), uMirror == 0 ? 0.30 * bloom : 1.0);
}
