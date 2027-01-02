// The pipe and the hoops on it: panes of coloured glass, engraved with diamonds, in one raised frame of enamel with
// polished edges. What changes slowly comes from the corners. Here are the lines, and what the glass shows of its world.
#include "halfpipe/scene.glsl"
uniform float uCut;        // how far through a diamond of the engraving this picture's s = 0 lies
uniform sampler2D uBeyond; // the sky behind the glass
uniform vec2 uPixel;       // one pixel, as a part of the picture
in vec2 vPlace;
in vec3 vAt;
in vec3 vView;
in mediump vec4 vGlass;
in mediump vec4 vEnamel;
in float vRoll;
flat in float vLip;
out mediump vec4 outColour;        // alpha: how much of it glows

const float STRIPE = 23.05, STRIPE_WIDE = 7.75, RIM = 76.1, ARROW = 23.4, ARROW_WIDE = 5.2;    // in degrees
const float HOOP = 0.145, BEVEL = 0.014, LAND = 0.007, NOTCH = 0.24;                            // in pipe radii
const float RIM_CURVE = 0.095, STRIPE_CURVE = 0.035;   // the corners of a hoop under the rim and at the stripes, as in Shapes
const vec2 PLATE = vec2(0.088, 0.094);                 // half the size of an arch's plate, along the track and up the rim
const float CUT = 0.5;     // engraved diamonds to a picture, as in Track

precision mediump float;

// Shallow four-sided cuts. How much lighter or darker they make this place, and which way the face here leans.
vec3 engraved(highp vec2 cell, float blur, float toLamp)
{
    vec2 h = fract(vec2(cell.x + cell.y, cell.x - cell.y)) - 0.5, g = abs(h), takes = sign(h) * vec2(0.35 + toLamp, 0.35 - toLamp);
    vec2 leans = g.y < g.x ? vec2(sign(h.x), 0.0) : vec2(0.0, sign(h.y));
    if (g.y >= g.x) takes = takes.yx;
    float toRidge = abs(g.x - g.y), toValley = 0.5 - max(g.x, g.y);
    float cut = mix(takes.x, takes.y, 0.5 - 0.5 * min(toRidge / blur, 1.0));
    cut = mix(cut, -takes.x, 0.5 - 0.5 * min(toValley / blur, 1.0)) + 0.15;
    float ridge = 1.0 - smoothstep(0.0, 0.03 + blur, toRidge);
    return clamp(1.0 - blur * 2.2, 0.0, 1.0) * vec3(0.20 * cut + 0.12 * ridge, leans);
}

precision highp float;

// The mirror image of an arch: how much of a lamp is at this place, and of the flame in it.
// at: from the middle of the arch, in its own half width and height. far: how far the light has come.
mediump vec2 mirrored(vec2 at, mediump float far)
{
    // Its lamps are 30 degrees apart, so one eighth of the round and what lies next to it say it all.
    at.x = abs(at.x);
    vec2 size = vec2(ARCH_WIDE, ARCH_HIGH);
    if (at.y > at.x) { at = at.yx; size = size.yx; }
    mediump float r = length((at - (at.y > at.x * 0.267949 ? vec2(0.866025, 0.5) : vec2(1.0, 0.0))) * size), soft = 0.010 + 0.006 * far;
    // Too far from any of them to be lit.
    if (r > 0.5) return vec2(0.0);
    return vec2(cover(BALL - r, soft * 2.0) + 0.10 * exp(-r * r / 0.05), exp(-r * r / (BALL * BALL * 0.22))) * (BALL / (BALL + soft));
}

// The two arches about where a ray climbs through lamp height. Each fades out before it is let go.
mediump vec2 lampsIn(float s, vec2 p, vec3 ray)
{
    float middle = s + (0.45 - p.y) / max(ray.y, 0.02) * ray.z / UNITS, along = 1.0 / max(ray.z, 0.02);
    vec4 hoops = hoopsAround(middle);
    mediump vec2 part = abs(hoops.xy - middle) / (hoops.y - hoops.x), hold = 1.0 - smoothstep(0.4, 1.0, part), sum = vec2(0.0);
    for (int i = 0; i < 2; i++) {
        float far = (hoops[i] - s) * UNITS * along;
        vec2 at = (p + ray.xy * far) / vec2(ARCH_WIDE, ARCH_HIGH);
        if (hold[i] <= 0.0 || far < -0.8 || far > 40.0 || abs(dot(at, at) - 1.41) > 1.29) continue;
        // A lamp the ray has just missed still lights the rim beside it.
        mediump float past = max(far, 0.0);
        sum += mirrored(at, past) * smoothstep(-0.8, 0.0, far) * hold[i] * exp(-past * 0.10);
    }
    return sum;
}

// Distance inside the nearer arrow, in pipe radii, and how far along that arrow this is.
vec2 arrow(float s, vec2 away, float centre)
{
    vec4 ends = arrowsAround(s);
    vec2 part = (away - ends.xz) / (ends.yw - ends.xz);
    vec2 wide = (ARROW_WIDE * (1.0 - part) - centre) * DEG;
    vec2 tail = (away - ends.xz - NOTCH * (1.0 - centre / ARROW_WIDE)) * 0.354;
    vec2 in_ = min(wide, tail);
    return in_.x > in_.y ? vec2(in_.x, part.x) : vec2(in_.y, part.y);
}

void main()
{
    float s = vPlace.x, side = abs(vPlace.y), a = vPlace.y * DEG, way = vPlace.y < 0.0 ? -1.0 : 1.0;
    float across = max(fwidth(vPlace.y) * DEG, 1e-4), along = max(fwidth(vPlace.x) * UNITS, 1e-4), roll = fwidth(vRoll) / 3.0;
    mediump float light = vGlass.a;
    vec3 view = normalize(vView), inward = vec3(-sin(a), cos(a), 0.0), round_ = vec3(inward.y, -inward.x, 0.0);
    mediump vec3 tint = metalTint();
    float behind = dot(inward, view);
    // Whether this is the lip or the wall, and which side of it, is for the whole triangle to say. Were it left to
    // the pixel's middle, that could lie just beyond the edge, and the edge would be ragged.
    if (vLip > 0.5) {
        // One thick bar of the frame's metal. It is thin, so this is the middle of what a pixel sees.
        mediump vec3 bar = vec3(0.0);
        for (float i = -1.0; i < 2.0; i++) {
            float turn = vRoll + i * roll;
            bar += metal(reflect(view, inward * cos(turn) + round_ * way * sin(turn)), tint, lin(uPipe0)) / 3.0;
        }
        outColour = onTrack(bar * (0.6 + 0.4 * light), 0.0, s);
        return;
    }
    vec2 screen = gl_FragCoord.xy * uPixel;
    if (behind > (gl_FrontFacing ? 0.2 : -0.2)) {
        // From outside: dark glass, with the sky's light along its edges.
        mediump float rim = 1.0 - max(behind, 0.0);
        mediump vec3 hull = mix(lin(uPipe2), lin(uStripe2), 0.35) * (0.14 + 0.14 * light) + skyLight(30.0) * (0.05 + 0.40 * rim * rim * rim);
        outColour = onTrack(hull + lin(texture(uBeyond, screen - inward.xy * 0.02).rgb) * lin(uPipe1) * 0.22, 0.0, s);
        return;
    }

    vec4 hoops = hoopsAround(s);
    vec2 away = (s - hoops.xy) * hoops.zw;
    float hoop = away.x < -away.y ? away.x : away.y;
    // How far inside the frame this is, less than nothing on the glass, and which way that edge faces: round the pipe, or along it.
    vec3 edge = vec3((STRIPE_WIDE - abs(side - STRIPE)) * DEG, side > STRIPE ? way : -way, 0.0);
    if ((side - RIM) * DEG > edge.x) edge = vec3((side - RIM) * DEG, -way, 0.0);
    vec3 pillar = vec3(HOOP - abs(hoop), 0.0, sign(hoop));
    bool onHoop = pillar.x > edge.x, wall = side > 50.0;
    // Bars run into each other in a curve. It is widest where a hoop carries the rim.
    float curve = wall ? RIM_CURVE : STRIPE_CURVE;
    vec2 both = max(vec2(edge.x, pillar.x) + curve, 0.0);
    if (min(both.x, both.y) > 0.0) {
        float far = length(both);
        edge = vec3(far - curve, (edge.yz * both.x + pillar.yz * both.y) / far);
    } else if (onHoop) {
        edge = pillar;
    }
    float in_ = edge.x, pixel = length(vec2(across, along) * edge.yz), framed = cover(in_ + BEVEL, pixel), within = cover(in_ - LAND, pixel);
    // Every pane and every bar of the frame is engraved for itself, so that its diamonds end at its edges.
    vec2 field = side < 15.3 ? vec2(0.0, 1.0 / 30.6) : side < 30.8 ? vec2(STRIPE, 1.0 / 15.5) : side < RIM ? vec2(30.8, 1.0 / 22.65) : vec2(RIM, 1.0 / 15.2);
    vec2 cell = vec2((side - field.x) * field.y, s * CUT + uCut);
    float blur = across * field.y / DEG + along / UNITS * CUT;
    if (onHoop && in_ > -BEVEL && side < RIM) {
        // Lozenges, two across the floor and three up each wall.
        float step_ = side < 15.3 ? 1.0 / 15.3 : 1.0 / 15.1;
        cell = vec2(hoop / (2.0 * HOOP), (side - (side < 15.3 ? 0.0 : 30.8)) * step_);
        blur = along / (2.0 * HOOP) + across * step_ / DEG;
    }

    // From here on it is colours and light.
    precision mediump float;
    // Lines thinner than a few pixels are left out rather than let crawl.
    float fine = clamp(BEVEL * 2.2 / pixel - 0.6, 0.0, 1.0);
    vec3 cut = vec3(0.0);
    if (blur * 2.2 < 1.0) {
        // Right under an arch its light comes straight down.
        vec2 lamp = 1.0 / (1.0 + away * away * 0.47);
        cut = engraved(cell, blur, clamp((lamp.y - lamp.x) * 1.6, -1.0, 1.0) * 0.6 * smoothstep(0.0, 0.10, abs(hoop)));
    }

    // What lies under the glaze: glass with the sky dimly through it, or enamel.
    vec3 colour = vec3(0.0);
    if (framed < 1.0) {
        vec3 through = min(lin(texture(uBeyond, screen + inward.xy * 0.022 + cut.yz * 0.0015).rgb), 0.72);
        vec3 pane = mix(through * (0.42 + 0.55 * lin(uPipe0)), vGlass.rgb, vEnamel.a) * (1.0 + cut.x);
        // Beside the frame it lies in its shade, and its cut edge holds a line of light.
        highp float off = max(-in_ - BEVEL, 0.0);
        if (off < 0.2) {
            pane *= 1.0 - 0.42 * exp(-off / 0.026);
            pane += (pane * 0.7 + 0.015) * exp(-sq((off - 0.013) / max(0.0045, pixel))) * fine;
        }
        colour = pane;
    }
    if (within > 0.0) {
        vec3 enamel = vEnamel.rgb * (1.0 + 1.1 * cut.x);
        enamel *= 1.0 - 0.45 * exp(-sq((in_ - LAND - 0.003) / max(0.0035, pixel))) * fine;
        colour = mix(colour, enamel, within);
    }

    // The glaze mirrors the lamps, the sky and the far wall.
    highp vec3 ray = reflect(view, inward);
    float fresnel = 0.035 + 0.42 * sq(sq(1.0 + behind));
    highp vec2 p = -inward.xy;
    float top = p.y - 2.0 * ray.y * dot(p, ray.xy) / max(dot(ray.xy, ray.xy), 1e-4);
    float open_ = smoothstep(-0.20, 0.02, top);   // up through the open top, or onto the far wall
    vec3 seen = lin(uPipe1) * (0.35 + 0.35 * light) * (1.0 - open_);
    vec2 lamps = vec2(0.0);
    if (open_ > 0.0) {
        seen += skyGloss(ray) * 0.5 * open_;
        lamps = lampsIn(s, p, ray) * open_;
    }
    // Two long soft lights overhead, for the glass alone.
    float ahead = s - uNow, near = (1.0 - smoothstep(1.0, 5.0, ahead)) * (1.0 - framed);
    if (near > 0.0) {
        float soft = 0.30 * exp(-sq((ray.y - 0.40) * 7.0)) + 0.26 * exp(-sq((ray.y - 0.42) * 34.0)) + 0.20 * exp(-sq((ray.y - 0.51) * 22.0));
        colour += (colour * 1.1 + 0.03) * soft * near;
    }
    // Light that enters the glaze comes back in the colour below it.
    colour = mix(colour, seen, fresnel) + (colour * 0.75 + lin(uStripe0) * 0.10 + 0.03) * lamps.x * (0.45 + fresnel) + (colour + 0.4) * lamps.y * 0.16;

    float bar = framed - within;
    if (bar > 0.0) {
        // The frame's edge: rounded over from its face down to the glass, and polished. Its shoulder catches the light.
        float down = mix(0.45, clamp((LAND - in_) / (BEVEL + LAND), 0.0, 1.0), fine);
        float lit = 0.5 + 0.5 * dot(inward * cos(down * 1.3) + (round_ * edge.y + vec3(0.0, 0.0, edge.z)) * sin(down * 1.3), vec3(0.0, 0.94, -0.34));
        vec3 shine = tint * (0.16 + 0.62 * lit * lit) + (tint * 0.75 + 0.18) * exp(-sq((down - 0.24) / 0.15)) * (0.45 + 0.55 * lit) * fine;
        shine = mix(shine, lin(uPipe1) * 0.30, 0.45 * smoothstep(0.55, 1.0, down));
        colour = mix(colour, shine * (0.70 + 0.35 * light) + tint * lamps.x * 0.4, bar);
    }

    if (wall && pillar.x > -curve) {
        // The head of a pillar. The rim's bead runs on across it, thinning out where the corners take over.
        highp float up = (side - RIM) * DEG, size = max(across, along);
        float clear_ = clamp(0.045 / across - 0.6, 0.0, 1.0);
        float thick = 0.0125 * smoothstep(-curve, -curve * 0.35, pillar.x), turned = clamp(up / max(thick, 0.001), -1.0, 1.0);
        float lit = 0.5 + 0.5 * dot(inward * sqrt(1.0 - turned * turned) - round_ * way * turned, vec3(0.0, 0.94, -0.34));
        vec3 shine = tint * (0.16 + 0.62 * lit * lit) + (tint * 0.75 + 0.18) * exp(-sq((turned - 0.25) / 0.30)) * (0.45 + 0.55 * lit);
        colour *= 1.0 - 0.40 * exp(-max(-up - thick, 0.0) / 0.012) * step(up, 0.0) * within * clear_ * smoothstep(-curve, 0.0, pillar.x);
        colour = mix(colour, shine * (0.70 + 0.35 * light) + tint * lamps.x * 0.4, cover(thick - abs(up), across) * within * clear_);

        // Above it the arch stands on a plate of the same metal, cut like the diamonds in the glass.
        highp vec2 q = vec2(hoop, up - 0.130) / PLATE, h = abs(q);
        highp float plate = (1.0 - h.x - h.y) * PLATE.x * PLATE.y / length(PLATE);
        float there = clamp(0.035 / size - 0.5, 0.0, 1.0);
        colour *= 1.0 - 0.42 * exp(-sq(min(plate, 0.0) / 0.013)) * there * within;
        vec2 face = vec2(sign(q.x), sign(q.y)) * 0.66;
        float table = cover(0.52 - h.x - h.y, size / PLATE.x);
        vec3 leans = normalize(mix(inward + vec3(0.0, 0.0, face.x) - round_ * way * face.y, inward, table));
        float catches = 0.5 + 0.5 * dot(leans, vec3(0.0, 0.94, -0.34));
        vec3 brass = tint * (0.12 + 0.60 * catches * catches) + 0.25 * metal(reflect(view, leans), tint, lin(uPipe0));
        brass = mix(brass, (tint * 0.75 + 0.18) * (0.35 + 0.65 * catches), 0.8 * exp(-sq((plate - 0.006) / 0.0045)));
        brass += (tint * 0.5 + 0.12) * exp(-sq((h.x + h.y - 0.52) / 0.05)) * 0.45;
        brass *= 1.0 - 0.6 * exp(-sq(plate / 0.0025));
        colour = mix(colour, brass * (0.70 + 0.35 * light) + tint * lamps.x * 0.3, cover(plate, size) * there);
    }

    // Arrows are lit from inside, in a dark setting.
    float glow = 0.0;
    highp float centre = abs(side - ARROW);
    if (centre < 8.0) {
        highp vec2 mark = arrow(s, away, centre);
        highp float size = max(across, along * 0.35);
        float lit = cover(mark.x, size), heart = smoothstep(0.0, 0.03, mark.x);
        colour *= 1.0 - 0.72 * cover(mark.x + 0.013, size) * clamp(0.030 / across - 0.5, 0.0, 1.0);
        // Golden at the tail, palest at the tip, and darker round the edge.
        vec3 lamp_ = mix(lin(uYellow) * vec3(1.0, 0.84, 1.0) + vec3(0.0, 0.0, 0.03), vec3(1.0, 1.0, 0.62), smoothstep(0.1, 0.95, mark.y));
        colour = mix(colour, lamp_ * mix(vec3(0.95, 0.56, 0.20), vec3(1.0), heart), lit);
        glow = lit * 0.30;
    }
    outColour = onTrack(colour, glow, s);
}
