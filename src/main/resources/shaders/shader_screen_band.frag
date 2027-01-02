uniform sampler2D Palette;
uniform sampler2D IndexedColorTexture;
in vec2 v_texCoord;
flat in vec3 v_band;
out vec4 FragColor;

void main()
{
    if (gl_FragCoord.y < v_band.x || gl_FragCoord.y >= v_band.y) discard;
    float index = texture(IndexedColorTexture, v_texCoord).r * 255.0;
    if (index < 0.1) discard;
    FragColor = texture(Palette, vec2((index + 0.5) / 16.0,
            (v_band.z + 0.5) / float(textureSize(Palette, 0).y)));
}
