// Read the real vertex shader's answer, including the depth used to scale the radius.
// Red, green and blue say whether centre, normal and depth agree with the CPU.
uniform vec4 uCentre, uNormal;
uniform vec3 uEye;
flat in vec3 vCentre;
flat in vec4 vStands, vDetail;
flat in vec3 vSize;
out vec4 outColour;

void main()
{
    float depth = vSize.x * uEye.z / vDetail.w;
    bool centre = distance(vCentre, uCentre.xyz) < 0.01;
    bool normal = distance(vStands.xyz, uNormal.xyz) < 0.000005 && abs(vStands.w - uNormal.w) < 0.01;
    outColour = vec4(centre, normal, abs(depth - uCentre.w) < 0.01, 1.0);
}
