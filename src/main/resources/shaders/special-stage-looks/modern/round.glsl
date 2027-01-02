// For what is round, wherever it is. A camera draws a ball as an egg the nearer the edge it is, and the screen shows the
// picture narrower than it is reckoned. The original's rings and bombs are the same everywhere, so each of these is drawn
// as if the camera looked straight at it.
uniform mat4 uViewProjection;
uniform vec3 uRight, uUp, uForward;    // the camera's
uniform vec2 uLens2;                   // clip space per unit at distance 1, for what is to be round on the screen

// Clip space for a point, counted from the middle of what it belongs to.
vec4 roundPlace(vec3 off, vec3 middle)
{
    vec4 centre = uViewProjection * vec4(middle, 1.0), place = uViewProjection * vec4(middle + uForward * dot(off, uForward), 1.0);
    place.xy = centre.xy / centre.w * place.w + vec2(dot(off, uRight), dot(off, uUp)) * uLens2;
    return place;
}

// The same point as the camera sees it then, for its light: straight ahead.
vec3 roundAt(vec3 off, vec3 middle) { return uForward * dot(middle, uForward) + off; }
