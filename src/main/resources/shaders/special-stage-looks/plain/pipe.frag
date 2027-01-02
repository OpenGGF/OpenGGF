uniform vec3 uPipe0, uPipe1, uPipe2, uStripe0, uStripe1, uStripe2, uYellow;
uniform float uHoops[32]; // for each hoop, past uBase: the ring's near and far edge, the arrow's base and tip
uniform float uLeans[8];   // how far each ring leans forward for every radius of height, in ring widths
uniform float uHoopsShown; // rings further on than this are not painted
uniform float uSoft;       // 1 softens edges by one pixel, 0 leaves them hard
uniform vec3 uAhead;       // the way the camera looks
in vec2 vPlace;
in vec3 vAt;
in vec2 vWall;
out vec4 outColour;

float inside(float v, float low, float high)
{
    float w = fwidth(v) * uSoft + 1e-5;
    return clamp((v - low) / w + 0.5, 0.0, 1.0) * clamp((high - v) / w + 0.5, 0.0, 1.0);
}

vec3 shade(vec3 near, vec3 middle, vec3 far, float d)
{
    // The ROM painted three flat shades by distance.
    float w = fwidth(d) * uSoft + 1e-5;
    return mix(mix(near, middle, clamp((d - 2.75) / w + 0.5, 0.0, 1.0)), far, clamp((d - 4.6) / w + 0.5, 0.0, 1.0));
}

void main()
{
    if (vWall.y > 0.5) {
        // The end of the pipe: a wall below the rim, with a lip.
        if (vWall.x > -0.18) discard;
        outColour = vec4(vWall.x > -0.42 ? uStripe2 : uPipe2, 1.0);
        return;
    }
    float side = abs(vPlace.y);
    float stripe = max(inside(side, 15.3, 30.8), inside(side, 76.1, 200.0));
    float arrow = 0.0;
    for (int i = 0; i < 8; i++) {
        vec4 hoop = vec4(uHoops[i * 4], uHoops[i * 4 + 1], uHoops[i * 4 + 2], uHoops[i * 4 + 3]);
        float shown = uSoft > 0.5 ? smoothstep(uHoopsShown, uHoopsShown - 2.0, hoop.x) : step(hoop.x, uHoopsShown);
        float lean = uLeans[i] * (vWall.x + 0.7) * (hoop.y - hoop.x);
        stripe = max(stripe, inside(vPlace.x - lean, hoop.x, hoop.y) * shown);
        float half_ = 5.2 * (hoop.w - vPlace.x) / (hoop.w - hoop.z);
        arrow = max(arrow, inside(vPlace.x, hoop.z, hoop.w) * inside(side - 23.4, -half_, half_));
    }
    float d = dot(vAt, uAhead);
    vec3 colour = mix(shade(uPipe0, uPipe1, uPipe2, d), shade(uStripe0, uStripe1, uStripe2, d), stripe);
    outColour = vec4(mix(colour, uYellow, arrow), 1.0);
}
