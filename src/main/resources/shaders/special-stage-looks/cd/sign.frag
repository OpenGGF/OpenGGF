// The sliding ribbon and the small badges that share the counters' ink.
#include "common/fade.glsl"
#include "modern/light.glsl"
in vec2 vPart;
flat in vec4 vDetail;
out vec4 outColour;

const vec3 INK = vec3(0.018, 0.022, 0.055);

float block(vec2 p, vec2 size)
{
    vec2 d = abs(p) - size + 1.45;
    return 1.45 - length(max(d, 0.0)) - min(0.0, max(d.x, d.y));
}

void main()
{
    int kind = int(vDetail.x);
    vec3 ink = INK;
    float alpha = 1.0;
    if (kind == 1) {
        vec2 p = vPart * vec2(12, 88);
        float zig = abs(mod(p.y + 12.0, 16.0) - 8.0) - 9.0;
        float distance = p.x - zig;
        ink = mix(vec3(0.96, 0.025, 0.05), vec3(0.03, 0.16, 0.58), cover(distance, fwidth(distance)));
        ink *= 0.92 + 0.08 * cos(vPart.x * 2.1);
    } else if (kind == 3) {
        // Three bars, three dots wide and five apart, on one plate.
        vec2 p = abs(vPart * vec2(7.5, 25));
        float inside = min(1.5 - min(p.x, abs(p.x - 5.0)), 23.7 - p.y);
        ink = mix(INK, mix(vec3(1.0), vec3(0.76, 0.81, 0.92), 0.45 + 0.45 * vPart.y), cover(inside, fwidth(inside)));
        alpha = cover(min(6.5 - p.x, 23.7 - p.y) + 0.92, fwidth(p.x));
    } else if (kind == 4) {
        vec2 p = vPart * vec2(10, 8.5);
        float r = length(p);
        float panel = min(8.9 - abs(p.x), 3.4 - abs(p.y));
        float w = fwidth(p.y);
        vec3 lamp = mix(vec3(1.0, 0.75, 0.02), vec3(1.0, 0.98, 0.06), 0.5 - vPart.y * 0.5);
        lamp = mix(lamp, vec3(1.0), smoothstep(4.5, 6.2, -p.y));
        ink = mix(INK, lamp, cover(6.55 - r, w));
        ink = mix(ink, INK, cover(panel, w));
        alpha = cover(max(7.55 - r, panel), w);
    } else if (kind == 8) {
        vec2 p = vPart * vec2(7.7, 28);
        vec2 q = p.y < 0.0 ? p : -p;
        float inside = max(block(p, vec2(6, 3)), max(block(q + vec2(0, 23.9), vec2(6, 2.9)),
                block(q + vec2(3.85, 12.0), vec2(2.15, 14.8))));
        float w = fwidth(p.y);
        float bevel = smoothstep(0.1, 0.95, inside);
        vec3 yellow = mix(vec3(1.0, 0.96, 0.035), vec3(0.88, 0.69, 0.06), smoothstep(-10.0, 26.0, p.y));
        yellow = mix(yellow, vec3(1.0, 0.99, 0.61), max(-dFdy(inside) / w, 0.0) * (1.0 - bevel));
        ink = mix(INK, yellow, cover(inside, w));
        alpha = cover(inside + 0.77, w);
    } else if (kind >= 5) {
        float mark;
        if (kind == 5) {
            vec2 p = abs(vPart * 3.5);
            mark = min(0.54 - 0.71 * abs(p.x - p.y), 2.17 - max(p.x, p.y));
        } else {
            vec2 p = vPart * vec2(4.2, 2.8);
            if (kind == 7) p.x = abs(p.x) - 1.45;
            mark = min(1.37 - abs(p.y), 0.83 - abs(p.x + 0.26 * p.y));
        }
        ink = mix(INK, vec3(0.96, 0.98, 1.0), cover(mark, fwidth(mark)));
        alpha = cover(mark + 0.80, fwidth(mark));
    }
    outColour = vec4(romFade(ink), 1.0) * alpha;
}
