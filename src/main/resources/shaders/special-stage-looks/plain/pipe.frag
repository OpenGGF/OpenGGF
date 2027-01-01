uniform vec3 uPipe0, uPipe1, uPipe2, uStripe0, uStripe1, uStripe2, uYellow;
uniform float uSoft;       // 1 softens edges by one pixel, 0 leaves them hard
uniform vec3 uAhead;       // the way the camera looks
in vec2 vPlace;
in vec3 vAt;
in float vHeight;
flat in vec4 vRing;
flat in vec3 vArrow;
flat in float vLid;
out vec4 outColour;

// w is a pixel, in the same units.
float inside(float v, float low, float high, float w)
{
    return clamp((v - low) / w + 0.5, 0.0, 1.0) * clamp((high - v) / w + 0.5, 0.0, 1.0);
}

void main()
{
    if (vLid > 0.5) {
        // The end of the pipe: a wall below the rim, with a lip.
        outColour = vec4(vHeight > -0.42 ? uStripe2 : uPipe2, 1.0);
        return;
    }
    float side = abs(vPlace.y), along = vPlace.x, leaned = along - vRing.z * (vHeight + 0.7), d = dot(vAt, uAhead);
    vec4 w = fwidth(vec4(side, along, leaned, d)) * uSoft + 1e-5;
    float stripe = max(max(inside(side, 15.3, 30.8, w.x), clamp((side - 76.1) / w.x + 0.5, 0.0, 1.0)), inside(leaned, vRing.x, vRing.y, w.z) * vRing.w);
    float wide = vArrow.z * (vArrow.y - along);
    float arrow = inside(along, vArrow.x, vArrow.y, w.y) * inside(side - 23.4, -wide, wide, w.x);
    // The ROM painted three flat shades by distance.
    vec2 further = clamp((d - vec2(2.75, 4.6)) / w.w + 0.5, 0.0, 1.0);
    vec3 colour = mix(mix(mix(uPipe0, uPipe1, further.x), uPipe2, further.y), mix(mix(uStripe0, uStripe1, further.x), uStripe2, further.y), stripe);
    outColour = vec4(mix(colour, uYellow, arrow), 1.0);
}
