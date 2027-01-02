// Shadows, ripples and pools of light lying on the pipe.
in vec2 vDisc;
flat in vec4 vLook;
flat in vec2 vKind;
out vec4 outColour;

void main()
{
    float r = length(vDisc);
    if (vKind.x < 0.5) {
        outColour = vec4(vLook.rgb, 1.0) * vLook.a * (1.0 - smoothstep(0.30, 1.0, r));
    } else if (vKind.x < 1.5) {
        float wide = mix(0.30, 0.10, vKind.y);
        float ring = smoothstep(0.96 - wide, 0.94 - wide * 0.35, r) * (1.0 - smoothstep(0.94, 0.99, r));
        outColour = vec4(vLook.rgb * vLook.a * ring, 0.0);
    } else {
        float far = max(1.0 - r, 0.0);
        outColour = vec4(vLook.rgb * vLook.a * far * far, 0.0);
    }
}
