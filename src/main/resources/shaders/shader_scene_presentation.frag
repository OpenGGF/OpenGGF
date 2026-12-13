#version 410 core
// World transforms and a separate screen-space join for the two native HUDs.
uniform sampler2D World;
uniform float Opacity;
uniform ivec4 Runway;
uniform int Period, FloorPhase;
uniform sampler2D FloorImage, Runner;
uniform ivec4 RunnerBounds;
uniform float LineRate[240];
uniform vec4 Viewport;
uniform vec2 LogicalSize, Anchor, Scale, Shake;
uniform ivec2 Mirror;
uniform int Negative, Outline;
uniform vec4 Backdrop;
out vec4 FragColor;

void main() {
    vec2 uv = (gl_FragCoord.xy - Viewport.xy) / Viewport.zw;
    vec2 pixel = vec2(uv.x, 1.0 - uv.y) * LogicalSize;
    if (Period < 0) {
        // HUD_WIPE uses the same edge as the runway, without its scroll.
        FragColor = pixel.x < float(Runway.x) ? texture(FloorImage, uv) : texture(World, uv);
        return;
    }
    if (Period > 0) {
        if (pixel.x >= float(Runway.x)) discard;
        int row = clamp(int(pixel.y), 0, LineRate.length() - 1);
        float bgX = pixel.x + round(float(Runway.y) * LineRate[row]);
        vec4 sky = texture(World, vec2(bgX / float(textureSize(World, 0).x), uv.y));
        vec2 ground = vec2(mod(pixel.x + float(FloorPhase + Runway.y), float(Period)),
                           pixel.y + float(Runway.z - Runway.w) + LogicalSize.y);
        vec4 tile = texture(FloorImage, vec2(ground.x / float(Period), 1.0 - ground.y / (2.0 * LogicalSize.y)));
        bool inFront = tile.a > 0.25 && tile.a < 0.75;
        FragColor = tile.a > 0.25 ? vec4(tile.rgb, 1.0) : sky;
        vec2 position = pixel - vec2(RunnerBounds.xy) + 0.5 * vec2(RunnerBounds.zw);
        if (all(greaterThanEqual(position, vec2(0))) && all(lessThan(position, vec2(RunnerBounds.zw)))) {
            vec2 point = position / vec2(RunnerBounds.zw);
            vec4 actor = texture(Runner, vec2(point.x, 1.0 - point.y));
            if (!inFront && actor.a > 0.5) FragColor = actor;
        }
        return;
    }
    pixel = (pixel - Shake - Anchor) / Scale + Anchor;
    if (Mirror.x != 0) pixel.x = LogicalSize.x - pixel.x;
    if (Mirror.y != 0) pixel.y = LogicalSize.y - pixel.y;
    vec2 source = vec2(pixel.x / LogicalSize.x, 1.0 - pixel.y / LogicalSize.y);
    vec4 color = any(lessThan(source, vec2(0))) || any(greaterThan(source, vec2(1)))
            ? Backdrop : texture(World, source);
    if (Outline >= 0) {
        if (color.a < 0.004) discard;
        vec2 stepUV = 1.0 / LogicalSize;
        float edge = 0.0;
        for (int axis = 0; axis < 4; axis++) {
            vec2 delta = axis == 0 ? vec2(stepUV.x, 0) : axis == 1 ? vec2(-stepUV.x, 0)
                    : axis == 2 ? vec2(0, stepUV.y) : vec2(0, -stepUV.y);
            vec4 neighbor = texture(World, source + delta);
            edge = max(edge, neighbor.a < 0.004 || distance(color.rgb, neighbor.rgb) > 0.12 + float(Outline) * 0.01 ? 1.0 : 0.0);
        }
        color.rgb = mix(vec3(0.025, 0.09, 0.19), vec3(0.2, 0.85, 1.0), edge);
    }
    if (Negative != 0) color.rgb = vec3(1) - color.rgb;
    FragColor = vec4(color.rgb, color.a * Opacity);
}
