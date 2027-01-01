// Repainting a ROM picture, step two, at several times its size. Its pixels are shades of a few materials.
// Where two materials or two shades meet, the line stays crisp and follows the form, as if it had been drawn
// with a pen instead of pixels. Alpha is a slope across the outline, 0.5 on the line.
uniform sampler2D uSheet;    // for each pixel its colour, and its material * 16 + shade (0 where it is clear)
uniform sampler2D uGrain;    // which way the lines run, from grain.frag, in the same places
uniform vec4 uPicture;       // the picture's corner on the sheet, its width and height, in pixels
uniform vec4 uPlace;         // corner of the area painted, paint per pixel, margin in pixels
uniform float uFlow;         // how far to smooth along the lines, in pixels
uniform int uReach;          // 3: how far to look, in pixels. If it stood here, drivers would unroll the loops and take five times as long to build this
out vec4 outColour;

int entry(ivec2 at)
{
    if (any(lessThan(at, ivec2(0))) || any(greaterThanEqual(at, ivec2(uPicture.zw)))) return 0;
    return int(texelFetch(uSheet, ivec2(uPicture.xy) + at, 0).a * 255.0 + 0.5);
}

/** To the right of the picture's margin the sheet has a row for each material, dark to light. Material 0 is nothing. */
vec3 colour(int material, float shade)
{
    if (material == 0) return vec3(0.0);
    ivec2 row = ivec2(uPicture.xy) + ivec2(uPicture.z + uPlace.w, -uPlace.w) + ivec2(0, material);
    float level = clamp(shade, 0.0, 15.0);
    int darker = int(level);
    return mix(texelFetch(uSheet, row + ivec2(darker, 0), 0).rgb, texelFetch(uSheet, row + ivec2(min(darker + 1, 15), 0), 0).rgb, level - float(darker));
}

float solid(int entry) { return entry == 0 ? 0.0 : entry >= 224 ? 0.5 : 1.0; }

void main()
{
    // Counted from the corner in whole numbers, so that the place in the atlas cannot sway the rounding.
    vec2 at = (vec2(ivec2(gl_FragCoord.xy) - ivec2(uPlace.xy)) + 0.5) / uPlace.z - uPlace.w;
    ivec2 here = ivec2(floor(at)), corner = ivec2(uPicture.xy), margin = ivec2(uPlace.w);
    if (texelFetch(uGrain, corner + here, 0).b == 0.0) {
        // One shade as far as the eye can see.
        int e = entry(here);
        outColour = vec4(colour(e >> 4, float(e & 15)), solid(e));
        return;
    }
    ivec2 cell = ivec2(floor(at - 0.5)), last = ivec2(uPicture.zw) + margin - 1;
    vec2 f = at - 0.5 - vec2(cell);
    #define GRAIN(X, Y) texelFetch(uGrain, corner + clamp(cell + ivec2(X, Y), -margin, last), 0).rg
    vec2 twice = mix(mix(GRAIN(0, 0), GRAIN(1, 0), f.x), mix(GRAIN(0, 1), GRAIN(1, 1), f.x), f.y) * 2.0 - 1.0;
    float sure = length(twice), turn = sure > 0.01 ? 0.5 * atan(twice.y, twice.x) : 0.0;
    vec2 across = vec2(cos(turn), sin(turn)), along = vec2(-across.y, across.x);

    // Only the materials of the nearest four pixels can come out on top.
    ivec4 kinds = ivec4(entry(cell), entry(cell + ivec2(1, 0)), entry(cell + ivec2(0, 1)), entry(cell + 1)) >> 4;
    vec4 part = vec4(0.0), tone = vec4(0.0), about = vec4(0.0);
    float cover = 0.0, all = 0.0, filled = 0.0, ground = 0.0, reach = mix(0.5, uFlow, smoothstep(0.5, 0.9, sure));
    // On one line, because GLSL before 4.20 does not join lines. Apple's OpenGL stops at 4.10.
    #define NEAR(SHARP, REACH) ivec2 spot = here + ivec2(x, y); vec2 off = vec2(spot) + 0.5 - at, q = vec2(dot(off, across), dot(off, along) / REACH); int e = entry(spot); float w = exp(-SHARP * q.x * q.x - 0.5 * q.y * q.y), wide = max(1.0 - dot(off, off) / 9.0, 0.0); wide *= wide;
    for (int y = -uReach; y <= uReach; y++) {
        for (int x = -uReach; x <= uReach; x++) {
            NEAR(2.4, reach)
            vec4 same = vec4(equal(ivec4(e >> 4), kinds));
            part += w * same;
            tone += w * same * float(e & 15);
            about += wide * same;
            cover += w * solid(e);
            all += w;
            filled += e == 0 ? 0.0 : wide;
            ground += wide;
        }
    }
    // Smoothing eats what is thin. So what is rare around here counts for more: tips stay sharp and lines whole.
    vec4 rare = pow(max(about, 0.001), vec4(-0.3)) * vec4(notEqual(kinds, ivec4(0)));
    part *= rare;
    tone *= rare;
    cover /= all;
    cover += 0.3 * (0.5 - filled / ground) * 4.0 * cover * (1.0 - cover);

    int first = 0, second = 0;
    for (int i = 1; i < 4; i++) if (part[i] > part[first]) first = i;
    float next = -1.0;
    for (int i = 0; i < 4; i++) if (kinds[i] != kinds[first] && part[i] > next) { next = part[i]; second = i; }

    // How much of each of its shades lies here, close by and round about.
    mat4 close = mat4(0.0), round_ = mat4(0.0);
    reach = mix(0.5, uFlow * 0.85, smoothstep(0.6, 0.95, sure));
    for (int y = -uReach; y <= uReach; y++) {
        for (int x = -uReach; x <= uReach; x++) {
            NEAR(2.5, reach)
            if (e >> 4 != kinds[first]) continue;
            for (int i = 0; i < 4; i++) {
                vec4 same = vec4(equal(ivec4(e & 15), ivec4(0, 1, 2, 3) + i * 4));
                close[i] += w * same;
                round_[i] += wide * same;
            }
        }
    }
    // Every step up the scale is a line of its own, as crisp as those between materials. That keeps
    // the shape of a crease or a shine. Here too the rarer side counts for more.
    const vec4 ONE = vec4(1.0);
    close /= max(dot(close * ONE, ONE), 0.000001);
    round_ /= max(dot(round_ * ONE, ONE), 0.000001);
    float above = 1.0, most = 1.0, shade = 0.0, even = 0.0, apart = 0.0;
    for (int i = 0; i < 15; i++) {
        above -= close[i >> 2][i & 3];
        most -= round_[i >> 2][i & 3];
        shade += smoothstep(0.15, 0.35, above - most * 0.5);
        even += most;
        apart += most * float(2 * i + 1);
    }
    // Where the shades change by small steps the form is round, and there they run into each other.
    apart -= even * even;
    shade = mix(shade, even, 0.85 * (1.0 - smoothstep(0.4, 1.1, apart)));
    vec3 paint = colour(kinds[first], shade);
    if (next > 0.0) {
        vec3 other = colour(kinds[second], tone[second] / max(part[second], 0.000001));
        paint = mix(other, paint, clamp(0.5 + (part[first] - next) / (part[first] + next) * 0.45 * uPlace.z, 0.0, 1.0));
    }
    outColour = vec4(paint, cover);
}
