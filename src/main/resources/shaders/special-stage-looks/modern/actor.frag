// A repainted ROM picture, crisp at any size, with the stage's light on it.
uniform sampler2D uAtlas;
uniform float uPixel;    // texels to one ROM pixel
uniform float uOutlines; // 1 for the broad outlines alone, 0 for the pictures that lie on them
uniform vec3 uBounce;    // the pipe's own light, thrown back up
in vec2 vPart;
flat in ivec4 vRect;
in vec2 vSeen;           // opacity, and how clear it is just here
flat in vec4 vLight;
flat in vec2 vOutline;
out vec4 outColour;

const vec3 LAMP = vec3(1.0, 0.9, 0.65);

// Read by hand, from the painting's own corner, so that its place in the atlas can never show.
vec4 texel(ivec2 at) { return texelFetch(uAtlas, vRect.xy + clamp(at, ivec2(0), vRect.zw - 1), 0); }

vec4 look(vec2 at)
{
    ivec2 cell = ivec2(floor(at));
    vec2 f = at - vec2(cell);
    return mix(mix(texel(cell), texel(cell + ivec2(1, 0)), f.x), mix(texel(cell + ivec2(0, 1)), texel(cell + ivec2(1, 1)), f.x), f.y);
}

/** From the slope across the outline: 1 on the picture, 0 beside it, smooth over one pixel of the screen. */
float inside(float slope) { return clamp((slope - 0.5) / max(fwidth(slope), 0.012) + 0.5, 0.0, 1.0); }

void main()
{
    vec2 at = (vPart * 0.5 + 0.5) * vec2(vRect.zw) - 0.5;
    if (uOutlines > 0.5) {
        // As far from the picture on every side, though the ROM's pixels are wider than they are high.
        float most = look(at).a, far = uPixel * mix(1.2, 1.7, vOutline.y);
        for (int i = 0; i < 12; i++) {
            float a = float(i) * 0.5236;
            most = max(most, look(at + vec2(cos(a) * 0.8, sin(a)) * far).a);
        }
        float there = inside(most) * vOutline.x * vSeen.x;
        outColour = vec4(mix(vec3(0.015, 0.02, 0.05), vec3(1.0, 0.97, 0.86), vOutline.y) * there, there);
        return;
    }
    vec4 c = look(at);
    float cover = inside(c.a);
    vec3 rgb = c.rgb;
    float seen = clamp(vSeen.y, 0.0, 1.0);
    float room = 1.0;
    if (vLight.z > 0.0) {
        // The outline's slope says which way the edge faces: up to the lamps, or down to the pipe.
        vec2 t = vec2(0.8 * uPixel, 0.0);
        vec2 before = vec2(look(at - t.xy).a, look(at - t.yx).a);
        vec2 after = vec2(look(at + t.xy).a, look(at + t.yx).a);
        float edge = dot(before - after, vLight.xy);
        // Where both sides are fur there is no room for ink between the tufts.
        vec2 both = min(before, after);
        room = 1.0 - smoothstep(0.45, 0.72, max(both.x, both.y));
        rgb *= 1.0 + 0.10 * dot(vPart, vLight.xy);
        rgb += (edge > 0.0 ? LAMP * edge * (0.35 + rgb) : uBounce * -edge * 0.45) * vLight.z;
        rgb *= 1.0 - 0.35 * max(-edge, 0.0);
    }
    float halo = clamp((c.a - 0.13) / max(fwidth(c.a), 0.012) + 0.5, 0.0, 1.0) * vLight.w * (1.0 - cover);
    outColour = vec4(min(rgb, 1.0) * cover, cover + halo * room) * vSeen.x * seen * seen;
}
