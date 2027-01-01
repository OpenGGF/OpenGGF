// A ball and its lamp. Directions are to the right, up and ahead of the camera's place above the planet, as in
// S3kSpecialStageBall. Whoever includes orb.glsl says what the ball has around it.

// The lamp hangs to the left and ahead. Its shine stays clear of the star, and shadows fall towards us.
const vec3 LAMP = vec3(-0.5492, 0.7593, 0.3491), ACROSS = vec3(0.8103, 0.5861, 0.0), ALONG = vec3(-0.2046, 0.2829, -0.9371);

// up: away from the ground. tall: how far its middle is from the planet's. lift: how high it floats. right, top, back: how we see it.
struct Ball { vec3 up; float tall, radius, lift; vec3 right, top, back; };
