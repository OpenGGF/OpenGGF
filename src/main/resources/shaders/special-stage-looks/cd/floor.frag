// A ray through each pixel, using CdSpecialStageCamera's 256 columns.
uniform sampler2D uGrid;     // four stamp numbers meeting at each corner
uniform sampler2D uAtlas;    // oriented 32x32 stamps in mirrored gutters
uniform sampler2D uDistant;  // the whole map, from eight dots per texel
uniform vec3 uOrigin;        // Sonic's X, Y and the height of the eye
uniform vec2 uAngle;         // yaw sine and cosine
uniform vec4 uCamera;        // focal length, horizon, distance behind Sonic, horizontal step
uniform float uWidth;
uniform int uLines;          // L or M; zero for H even at reduced resolution
in vec2 vScreen;
out vec4 outColour;

vec2 origin(float slot)
{
    vec2 tile = vec2(mod(slot, 16.0), floor(slot / 16.0));
    return tile * 48.0 + 8.0;
}

vec4 stamp(float slot, vec2 p, float level)
{
    vec2 uv = (origin(slot) + clamp(p, 0.0, 32.0)) / vec2(textureSize(uAtlas, 0));
    return textureLod(uAtlas, uv, level);
}

vec4 patchColour(vec4 tiles, vec2 local, vec2 span, float level)
{
    // Magnified dots have flat centres. Only the pixel straddling an edge blends.
    vec2 width = min(span, vec2(1.0));
    vec2 base = floor(local - 0.5) + 0.5;
    vec2 q = base + clamp((local - base - 0.5) / width + 0.5, 0.0, 1.0);
    // A footprint may cross either or both stamp boundaries. Usually it crosses neither.
    vec2 f = clamp(local / span + 0.5, 0.0, 1.0);
    vec4 c = vec4(0.0);
    if (f.x < 1.0 && f.y < 1.0) c += (1.0-f.x) * (1.0-f.y) * stamp(tiles.r, q + 32.0, level);
    if (f.x > 0.0 && f.y < 1.0) c += f.x * (1.0-f.y) * stamp(tiles.g, q + vec2(0,32), level);
    if (f.x < 1.0 && f.y > 0.0) c += (1.0-f.x) * f.y * stamp(tiles.b, q + vec2(32,0), level);
    if (f.x > 0.0 && f.y > 0.0) c += f.x * f.y * stamp(tiles.a, q, level);
    return c;
}

vec4 nearby(vec2 p, vec2 dx, vec2 dy, float level, float along)
{
    vec2 corner = floor(p / 32.0 + 0.5);
    vec4 tiles = texelFetch(uGrid, ivec2(corner), 0);
    vec2 local = p - corner * 32.0;
    vec2 span = abs(dx) + abs(dy);
    vec2 clearOf = abs(local) - 0.5 * span;
    // Split a long footprint into two halves along the ray. Fade the split
    // out at corners, so either one patch can touch four stamps, or two
    // patches can touch two each. At most four atlas reads in both cases.
    float split = clamp(min(max(clearOf.x, clearOf.y), along - 1.0), 0.0, 1.0);
    vec2 offset = 0.25 * split * dy;
    span -= 2.0 * abs(offset);
    vec4 first = patchColour(tiles, local - offset, span, level);
    if (split == 0.0) return first;
    return 0.5 * (first + patchColour(tiles, local + offset, span, level));
}

void main()
{
    vec2 screen = vec2((vScreen.x - 0.5) * uWidth + 128.0, (1.0 - vScreen.y) * 224.0);
    vec2 pixel = fwidth(screen);
    // Three blank lines before the first ray, as in GenGfxTraceTbl.
    float line = screen.y - uCamera.y;
    float edge = clamp((line - 3.0) / pixel.y + 0.5, 0.0, 1.0);
    if (edge == 0.0) { outColour = vec4(0.0); return; }
    float y = max(line - 0.5, 1.0);
    float scale = uOrigin.z / y;
    vec2 side = uAngle.yx, forward = vec2(uAngle.x, -uAngle.y);
    vec2 ray = (uCamera.x - (screen.x - 0.5) * uCamera.w) * side + uCamera.x * forward;
    vec2 p = uOrigin.xy - uCamera.z * forward + scale * ray;
    if (any(lessThan(p, vec2(0.0))) || any(greaterThanEqual(p, vec2(4096.0)))) {
        outColour = vec4(0.0);
        return;
    }
    // Differentiate the ray, not adjacent fragments. At the horizon a single
    // line can cover dozens of stamps. Keep the level continuous during a turn.
    vec2 dx = pixel.x * uCamera.w * scale * side;
    vec2 dy = pixel.y * scale / y * ray;
    float across = length(dx), along = length(dy);
    if (uLines > 0) {
        // Keep one exact palette dot close up. As the dot shrinks from
        // 0.6 to 0.4 pixels, average along the road sooner than across it.
        float coverage = 1.0 - smoothstep(0.4, 0.6, 1.0 / max(across, along));
        if (coverage == 0.0) {
            ivec2 dotAt = ivec2(p);
            float slot = texelFetch(uGrid, dotAt / 32, 0).a;
            outColour = texelFetch(uAtlas, ivec2(origin(slot)) + dotAt % 32, 0);
            return;
        }
        float reach = sqrt(coverage);
        dx *= coverage;
        dy *= reach;
        across *= coverage;
        along *= reach;
    }
    // Bilinear filtering already reaches past each patch. Choose a finer
    // mip in L and M, and start blending in the eight-dot map later.
    float level = max(0.0, log2(max(across, 0.5 * along)));
    float bias = uLines > 0 ? 0.75 : 0.0;
    float blendStart = uLines > 0 ? 2.5 : 2.0;
    vec4 colour = vec4(0.0);
    if (level < 3.0) colour = nearby(p, dx, dy, max(0.0, level - bias), along);
    if (level > blendStart) {
        vec2 uv = p / 4096.0;
        if (level <= 3.0) {
            float blend = uLines > 0 ? smoothstep(blendStart, 3.0, level) : level - 2.0;
            colour = mix(colour, textureLod(uDistant, uv, 0.0), blend);
        } else if (uLines > 0) {
            // On a long ray the four samples start together at 16 dots.
            // As the length grows to 24, open them out to cover the strip.
            float span = max(8.0, max(across, 0.25 * along));
            float spread = max(0.0, 1.0 - max(span, 32.0 - along) / along);
            vec2 d = dy * (spread / (6.0 * 4096.0));
            float mip = max(0.0, log2(span / 8.0) - 0.5);
            colour = 0.25 * (textureLod(uDistant, uv - 3.0 * d, mip)
                           + textureLod(uDistant, uv - d, mip)
                           + textureLod(uDistant, uv + d, mip)
                           + textureLod(uDistant, uv + 3.0 * d, mip));
        } else {
            // A distant pixel is long along the ray but narrow across it.
            // Three squares cover that strip without losing detail sideways.
            // Start as one sample where the two eight-dot halves meet.
            float span = max(max(across, along / 3.0), 8.0);
            vec2 stepUV = dy * (0.5 * max(0.0, 1.0 - max(span, 16.0) / along) / 4096.0);
            float mip = log2(span / 8.0);
            colour = (textureLod(uDistant, uv - stepUV, mip)
                    + textureLod(uDistant, uv, mip)
                    + textureLod(uDistant, uv + stepUV, mip)) / 3.0;
        }
    }
    outColour = colour * edge;
}
