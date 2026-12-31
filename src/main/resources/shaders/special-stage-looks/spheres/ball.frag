uniform sampler2D uPalette;
uniform int uFirst;
uniform float uWidth;
uniform bool uFine;
uniform vec3 uEye;       // down, ahead and focal length
uniform vec2 uRadius;    // radius, squared distance from the eye to the horizon
uniform float uCell;     // radians
uniform vec2 uHeading;   // cosine and sine
uniform vec2 uPosition;  // grid cells, reduced modulo two
in vec2 vScreen;
out vec4 outColour;

void main()
{
    // Intersect the camera ray with the near surface, just as in S3kSpecialStageBall.index.
    vec2 ray = (vScreen - 0.5) * vec2(uWidth, -224.0) / uEye.z;
    vec2 yz = vec2(1.0 + ray.y, 1.0 - ray.y) * sqrt(0.5);
    float b = dot(yz, uEye.xy);
    float d = b * b - (1.0 + dot(ray, ray)) * uRadius.y;
    float t = uRadius.y / (b + sqrt(max(0.0, d)));
    vec2 ground = vec2(t * ray.x, t * yz.y - uEye.y) / uRadius.x;
    vec2 ij = vec2(dot(ground, uHeading * vec2(1.0, -1.0)), dot(ground, uHeading.yx));

    // Invert S3kSpecialStageBall.cell. If a,b are the sines of the two grid
    // angles and q = a² b², then a² = i² + sin² q, b² = j² + cos² q.
    // Use the smaller root of their product, including at the four cardinal headings.
    vec2 weight = uHeading * uHeading, squares = ij * ij;
    float p = 1.0 - dot(weight, squares);
    float product = squares.x * squares.y;
    float q = 2.0 * product / (p + sqrt(max(0.0, p * p - 4.0 * weight.x * weight.y * product)));
    vec2 angles = sign(ij) * asin(sqrt(clamp(squares + weight.yx * q, 0.0, 1.0)));
    vec2 grid = uPosition + angles * vec2(1.0, -1.0) / uCell;

    vec2 parity = 1.0 - 2.0 * mod(floor(grid), 2.0);
    // Soften only one output pixel at a colour boundary. Evaluate the
    // derivatives the same way on both sides of a resolution change.
    vec2 edge = 0.5 - abs(fract(grid) - 0.5);
    vec2 coverage = min(vec2(1.0), 2.0 * edge / max(fwidth(grid), vec2(1e-5)));
    parity *= mix(vec2(1.0), coverage, float(uFine));
    if (d < 0.0) discard;
    vec3 first = texelFetch(uPalette, ivec2(uFirst, 0), 0).rgb;
    vec3 second = texelFetch(uPalette, ivec2(uFirst ^ 4, 0), 0).rgb;
    outColour = vec4(mix(first, second, 0.5 - 0.5 * parity.x * parity.y), 1.0);
}
