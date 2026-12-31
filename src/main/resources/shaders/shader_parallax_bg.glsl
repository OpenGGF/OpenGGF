
/*
 * Parallax Background Shader
 *
 * Applies per-scanline horizontal scrolling to the already-rendered background.
 *
 * The FBO contains the background rendered wider than the screen (e.g., 512 pixels)
 * centered on the expected scroll midpoint. This shader samples the FBO with
 * per-scanline offsets based on hScroll values.
 */

// Background rendered to FBO (RGBA, wider than screen)
uniform sampler2D BackgroundTexture;

// 1D texture containing per-scanline scroll values (224 entries)
uniform sampler2D HScrollTexture;
uniform sampler2D VScrollTexture;
uniform float ColumnPhaseX; // Cinematic raster tile left edge modulo one VSRAM column
uniform sampler2D VScrollColumnTexture;
uniform sampler2D ColumnRemapX;
uniform sampler2D ColumnRemapY;
uniform bool UseColumnRemap;
uniform float ColumnRemapEndY;

// Screen dimensions (actual viewport pixels)
uniform float ScreenHeight;
uniform float LogicalHeight;
uniform float ScreenWidth;
uniform float ActiveDisplayWidth;

// Background texture dimensions (e.g., 512x224)
uniform float BGTextureWidth;
uniform float BGTextureHeight;

// Scroll midpoint - the hScroll value that corresponds to FBO center
uniform float ScrollMidpoint;

// Extra buffer pixels on each side of the FBO
uniform float ExtraBuffer;

// Vertical scroll offset (sub-chunk alignment)
uniform float VScroll;

// Viewport offset (for letterboxing/pillarboxing support)
uniform float ViewportOffsetX;
uniform float ViewportOffsetY;
uniform vec3 BackdropColor;
uniform float FillTransparentWithBackdrop;
// 0, ordinary RGBA. 1, present metadata as opaque colour. 2, retain it for sprites.
uniform int PriorityMetadata;
uniform int PriorityMaskOutput; // 0 full colour, 1 sprite mask, 2 high-priority colour

// FBO allocation width (actual GPU texture size, may be larger than BGTextureWidth)
uniform float FBOAllocationWidth;
// FBO allocation height. The raster occupies its bottom BGTextureHeight rows.
uniform float FBOAllocationHeight;

// When 1, skip HScroll sampling (per-line scroll already applied in tile pass)
uniform int NoHScroll;
uniform int UsePerLineVScroll;
uniform int UsePerColumnVScroll;

// Shimmer distortion uniforms
uniform int FrameCounter;            // For shimmer animation
uniform int ShimmerStyle;            // 0 = none, 1 = S1 shimmer (larger waves for BG)
uniform float WaterlineScreenY;      // Screen Y where water starts (0 = top, game coords)

out vec4 FragColor;

void main()
{
    // Preserve fragment centres through scaling before floor (GPU division can
    // round exact integer boundaries down to the preceding scanline).
    float viewportX = gl_FragCoord.x - ViewportOffsetX;
    float viewportY = gl_FragCoord.y - ViewportOffsetY;

    if (viewportX < 0.0 || viewportY < 0.0 || viewportX >= ScreenWidth || viewportY >= ScreenHeight) {
        discard;
    }

    // Map physical viewport pixels to logical game pixels and snap to integer
    // game pixels so per-scanline sampling stays stable under integer upscaling.
    float activeDisplayWidth = ActiveDisplayWidth > 0.0 ? ActiveDisplayWidth : ScreenWidth;
    float gameX = floor((viewportX * activeDisplayWidth) / ScreenWidth);
    // Keep the quotient exact when a pixel centre falls on a row boundary.
    // For example, row 7 of 240 must read line 7 of 224 in both passes.
    float gameY = float(int((ScreenHeight - viewportY) * LogicalHeight) / int(ScreenHeight));

    // Get the scroll value for this scanline
    float hScrollThis = 0.0;
    float vScrollThis = 0.0;
    float scanline = clamp(gameY, 0.0, 223.0);  // Clamp to valid scanline range
    float scanlineTexCoord = (scanline + 0.5) / LogicalHeight;
    if (NoHScroll == 0) {
        // VDP HScroll RAM stores integer pixel words. Restore that integer after
        // normalized R32F transport, before the modulo below: GPU arithmetic can
        // leave a tiny residue at an exact wrap. A 512px plane in an 800px FBO
        // then samples unrendered column 512 instead of column 0 (DDZ clouds).
        // The ROM has no fractional scroll here; wider allocation must not change it.
        hScrollThis = round(texture(HScrollTexture, vec2(scanlineTexCoord, 0.5)).r * 32767.0);
    }
    if (UsePerLineVScroll != 0) {
        vScrollThis = texture(VScrollTexture, vec2(scanlineTexCoord, 0.5)).r * 32767.0;
    }
    if (UsePerColumnVScroll != 0) {
        float vScrollColumnCount = max(1.0, ceil((activeDisplayWidth + ColumnPhaseX) / 16.0));
        float column = clamp(floor((gameX + ColumnPhaseX) / 16.0), 0.0, vScrollColumnCount - 1.0);
        float columnTexCoord = (column + 0.5) / vScrollColumnCount;
        vScrollThis += texture(VScrollColumnTexture, vec2(columnTexCoord, 0.5)).r * 32767.0;
    }

    // hScroll contains signed scroll values from the zone handler.
    // Convert back to world-space sample coordinate.
    // Apply underwater shimmer distortion to background layer
    // BG uses broader, slower waves than FG for a parallax-like distortion effect
    float bgShimmerDistortion = 0.0;
    if (ShimmerStyle > 0 && gameY >= WaterlineScreenY) {
        float scanlinesBelow = gameY - WaterlineScreenY;
        if (ShimmerStyle == 1) {
            // S1-style BG shimmer: broader wavelength (~200px) and higher amplitude
            // than FG, creating a layered distortion parallax effect
            float angle = (scanlinesBelow * 0.031) + (float(FrameCounter) * 0.025);
            float rawDistortion = sin(angle) * 3.0;
            bgShimmerDistortion = floor(rawDistortion + 0.5);
        }
    }

    float worldX = gameX - hScrollThis + bgShimmerDistortion;

    // Apply vertical scroll offset (sub-chunk alignment)
    float fboY = gameY + VScroll + vScrollThis;

    // Background tile pass may render from a shifted world origin.
    // ScrollMidpoint/ExtraBuffer define that origin for intro paths.
    float fboWorldOffsetX = -ScrollMidpoint - ExtraBuffer;

    // Wrap X within the background period rendered into the FBO.
    float fboX = mod(worldX - fboWorldOffsetX, BGTextureWidth);
    if (fboX < 0.0) fboX += BGTextureWidth;

    // Test the ordinary source row first: independent lower bands keep their
    // own horizontal scroll and retained pixels instead of following the curve.
    if (UseColumnRemap && fboY < ColumnRemapEndY) {
        int column = clamp(int(floor(gameX)), 0, textureSize(ColumnRemapX, 0).x - 1);
        float mappedWorldX = round(texelFetch(ColumnRemapX, ivec2(column, 0), 0).r * 32767.0);
        fboX = mod(mappedWorldX - fboWorldOffsetX, BGTextureWidth);
        if (fboX < 0.0) fboX += BGTextureWidth;
        fboY -= round(texelFetch(ColumnRemapY, ivec2(column, 0), 0).r * 32767.0);
        if (fboY < 0.0 || fboY >= BGTextureHeight) {
            if (PriorityMaskOutput != 0) discard;
            FragColor = vec4(BackdropColor, PriorityMetadata == 2 ? 0.25 : 1.0);
            return;
        }
    }

    // Clamp Y to valid range
    fboY = clamp(fboY, 0.0, BGTextureHeight - 1.0);

    // Sample FBO at texel centers to avoid edge artifacts.
    // Use FBOAllocationWidth for UV mapping (actual texture size) while BGTextureWidth
    // was used above for wrapping (the rendered region may be smaller than the allocation)
    float uvWidth = FBOAllocationWidth > 0.0 ? FBOAllocationWidth : BGTextureWidth;
    float fboU = (fboX + 0.5) / uvWidth;
    fboU = clamp(fboU, 0.5 / uvWidth, 1.0 - 0.5 / uvWidth);  // Stay within texture
    float uvHeight = FBOAllocationHeight > 0.0 ? FBOAllocationHeight : BGTextureHeight;
    float fboV = (BGTextureHeight - fboY - 0.5) / uvHeight;  // fboY is clamped to the raster above

    vec4 color = texture(BackgroundTexture, vec2(fboU, fboV));

    if (PriorityMaskOutput != 0) {
        // Only nontransparent high tiles in the completed background image
        // cover low sprites. Decode the palette line for palette-aware masks.
        if (color.a < 0.49) discard;
        if (PriorityMaskOutput == 2) {
            FragColor = vec4(color.rgb, 1.0);
            return;
        }
        float paletteIndex = clamp(round((color.a - 0.5) * 8.0), 0.0, 3.0);
        FragColor = vec4(1.0, paletteIndex / 3.0, 0.0, 1.0);
        return;
    }

    // Alpha test
    if (color.a < 0.1) {
        if (FillTransparentWithBackdrop > 0.5) {
            FragColor = vec4(BackdropColor, PriorityMetadata == 2 ? 0.25 : 1.0);
            return;
        }
        discard;
    }

    FragColor = vec4(color.rgb, PriorityMetadata == 1 ? 1.0 : color.a);
}
