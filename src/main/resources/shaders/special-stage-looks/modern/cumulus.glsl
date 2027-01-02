// A bank of cumulus clouds, for a picture that is painted once. Light is followed through it on its way to us.
// Needs modern/billows.glsl, int once() as in cd/plate.glsl, and vec4 head(int i): the large round heads around here, by middle and radius. After the last comes one without a radius.

// High, on the left and a little behind: heads are bright, edges let light through, and what faces us lies half in the shade.
const vec3 SUN = vec3(-0.570, 0.785, -0.243);

// The large heads that stand first in a ray's way.
const int FIRST = 5;
vec4 first[FIRST];

// How deep a place lies inside, in the same units as the outline. Below 0 it is outside. Smaller heads sit on the large ones,
// and the smallest only here and there: "busy" says how many.
float inCloud(vec3 p, float busy, int sizes)
{
    float in_ = -99.0;
    for (int k = 0; k < FIRST; k++) in_ = max(in_, first[k].w - distance(p, first[k].xyz));
    // None of them lies square to the picture, or to the one before. Each block goes into the width of the picture so many times.
    vec3 q = vec3(p.x - p.y * 0.35, p.y * 0.8 - p.z * 0.6, p.y * 0.6 + p.z * 0.8 + 5.3);
    // A smaller head grows out of a larger one. Further out it would float there by itself.
    if (in_ > -4.0) in_ += (billow(q * (6.0 / 512.0)) - 0.5) * 9.0 * smoothstep(-4.0, 0.0, in_);
    q = vec3(q.x + q.y * 0.45, q.z * 0.8 - q.y * 0.6, q.z * 0.6 + q.y * 0.8);
    if (sizes > 1 && in_ > -2.0) in_ += (billow(q * (15.0 / 512.0)) - 0.5) * (2.0 + 2.5 * busy) * smoothstep(-2.0, 0.5, in_);
    if (sizes > 2 && in_ > 0.0) in_ += (billow(q.xzy * (34.0 / 512.0)) - 0.75) * (0.6 + 1.8 * busy);
    return in_;
}

// How much cloud the sun's light has to come through on its way to a place, without the small heads.
float shade(vec3 p)
{
    float sum = 0.0;
    for (int i = 0; i < 40 * once(); i++) {
        vec4 h = head(i);
        if (h.w == 0.0) break;
        vec3 to = h.xyz - p;
        float along = dot(to, SUN), half_ = h.w * h.w - dot(to, to) + along * along;
        if (half_ <= 0.0) continue;
        half_ = sqrt(half_);
        sum += (max(along + half_, 0.0) - max(along - half_, 0.0)) * (1.0 - smoothstep(6.0, 26.0, along));
    }
    return sum;
}

// at: column and height. rim, body, deep: its colour where the sun gets at it, where only the sky does, and between two heads.
// Gives its light, multiplied by how much it hides.
vec4 cumulus(vec2 at, vec3 rim, vec3 body, vec3 deep)
{
    float ends[FIRST], behind = 0.0;
    for (int k = 0; k < FIRST; k++) { ends[k] = -99.0; first[k] = vec4(0.0, 0.0, -99.0, 0.0); }
    for (int i = 0; i < 40 * once(); i++) {
        vec4 h = head(i);
        if (h.w == 0.0) break;
        vec2 to = at - h.xy;
        behind = max(behind, cover(h.w - 3.0 - length(to), 2.0));
        float half_ = (h.w + 4.5) * (h.w + 4.5) - dot(to, to);
        if (half_ <= 0.0) continue;
        float end = h.z + sqrt(half_);
        for (int k = 0; k < FIRST; k++) if (end > ends[k]) {
            vec4 was = first[k];
            float its = ends[k];
            first[k] = h;
            ends[k] = end;
            h = was;
            end = its;
        }
    }
    float busy = smoothstep(0.35, 0.65, billow(vec3(at / 512.0, 0.3)));
    vec3 light = vec3(0.0);
    float z = ends[0], seen = 1.0, last = 0.0, ahead = 0.0, way = -1.0;
    for (int i = 0; i < 28 * once() && z > -18.0 && seen > 0.02; i++) {
        vec3 p = vec3(at, z);
        float in_ = inCloud(p, busy, 3);
        if (in_ <= 0.0) {
            last = in_;
            ahead = max(0.6, -in_ * 0.6);
            z -= ahead;
            continue;
        }
        if (last < 0.0) {
            // Just past its skin. Every ray starts there, whatever steps have led to it.
            z += ahead * in_ / (in_ - last) - 0.5;
            last = 0.0;
            continue;
        }
        if (way < 0.0) way = shade(p);
        // Towards the sun: first through what lies close by, with its small heads, and then through the large ones.
        float near = 0.0, far = 1.2;
        for (int k = 0; k < 3 * once(); k++) {
            near += clamp(inCloud(p + SUN * far, busy, 2 - k / 2) * 0.5, 0.0, 1.0) * far;
            far *= 1.9;
        }
        float sun = 0.65 * exp(-near * 0.35 - way * 0.06) + 0.35 * exp(-near * 0.08 - way * 0.02);
        vec3 here_ = mix(mix(deep, body, exp(-max(in_ + near * 0.5, 0.0) * 0.12)), rim, sun);
        float taken = 1.0 - exp(-min(in_ * 0.7, 1.4));
        light += here_ * taken * seen;
        seen *= 1.0 - taken;
        z -= 1.0;
    }
    // Between two heads one sees what lies behind them, and that's in their shade.
    return vec4(light + mix(deep, body, 0.45) * seen * behind, 1.0 - seen * (1.0 - behind));
}
