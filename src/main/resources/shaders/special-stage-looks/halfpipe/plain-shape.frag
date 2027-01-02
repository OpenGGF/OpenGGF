uniform vec3 uStripe0, uStripe1, uStripe2, uYellow;
uniform vec3 uAhead; // the way the camera looks
in float vBall;
in vec2 vDisc;
in vec3 vAt;
in vec3 vUp; // the way out of the pipe, as the camera sees it: right, up and towards it
out vec4 outColour;

void main()
{
    if (vBall != 0.0 && dot(vDisc, vDisc) > 1.0) discard;
    if (vBall <= 0.0) {
        outColour = vec4(uYellow, 1.0);
        return;
    }
    // Shiny balls: a lit patch low down, a dark band above it and light again on top. Far ones are darker.
    float up = dot(vec3(vDisc, sqrt(1.0 - dot(vDisc, vDisc))), vUp);
    float lit = length(vec2((vDisc.x - 0.08) * 0.85, up + 0.38));
    bool near = dot(vAt, uAhead) < 4.6;
    if (lit < (near ? 0.5 : 0.36) || near && up > 0.64) outColour = vec4(uStripe0, 1.0);
    else if (lit < 0.7 || up > 0.42) outColour = vec4(uStripe1, 1.0);
    else outColour = vec4(uStripe2, 1.0);
}
