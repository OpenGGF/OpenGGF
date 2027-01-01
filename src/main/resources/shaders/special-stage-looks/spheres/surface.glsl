#include "spheres/horizon.glsl"
uniform float uCell;     // radians
uniform vec2 uHeading;   // cosine and sine
uniform vec2 uPosition;  // grid cells, reduced modulo two

// The grid cell under a point of the ground. Takes the parts of its outward normal to the right and ahead.
vec2 gridAt(vec2 ground)
{
    vec2 ij = vec2(dot(ground, uHeading * vec2(1.0, -1.0)), dot(ground, uHeading.yx));

    // Invert S3kSpecialStageBall.cell. If a,b are the sines of the two grid
    // angles and q = a² b², then a² = i² + sin² q, b² = j² + cos² q.
    // Use the smaller root of their product, including at the four cardinal headings.
    vec2 weight = uHeading * uHeading, squares = ij * ij;
    float p = 1.0 - dot(weight, squares);
    float product = squares.x * squares.y;
    float q = 2.0 * product / (p + sqrt(max(0.0, p * p - 4.0 * weight.x * weight.y * product)));
    vec2 angles = sign(ij) * asin(sqrt(clamp(squares + weight.yx * q, 0.0, 1.0)));
    return uPosition + angles * vec2(1.0, -1.0) / uCell;
}

// The same inverse camera and grid under both finishes. A negative result means open sky.
float surface(vec2 screen, out vec2 grid)
{
    // Intersect the camera ray with the near surface, just as in S3kSpecialStageBall.index.
    vec2 ray = (screen - 0.5) * vec2(uWidth, -224.0) / uEye.z;
    vec2 yz = vec2(1.0 + ray.y, 1.0 - ray.y) * sqrt(0.5);
    float b = dot(yz, uEye.xy);
    float d = b * b - (1.0 + dot(ray, ray)) * uRadius.y;
    float t = uRadius.y / (b + sqrt(max(0.0, d)));
    grid = gridAt(vec2(t * ray.x, t * yz.y - uEye.y) / uRadius.x);
    return d;
}
