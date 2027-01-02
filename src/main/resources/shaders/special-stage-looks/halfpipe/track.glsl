// The track near the camera, for both kinds of shader. Track space is x right and y up from the middle of the open top
// (the pipe's floor is y = -1), and s along the track in pictures past the place this picture counts from. Results are
// relative to the eye; multiply by uViewProjection for gl_Position.
uniform sampler2D uPath;     // a column for every sample, and a row each for position, right, up, forward, hoops, arrows and rails
uniform vec3 uTrackRange;    // s of the first column, columns per picture, the last column
uniform mat4 uViewProjection;

void trackPose(float s, out vec3 position, out vec3 right, out vec3 up, out vec3 forward)
{
    float at = clamp((s - uTrackRange.x) * uTrackRange.y, 0.0, uTrackRange.z - 0.001);
    int i = int(at);
    float f = fract(at);
    position = mix(texelFetch(uPath, ivec2(i, 0), 0).xyz, texelFetch(uPath, ivec2(i + 1, 0), 0).xyz, f);
    right = mix(texelFetch(uPath, ivec2(i, 1), 0).xyz, texelFetch(uPath, ivec2(i + 1, 1), 0).xyz, f);
    up = mix(texelFetch(uPath, ivec2(i, 2), 0).xyz, texelFetch(uPath, ivec2(i + 1, 2), 0).xyz, f);
    forward = mix(texelFetch(uPath, ivec2(i, 3), 0).xyz, texelFetch(uPath, ivec2(i + 1, 3), 0).xyz, f);
}

vec3 trackPoint(vec2 across, float s)
{
    vec3 p, r, u, f;
    trackPose(s, p, r, u, f);
    return p + r * across.x + u * across.y;
}

vec4 beside(float s, int row)
{
    return texelFetch(uPath, ivec2(int(clamp((s - uTrackRange.x) * uTrackRange.y, 0.0, uTrackRange.z)), row), 0);
}

// The hoop before a place and the one after it, then how many pipe radii there are to a picture at each.
vec4 hoopsAround(float s) { return beside(s, 4); }

// Where the arrows at those two hoops start and end, in pipe radii past their hoop.
vec4 arrowsAround(float s) { return beside(s, 5); }

// The rail nearest to a place: where it starts and where it ends.
vec2 railBeside(float s) { return beside(s, 6).xy; }
