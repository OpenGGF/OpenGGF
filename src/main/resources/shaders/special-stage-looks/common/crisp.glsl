// Square dots at any size, with edges as soft as one pixel of the screen. pixel is how large one is, in dots.

// The first of the four dots around a place, and how far on its way from there to the last one it is.
void dotsAt(vec2 at, vec2 pixel, out vec2 first, out vec2 blend)
{
    first = floor(at - 0.5);
    blend = clamp((at - 0.5 - first - 0.5) / pixel + 0.5, 0.0, 1.0);
}

// Where to read a picture with a linear filter, in dots.
vec2 crisp(vec2 at, vec2 pixel)
{
    vec2 first, blend;
    dotsAt(at, pixel, first, blend);
    return first + 0.5 + blend;
}
