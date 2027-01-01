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

// Where a pixel looks, and the outward normal where that line meets the near side of the ball, just as in
// S3kSpecialStageBall.index. A negative result means open sky.
float meet(vec2 screen, out vec3 way, out vec3 n)
{
    vec2 ray = (screen - 0.5) * vec2(uWidth, -224.0) / uEye.z;
    vec2 yz = vec2(1.0 + ray.y, 1.0 - ray.y) * sqrt(0.5);
    float b = dot(yz, uEye.xy);
    float d = b * b - (1.0 + dot(ray, ray)) * uRadius.y;
    float t = uRadius.y / (b + sqrt(max(0.0, d)));
    way = vec3(ray.x, -yz.x, yz.y);
    n = (t * way + vec3(0.0, uEye.x, -uEye.y)) / uRadius.x;
    return d;
}

// 1 on the first of the two tile colours and -1 on the second. per is a pixel in cells. The edges are as soft as that.
float tile(vec2 grid, vec2 per)
{
    vec2 edge = 0.5 - abs(fract(grid) - 0.5);
    vec2 odd = (1.0 - 2.0 * mod(floor(grid), 2.0)) * min(vec2(1.0), 2.0 * edge / per);
    return odd.x * odd.y;
}
