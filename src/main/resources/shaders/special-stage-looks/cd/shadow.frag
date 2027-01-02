in vec2 vAt;
flat in float vStrength;
out vec4 outColour;
void main()
{
    float d = dot(vAt, vAt);
    outColour = vec4(0.0, 0.0, 0.0, vStrength * exp(-0.9 * d * d));
}
