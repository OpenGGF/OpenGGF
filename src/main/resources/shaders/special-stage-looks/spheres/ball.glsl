// A ball and its lamp. Directions are to the right, up and ahead of the camera's place above the planet, as in
// S3kSpecialStageBall. Whoever includes orb.glsl says what the ball has around it.
precision mediump float;

// The lamp hangs to the left and ahead. Its shine stays clear of the star, and shadows fall towards us.
const vec3 LAMP = vec3(-0.5492, 0.7593, 0.3491), ACROSS = vec3(0.8103, 0.5861, 0.0), ALONG = vec3(-0.2046, 0.2829, -0.9371);

// up: away from the ground. tall: how far its middle is from the planet's. lift: how high it floats. right, top, back: how we see it.
struct Ball { highp vec3 up; highp float tall, radius, lift; vec3 right, top, back; };

// Type 1 is a red crystal and 2 a blue one. In between, a blue one turns red. It lights up until 1.5. From there on the
// red runs out of its heart, through the glass and over the floor. far is how far from the heart, in the ball's radii.
struct Turning { float red, edge, flare; };
Turning turning(float type, float far)
{
    float on = clamp(4.0 - 2.0 * type, 0.0, 1.0), s = clamp(3.0 - 2.0 * type, 0.0, 1.0);
    float past = far + 0.1 - s * (1.4 + 1.9 * s * s * s), soft = 0.08 + 0.10 * min(far, 1.0);
    return Turning(1.0 - smoothstep(-soft, soft, past), min(1.0, 8.0 * s) * (1.0 - s) * exp(-sq(past / soft)),
                   (1.0 - sq(1.0 - on)) * sq(1.0 - s));
}

// The colour it lights its surroundings in.
vec3 glowOf(Turning t)
{
    return mix(vec3(0.13, 0.41, 1.0), vec3(1.0, 0.18, 0.11), t.red) * (1.0 + 1.2 * t.flare) + vec3(1.0, 0.45, 0.35) * t.edge;
}

precision highp float;
