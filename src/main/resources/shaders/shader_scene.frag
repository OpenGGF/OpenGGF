
// Flash mixes the texel towards a solid colour (keeping its alpha); the tint then multiplies.
uniform sampler2D Texture;
uniform ivec2 HudPaletteFade; // Mode and displayed step, or (0, 0) for a normal scene.

// PaletteFadePresentation.fadeRgb on a tinted texel. Walking away from
// white counts missing channel levels. A reveal from black leaves as many
// levels as a darkening pass with (sum - step) still to remove.
vec3 fadeHud(vec3 rgb)
{
    vec3 c = floor(rgb * 7.0 + 0.5);
    float steps = float(HudPaletteFade.y);
    if (HudPaletteFade.x == 3) return max(c, vec3(7.0 - steps)) / 7.0;
    bool toWhite = HudPaletteFade.x == 4;
    if (toWhite) c = 7.0 - c;
    if (HudPaletteFade.x == 1) steps = c.r + c.g + c.b - steps;
    vec3 remove = max(vec3(0.0), steps - vec3(0.0, c.r, c.r + c.g));
    c = max(vec3(0.0), c - remove);
    return (toWhite ? 7.0 - c : c) / 7.0;
}

in vec2 v_uv;
in vec4 v_color;
in vec4 v_flash;
out vec4 FragColor;

void main()
{
    vec4 texel = texture(Texture, v_uv);
    vec3 rgb = mix(texel.rgb, v_flash.rgb, v_flash.a);
    FragColor = vec4(rgb, texel.a) * v_color;
    // Zero alpha still writes depth and stencil on a shared scene target.
    if (FragColor.a < 0.004) discard;
    if (HudPaletteFade.x != 0) FragColor.rgb = fadeHud(FragColor.rgb);
}
