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
    vec2 squares = ij * ij, part = uHeading * uHeading * squares;
    float p = 1.0 - part.x - part.y;
    vec2 more = 1.0 + part.yx * (2.0 / (p + sqrt(max(0.0, p * p - 4.0 * part.x * part.y))));
    // The arc sine. Up to the limb a² stays below 0.285, and there this is right to a millionth of a cell.
    squares *= more;
    vec2 angles = ij * sqrt(more) * (1.000001 + squares * (0.1666007 + squares * (0.0762302 + squares * (0.035498 + squares * 0.058217))));
    return uPosition + angles * vec2(1.0, -1.0) / uCell;
}

// Where a pixel looks, and the outward normal where that line meets the near side of the ball, just as in
// S3kSpecialStageBall.index. Gives how far inside the limb it is. A negative result means open sky.
float meet(vec2 screen, out vec3 way, out vec3 n)
{
    vec2 ray = (screen - 0.5) * vec2(uWidth, -224.0) / uEye.z;
    float nearer, discriminant, squared, inside = sighted(ray, nearer, discriminant, squared);
    way = vec3(ray.x, vec2(-1.0 - ray.y, 1.0 - ray.y) * sqrt(0.5));
    n = way * (uRadius.y / uRadius.x / (nearer + sqrt(max(0.0, discriminant)))) + vec3(0.0, uEye.x, -uEye.y) / uRadius.x;
    way *= inversesqrt(squared);
    return inside;
}

// 1 on the first of the two tile colours and -1 on the second. per is a pixel in cells. The edges are as soft as that.
mediump float tile(vec2 grid, mediump vec2 per)
{
    // How far inside the first colour, each way: a quarter in its middle, and less than nothing in the second.
    mediump vec2 in_ = 0.25 - abs(fract(grid * 0.5 + 0.25) - 0.5);
    in_ = clamp(in_ * (4.0 / per), -1.0, 1.0);
    return in_.x * in_.y;
}
