// Gold in three clear shades with a dark outline, so that it stands out from a pipe of any colour.
uniform vec3 uRight, uUp, uForward;
uniform vec4 uFlash;                   // the colour a checkpoint flashes the rings in, and 1 while it does
in vec3 vNormal;
in vec3 vAt;
out vec4 outColour;

void main()
{
    vec3 n = normalize(vNormal), v = -normalize(vAt);
    if (dot(n, v) < 0.0) n = -n;
    // Its light comes from over the player's left shoulder, and a little from below on the right.
    vec3 key = normalize(uUp * 0.80 - uRight * 0.38 - uForward * 0.46), low = normalize(uRight * 0.65 - uUp * 0.50 - uForward * 0.55);
    float light = dot(n, key) * 0.5 + 0.5, facing = max(dot(n, v), 0.0);
    vec3 deep = mix(vec3(0.68, 0.36, 0.02), uFlash.rgb * 0.58, uFlash.a), full = mix(vec3(1.0, 0.78, 0.08), uFlash.rgb, uFlash.a);
    vec3 pale = mix(vec3(1.0, 0.97, 0.56), 0.42 + 0.58 * uFlash.rgb, uFlash.a), dark = mix(vec3(0.24, 0.09, 0.01), uFlash.rgb * 0.17, uFlash.a);
    vec3 colour = mix(mix(deep, full, smoothstep(0.36, 0.44, light)), pale, smoothstep(0.69, 0.77, light));
    float glint = smoothstep(0.82, 0.89, dot(n, normalize(key + v)));
    colour += (1.0 - 0.6 * uFlash.a) * vec3(1.0, 0.99, 0.88) * (glint * 0.68 + pow(max(dot(n, normalize(low + v)), 0.0), 16.0) * 0.22);
    // Where the wire is only a few pixels thick its dark line thins out with it.
    float line = 1.0 - 0.6 * smoothstep(0.35, 0.90, fwidth(facing));
    colour = mix(colour, dark, smoothstep(0.40, 0.16, facing) * 0.88 * line);
    outColour = vec4(min(colour, 1.0), 0.10 + 0.22 * uFlash.a);
}
