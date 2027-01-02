// A thread of light hanging in the air, there to be flown past.
in vec2 vPart;
flat in float vLight;
out vec4 outColour;

void main()
{
    float a = vLight * sin(vPart.x * 3.14159) * (1.0 - vPart.y * vPart.y);
    outColour = vec4(vec3(0.75, 0.90, 1.0) * a, 0.0);
}
