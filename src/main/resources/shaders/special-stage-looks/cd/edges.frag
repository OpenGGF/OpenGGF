// At opening only. Input squares are four adjacent 32-dot stamps.
// Each of the four bits describes a different material or height.
uniform sampler2D uSource;
uniform int uPass, uRange, uRounded;
out vec4 outColour;

bvec4 inside(ivec2 p)
{
    int bits = int(texelFetch(uSource, p, 0).r * 255.0 + 0.5);
    return notEqual(ivec4(bits) & ivec4(1, 2, 4, 8), ivec4(0));
}

vec4 horizontal(ivec2 p)
{
    bvec4 centre = inside(p);
    vec4 d = vec4(float(uRange + 1));
    int x = p.x & 63;
    for (int i = uRange; i >= 1; --i) {
        bvec4 a = inside(p - ivec2(min(i, x), 0));
        bvec4 b = inside(p + ivec2(min(i, 63 - x), 0));
        d = mix(d, vec4(float(i)), notEqual(centre, a));
        d = mix(d, vec4(float(i)), notEqual(centre, b));
    }
    return mix(d, -d, centre);
}

vec4 vertical(ivec2 p)
{
    vec4 row = texelFetch(uSource, p, 0) * 255.0 - 128.0;
    vec4 d = row * row * 0.01;
    int y = p.y & 63;
    for (int i = -uRange; i <= uRange; ++i) {
        int offset = clamp(i, -y, 63 - y);
        vec4 q = texelFetch(uSource, p + ivec2(0, offset), 0) * 255.0 - 128.0;
        vec4 across = mix(q, vec4(0.0), lessThan(row * q, vec4(0.0)));
        d = min(d, across * across * 0.01 + float(i * i));
    }
    return sign(row) * (sqrt(d) - 0.5);
}

// Average signed distances along the line they describe. A difference of
// gradients on either side shortens the stroke as it approaches a corner.
vec4 field(vec2 p)
{
    return textureLod(uSource, p / vec2(textureSize(uSource, 0)), 0.0) * 25.5 - 12.8;
}

float along(vec2 p, float d, int channel)
{
    if (abs(d) >= 3.5) return d;
    vec2 a = vec2(1.6, 0.0);
    vec2 across = vec2(field(p + a)[channel] - field(p - a)[channel],
                       field(p + a.yx)[channel] - field(p - a.yx)[channel]);
    float steep = length(across);
    if (steep <= 1.3) return d;
    vec2 tangent = vec2(-across.y, across.x) / steep;
    float sum = d, weights = 1.0;
    for (int direction = -1; direction <= 1; direction += 2) {
        vec2 q = p, step_ = tangent * float(direction);
        float w = smoothstep(1.3, 2.8, steep);
        for (int i = 1; i <= (uRange + 1) / 2; ++i) {
            q += 1.8 * step_;
            float next = field(q)[channel];
            float error = next - d;
            w *= 1.0 - smoothstep(0.6, 1.7, abs(error));
            float part = w * (1.0 - float(i * i) * 0.019);
            sum += next * part;
            weights += part;
            // Follow a bend without following the individual steps on it.
            step_ = normalize(step_ - across * (error * 0.065));
        }
    }
    return sum / weights;
}

// The lower silhouette of the rolled lip magnifies a single notch into
// several pixels. Filter the signed distance all around it, so both the
// slope and the zero crossing follow the same curve even at a grazing angle.
// A seven-dot Gaussian (sigma 1.7) in each direction, pairing adjacent
// weights in the bilinear samples. Done once when the course opens.
vec2 lip(vec2 p)
{
    const vec2 offsets = vec2(0.62718, 2.29628);
    vec2 sum = vec2(0.0);
    for (int i = -1; i <= 1; i += 2) {
        vec2 x = float(i) * offsets;
        for (int j = -1; j <= 1; j += 2) {
            vec2 y = float(j) * offsets;
            sum += 0.106744 * field(p + vec2(x.x, y.x)).rg;
            sum += 0.056614 * (field(p + vec2(x.x, y.y)).rg + field(p + vec2(x.y, y.x)).rg);
            sum += 0.030027 * field(p + vec2(x.y, y.y)).rg;
        }
    }
    return sum;
}

vec4 smoothEdges(ivec2 at)
{
    // Keep the centre and one dot on every side for bilinear filtering.
    vec2 p = vec2((at / 34) * 64 + at % 34) + 15.5;
    vec4 d = field(p);
    if (all(greaterThan(abs(d), vec4(4.0)))) return d;
    vec2 e = vec2(0.55, 0.0);
    d = (field(p - e) + field(p + e) + field(p - e.yx) + field(p + e.yx) + d * 2.0) / 6.0;
    int tile = (at.y / 34) * (textureSize(uSource, 0).x / 64) + at.x / 34;
    vec2 edge = tile < uRounded ? lip(p) : vec2(along(p, d.r, 0), along(p, d.g, 1));
    return vec4(edge, along(p, d.b, 2), along(p, d.a, 3));
}

void main()
{
    ivec2 p = ivec2(gl_FragCoord.xy);
    vec4 d;
    if (uPass == 0) d = horizontal(p);
    else if (uPass == 1) d = vertical(p);
    else d = smoothEdges(p);
    outColour = (d * 10.0 + 128.0) / 255.0;
}
