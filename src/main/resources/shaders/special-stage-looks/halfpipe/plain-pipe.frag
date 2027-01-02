uniform vec3 uPipe0, uPipe1, uPipe2, uStripe0, uStripe1, uStripe2, uYellow;
uniform float uSoft;       // 1 softens edges by one pixel, 0 leaves them hard
uniform vec3 uAhead;       // the way the camera looks
uniform float uEnd;        // where the pipe ends
in vec2 vPlace;
in vec3 vAt;
in float vHeight;
flat in vec4 vRing;
flat in vec3 vArrow;
flat in float vLid;
out vec4 outColour;

// How much of a pixel lies between low and high. w is a pixel, in the same units.
float inside(float v, float low, float high, float w)
{
    if (uSoft < 0.5) return step(low, v) * step(v, high);
    return clamp((min(v + 0.5 * w, high) - max(v - 0.5 * w, low)) / w, 0.0, 1.0);
}

void main()
{
    if (vLid > 0.5) {
        // The end of the pipe: a wall below the rim, with a lip.
        outColour = vec4(vHeight > -0.42 ? uStripe2 : uPipe2, 1.0);
        return;
    }
    float side = abs(vPlace.y), along = vPlace.x, leaned = along - vRing.z * (vHeight + 0.7), d = dot(vAt, uAhead);
    vec4 w = fwidth(vec4(side, along, leaned, d)) + 1e-5;
    // Rings and arrows come out of the far end bit by bit. In hard dots they cannot, so an arrow starts as soon as it is a dot high.
    float there = uSoft > 0.5 ? clamp((uEnd - along) / 3.0, 0.0, 1.0) : 1.0;
    float stripe = max(max(inside(side, 15.3, 30.8, w.x), inside(side, 76.1, 1e3, w.x)), inside(leaned, vRing.x, vRing.y, w.z) * vRing.w * there);
    float wide = vArrow.z * (vArrow.y - along);
    float arrow = inside(along, vArrow.x, vArrow.y, w.y) * inside(side - 23.4, -wide, wide, w.x) * there;
    if (uSoft < 0.5) arrow *= step(w.y, vArrow.y - vArrow.x);
    // The ROM painted three flat shades by distance.
    vec2 further = vec2(inside(d, 2.75, 1e3, w.w), inside(d, 4.6, 1e3, w.w));
    vec3 colour = mix(mix(mix(uPipe0, uPipe1, further.x), uPipe2, further.y), mix(mix(uStripe0, uStripe1, further.x), uStripe2, further.y), stripe);
    outColour = vec4(mix(colour, uYellow, arrow), 1.0);
}
