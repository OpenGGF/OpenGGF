uniform float uWidth;
uniform vec3 uEye;
uniform vec2 uRadius;

// Follow a line of sight, ray to the right and down, towards the planet. Its discriminant says by its sign whether they
// meet, and it's zero on the limb, so dividing it by its gradient gives how many logical pixels inside the limb this is.
float sighted(vec2 ray, out float nearer, out float discriminant, out float squared)
{
    float slope = (uEye.x - uEye.y) * sqrt(0.5);
    nearer = (uEye.x + uEye.y) * sqrt(0.5) + slope * ray.y;
    squared = 1.0 + dot(ray, ray);
    discriminant = nearer * nearer - squared * uRadius.y;
    vec2 gradient = vec2(0.0, nearer * slope) - ray * uRadius.y;
    return discriminant * (0.5 * uEye.z) * inversesqrt(max(dot(gradient, gradient), 1.0));
}

// The same for a place in the picture, from its middle, y down.
float insideBall(vec2 at)
{
    float nearer, discriminant, squared;
    return sighted(at / uEye.z, nearer, discriminant, squared);
}
