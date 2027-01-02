#ifndef RAW_COLOURS
#include "common/fade.glsl"
#endif
#include "common/crisp.glsl"
uniform sampler2D uAtlas;    // palette entries
uniform sampler2D uPalette;  // 256 colours
in vec2 vTexel;
flat in vec4 vRect;
in vec4 vTint;
in vec4 vGlow;
out vec4 outColour;

vec4 texelColour(ivec2 at)
{
    ivec2 low = ivec2(vRect.xy), high = ivec2(vRect.xy + vRect.zw) - 1;
    if (any(lessThan(at, low)) || any(greaterThan(at, high))) return vec4(0.0);
    int entry = int(texelFetch(uAtlas, at, 0).r * 255.0 + 0.5);
    if (entry == 0) return vec4(0.0);
#ifndef RAW_COLOURS
    // The stage runs in the console's shadow mode, where two entries do not have a colour of their
    // own: one halves whatever is behind it and the other lifts it halfway to white.
    if (entry == 63) return vec4(0.0, 0.0, 0.0, 0.5);
    if (entry == 62) return vec4(0.5);
#endif
    return vec4(texelFetch(uPalette, ivec2(entry, 0), 0).rgb, 1.0);
}

void main()
{
    vec2 first, blend;
    dotsAt(vTexel, max(fwidth(vTexel), vec2(1e-4)), first, blend);
    ivec2 at = ivec2(first);
#ifdef RAW_COLOURS
    at += ivec2(vRect.xy);
#endif
    vec4 colour = mix(mix(texelColour(at), texelColour(at + ivec2(1, 0)), blend.x),
                      mix(texelColour(at + ivec2(0, 1)), texelColour(at + ivec2(1, 1)), blend.x), blend.y);
    if (colour.a < 0.004) discard;
    vec3 rgb = mix(colour.rgb / colour.a * vTint.rgb, vGlow.rgb, vGlow.a);
#ifndef RAW_COLOURS
    rgb = romFade(rgb);
#endif
    outColour = vec4(rgb, colour.a * vTint.a);
}
