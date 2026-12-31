// Bends anything given in track space onto the half-pipe. Track space is x right and y up from the
// middle of the open top (the pipe's floor is y = -1), and s along the track in pictures.
// Results are relative to the eye; multiply by uViewProjection for gl_Position.
uniform sampler2D uTrackPoses;
uniform vec3 uTrackRange; // s of the first sample, samples per picture, last sample
uniform mat4 uViewProjection;

void trackPose(float s, out vec3 position, out vec3 right, out vec3 up, out vec3 forward)
{
    float at = clamp((s - uTrackRange.x) * uTrackRange.y, 0.0, uTrackRange.z - 0.001);
    int i = int(at);
    float f = at - float(i);
    position = mix(texelFetch(uTrackPoses, ivec2(i, 0), 0).xyz, texelFetch(uTrackPoses, ivec2(i + 1, 0), 0).xyz, f);
    right = mix(texelFetch(uTrackPoses, ivec2(i, 1), 0).xyz, texelFetch(uTrackPoses, ivec2(i + 1, 1), 0).xyz, f);
    up = mix(texelFetch(uTrackPoses, ivec2(i, 2), 0).xyz, texelFetch(uTrackPoses, ivec2(i + 1, 2), 0).xyz, f);
    forward = mix(texelFetch(uTrackPoses, ivec2(i, 3), 0).xyz, texelFetch(uTrackPoses, ivec2(i + 1, 3), 0).xyz, f);
}

vec3 trackPoint(vec2 across, float s)
{
    vec3 p, r, u, f;
    trackPose(s, p, r, u, f);
    return p + r * across.x + u * across.y;
}

vec3 trackDirection(vec3 local, float s)
{
    vec3 p, r, u, f;
    trackPose(s, p, r, u, f);
    return normalize(r * local.x + u * local.y + f * local.z);
}
