// A five-pointed mark on a bumper, upright even when the ground turns.
float badge(vec2 p)
{
    float a = abs(mod(atan(p.x, -p.y + 0.00001) + PI / 5.0, 2.0 * PI / 5.0) - PI / 5.0);
    return 0.72 - length(p) * (cos(a) + 2.64 * sin(a));
}

// Undo the tilt and project from the back of the ball onto the face of the mark.
vec2 onBall(vec3 n, float tilt)
{
    float c = cos(tilt), s = sin(tilt);
    return vec2(n.x, -n.y * c - n.z * s) * (1.74 / (1.0 + n.z * c - n.y * s));
}

vec3 spring(vec3 c, vec3 n, float w, float tilt)
{
    vec2 q = onBall(n, tilt * 0.5);
    float chevron = q.y - abs(q.x) * 0.68;
    float lines = min(abs(chevron + 0.30), abs(chevron - 0.02));
    float arrow = cover(min(0.51 - abs(q.x), 0.088 - lines), w * 1.4);
    return mix(c, vec3(0.50, 0.135, 0.016), arrow);
}

// The same glass bead in the counter and on the ground. Type numbers are the stage's grid cells.
vec3 orb(vec2 p, float type, float w, float tilt)
{
    float r = length(p);
    vec3 n = vec3(p.x, -p.y, sqrt(max(0.0, 1.0 - dot(p, p))));
    vec3 lamp = normalize(vec3(-0.38, 0.68, 0.61));
    float lit = max(0.0, dot(lamp, n));
    float rim = 1.0 - n.z;
    float rimLight = smoothstep(0.20, 0.54, rim) * (1.0 - smoothstep(0.63, 0.90, rim));
    float reflected = exp(-sq((n.y + 0.68 + 0.17 * p.x) / 0.115));
    vec3 c;
    if (type == 2.0) {
        // Palette entries 36 and 35 under glass. Light gathers opposite the lamp.
        float focus = exp(-dot(p - vec2(0.18, 0.43), p - vec2(0.18, 0.43)) * 5.6);
        c = mix(vec3(0.0, 36.0, 146.0), vec3(36.0, 73.0, 255.0), lit) / 255.0;
        c += vec3(0.005, 0.032, 0.19) * n.z * (0.60 + 0.40 * lit);
        c += vec3(0.055, 0.235, 0.21) * focus;
        c += vec3(0.18, 0.41, 0.66) * (0.42 * rimLight + 0.27 * reflected);
    } else if (type == 1.0) {
        c = mix(vec3(0.31, 0.012, 0.060), vec3(1.0, 0.072, 0.083), 0.08 + 0.92 * lit);
        c += vec3(0.42, 0.048, 0.045) * (0.45 * reflected + 0.57 * rimLight);
    } else if (type == 3.0) {
        c = mix(vec3(0.41, 0.46, 0.57), vec3(1.0, 1.0, 1.0), 0.13 + 0.87 * lit);
        c += vec3(0.11, 0.16, 0.25) * rimLight;
    } else {
        c = mix(vec3(0.62, 0.22, 0.015), vec3(1.0, 0.94, 0.06), 0.17 + 0.83 * lit);
        c += vec3(0.27, 0.31, 0.015) * (0.53 * reflected + 0.76 * rimLight);
        c = spring(c, n, w, tilt);
    }

    // A soft window, a bright core and a sliver of light along the lower rim.
    vec2 off = (p + (type == 3.0 ? vec2(0.37, 0.68) : vec2(0.24, 0.46))) * vec2(0.84, 1.2);
    float sparkle = cover((type == 3.0 ? 0.10 : 0.154) - length(off), w * 1.1);
    float window = exp(-dot(off, off) * 10.0);
    c = mix(c, vec3(1.0, 1.0, 1.0), 0.34 * window + 0.65 * sparkle);
    c += vec3(0.26, 0.29, 0.32) * rimLight * smoothstep(0.22, 0.82, -n.y);
    if (type == 3.0) {
        float d = badge(onBall(n, tilt));
        float pixel = max(w, fwidth(d));
        c = mix(c, vec3(0.45, 0.025, 0.055), cover(d + 0.045, pixel));
        c = mix(c, vec3(0.71 + 0.27 * lit, 0.05, 0.11), cover(d, pixel));
    }
    vec3 edge = type == 1.0 ? vec3(0.20, 0.006, 0.045) : type == 5.0 ? vec3(0.27, 0.10, 0.01) : vec3(0.009, 0.031, 0.145);
    return mix(edge, min(c, 1.0), cover(0.94 - r, max(0.045, w)));
}
