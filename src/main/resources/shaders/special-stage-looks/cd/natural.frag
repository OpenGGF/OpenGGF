// Carry the turf and water colours a little beyond their banks. A paint
// stripe may meet the lawn but it must never colour the tips of the blades.
uniform sampler2D uDistant;
in vec2 vScreen;
out vec4 outColour;

void main()
{
    vec3 total = vec3(0.0);
    float weights = 0.0;
    for (int y = -2; y < 2; y++) {
        for (int x = -2; x < 2; x++) {
            vec2 d = vec2(x, y) + 0.5;
            vec4 s = textureLod(uDistant, vScreen + d / 1024.0, 0.0);
            // At level zero even one dot of pool has a larger weight than pure turf.
            float amount = s.a < 15.5 / 255.0 ? s.a * 17.0 : s.a;
            float w = (0.01 + exp(-dot(d, d))) * amount * amount * amount;
            total += w * s.rgb * s.rgb;
            weights += w;
        }
    }
    outColour = vec4(sqrt(total / max(weights, 1e-6)), 1.0);
}
