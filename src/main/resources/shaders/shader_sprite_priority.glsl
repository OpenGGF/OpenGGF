#version 410 core

// Sprite priority shader - composites sprites with tile priority awareness
//
// This shader extends the standard hedgehog pattern shader to support
// ROM-accurate sprite-to-tile layering. Low-priority sprites (isHighPriority=false)
// are hidden behind high-priority foreground tiles, while high-priority sprites
// always render on top of all tiles.
//
// This allows sprite-to-sprite ordering (via buckets 0-7) to work independently
// of sprite-to-tile layering (via isHighPriority flag).

uniform sampler2D Palette;
uniform sampler2D IndexedColorTexture;
uniform sampler2D TilePriorityTexture;  // FBO texture with high-priority tile info
uniform int NativeSpriteOwnership;
uniform int TilePriorityAvailable;
uniform float PaletteLine;
uniform float TotalPaletteLines;
uniform int TileOcclusionPaletteMask;   // bit N = priority tiles using palette line N occlude this sprite
uniform vec2 ScreenSize;                // Viewport dimensions for screen coord lookup
uniform vec2 ViewportOffset;            // Viewport offset in window coords (for letterboxing)
// Underwater palette uniforms
uniform sampler2D UnderwaterPalette;    // Texture Unit 2
uniform float WaterlineScreenY;         // Screen Y where water starts (negative = above screen)
uniform float WindowHeight;             // Physical window height in pixels
uniform float ScreenHeight;             // Logical screen height (e.g., 224)
uniform int WaterEnabled;               // 1 = zone has water, 0 = no water
uniform int GhostMode;
uniform float GhostAlpha;

in vec2 v_texCoord;
in float v_paletteLine;

out vec4 FragColor;

uniform float PresentationHue = 0.0;
uniform float PresentationOpacity = 1.0;
// rgb tint and blend weight; zero weight keeps the rotated native colour.
uniform vec4 PresentationTint = vec4(0.0);

vec3 presentationColour(vec3 colour) {
    // Rotate colour around the neutral RGB axis; native palette textures remain untouched.
    vec3 axis = vec3(0.57735026919);
    float c = cos(PresentationHue), s = sin(PresentationHue);
    vec3 rotated = clamp(colour*c + cross(axis,colour)*s + axis*dot(axis,colour)*(1.0-c),0.0,1.0);
    // A tint keeps the art's shading: dark pixels take a dark tint, bright pixels a bright one.
    float luma = dot(colour, vec3(0.299, 0.587, 0.114));
    return mix(rotated, clamp(PresentationTint.rgb * (0.3 + 0.9 * luma), 0.0, 1.0), PresentationTint.a);
}

void main()
{
    // Get the color index from the indexed texture
    float index = texture(IndexedColorTexture, v_texCoord).r * 255.0;

    // Mega Drive VDP Rule: Index 0 is transparent.
    // We discard the fragment so it doesn't write to the frame buffer (or depth buffer),
    // allowing the backdrop or previous layers to show through.
    if (index < 0.1) {
        discard;
    }

    // Check tile priority at this screen position
    // gl_FragCoord is in WINDOW coordinates (0,0 at bottom-left of window),
    // but the viewport may have a non-zero offset when letterboxed/centered.
    // Subtract ViewportOffset to get viewport-local coordinates, then normalize.
    // No Y-flip needed: OpenGL texture V coordinates already match the FBO orientation
    vec2 screenCoord = (gl_FragCoord.xy - ViewportOffset) / ScreenSize;
    vec4 tilePriority = TilePriorityAvailable == 1 ? texture(TilePriorityTexture, screenCoord) : vec4(0.0);

    // Low-priority sprite behind high-priority tile: discard
    // tilePriority > 0.5 means there's a high-priority tile pixel at this location
    int tilePaletteLine = int(round(tilePriority.g * 3.0));
    if (tilePriority.r > 0.5 && (TileOcclusionPaletteMask & (1 << tilePaletteLine)) != 0) {
        if (NativeSpriteOwnership == 1) {
            // An opaque SAT winner still excludes later sprites when terrain supplies its color.
            FragColor = vec4(0.0);
            return;
        }
        discard;
    }

    // Resolve palette line (uniform or per-vertex attribute)
    float paletteLine = PaletteLine;
    if (paletteLine < 0.0) {
        paletteLine = v_paletteLine;
    }

    // Map the index to palette coordinates (16 colors per line)
    float paletteX = (index + 0.5) / 16.0;
    // Each sampler owns its capacity; normal and underwater textures can differ.
    float paletteY = (paletteLine + 0.5) / float(textureSize(Palette, 0).y);
    float underwaterPaletteY = (paletteLine + 0.5) / float(textureSize(UnderwaterPalette, 0).y);

    // Check if underwater (screen-space mode) and sample appropriate palette
    vec4 indexedColor;
    if (WaterEnabled == 1) {
        if (WaterlineScreenY < 0.0) {
            // Waterline above screen - entire screen is underwater
            indexedColor = texture(UnderwaterPalette, vec2(paletteX, underwaterPaletteY));
        } else {
            // Waterline on screen - check per-pixel
            // gl_FragCoord is in window coordinates, so remove the viewport's
            // letterbox offset before converting to a logical game scanline.
            float normalizedY = 1.0 - ((gl_FragCoord.y - ViewportOffset.y) / WindowHeight);
            float pixelYFromTop = normalizedY * ScreenHeight;
            if (pixelYFromTop >= WaterlineScreenY) {
                indexedColor = texture(UnderwaterPalette, vec2(paletteX, underwaterPaletteY));
            } else {
                indexedColor = texture(Palette, vec2(paletteX, paletteY));
            }
        }
    } else {
        // No water in this zone
        indexedColor = texture(Palette, vec2(paletteX, paletteY));
    }

    if (GhostMode == 1) {
        float gray = dot(indexedColor.rgb, vec3(0.299, 0.587, 0.114));
        FragColor = vec4(vec3(gray), indexedColor.a * clamp(GhostAlpha, 0.0, 1.0));
    } else if (GhostMode == 2) {
        // A player's chosen look: keep the palette colours, fade only.
        FragColor = vec4(indexedColor.rgb, indexedColor.a * clamp(GhostAlpha, 0.0, 1.0));
    } else {
        FragColor = indexedColor; // Output the final color
    }
    if (PresentationHue != 0.0 || PresentationTint.a != 0.0) {
        FragColor.rgb = presentationColour(FragColor.rgb);
    }
    FragColor.a *= PresentationOpacity;
}
