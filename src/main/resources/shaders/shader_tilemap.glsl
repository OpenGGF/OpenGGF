
uniform sampler2D TilemapTexture;    // RGBA8 tile descriptors
uniform sampler2D PatternLookup;      // RGBA8: R=tileX, G=tileY, B=page
uniform sampler2D AtlasTexture;       // Indexed color atlas, page 0 (GL_RED)
uniform sampler2D SecondAtlasTexture; // Indexed color atlas, page 1 (GL_RED)
uniform sampler2D Palette;           // Combined palette texture
uniform sampler2D UnderwaterPalette; // Underwater palette
uniform float TotalPaletteLines;

uniform float TilemapWidth;          // In tiles
uniform float TilemapHeight;         // In tiles
uniform float TilemapRingBaseX;      // Physical X origin for logical BG column zero
uniform float TilemapRingBaseY;      // Physical Y origin for logical BG row zero
uniform float AtlasWidth;            // In pixels
uniform float AtlasHeight;           // In pixels
uniform float LookupSize;            // Pattern lookup width
uniform float WindowWidth;           // Target width in pixels (FBO)
uniform float WindowHeight;          // Target height in pixels (FBO)
uniform float ViewportWidth;         // Actual GL viewport width
uniform float ViewportHeight;        // Actual GL viewport height
uniform float ViewportOffsetX;       // GL viewport X offset
uniform float ViewportOffsetY;       // GL viewport Y offset
uniform float WorldOffsetX;          // World X at left edge
uniform float WorldOffsetY;          // World Y at top edge
uniform int ClipHorizontal;         // Finite world-layout foreground; no opposite-edge samples
uniform int WrapY;                   // 1 to wrap vertically, 0 to clamp
uniform int PriorityPass;            // -2 = all with priority in alpha, -1 = all, 0 = low, 1 = high
uniform int MaskOutput;              // 1 = output white mask, 0 = output actual color
uniform int UseUnderwaterPalette;
uniform float WaterlineScreenY;
uniform sampler2D HScrollTexture;    // Per-scanline BG scroll (R32F, 224 entries)
// For the screen-width BG pass: logical period, source height, source X, fine Y.
uniform vec4 BackgroundProjection;
uniform vec2 BackgroundShimmer; // style, screen waterline
uniform sampler2D BackgroundLineVScrollTexture;
uniform int PerLineScroll;           // 1 = per-scanline HScroll, 0 = uniform WorldOffsetX
uniform float ColumnPhaseX; // Cinematic raster tile left edge modulo one VSRAM column
uniform sampler2D VScrollColumnTexture; // Per-column VScroll (R32F, ceil(displayWidth / 16) entries)
uniform int PerColumnVScroll;        // 1 = apply per-column VScroll to worldY
uniform float VScrollColumnCount;    // Texel count of VScrollColumnTexture; WindowWidth is the FBO width for BG passes and must not size the lookup
uniform float ScreenHeight;          // Visible scanline count (224.0)
uniform float PerLineScrollSampleYOffsetPx;
uniform float VDPWrapWidth;          // VDP nametable width in tiles (64.0), 0 = use TilemapWidth
uniform float VDPWrapHeight;         // VDP nametable height in tiles, 0 = disabled
uniform float NametableBase;         // Starting tilemap column for VDP-style wrapping
uniform float UpperBandWrapHeightPx; // If >0, rows above this BG-local Y wrap within UpperBandWrapWidthTiles
uniform float UpperBandWrapWidthTiles;
uniform int FrameCounter;            // For shimmer animation
uniform int ShimmerStyle;            // 0 = none, 1 = S1 integer-snapped shimmer

out vec4 FragColor;

// Sonic 1 LZ/SBZ3 foreground underwater scroll table (Lz_Scroll_Data).
// Reference: s1disasm/_inc/DeformLayers.asm (Deform_LZ).
int sampleS1LzForegroundShimmer(int index8)
{
    int idx = index8 & 0xFF;
    bool negativeBand = (idx >= 128 && idx < 144);
    bool positiveBand = (idx < 16) || (idx >= 160 && idx < 176);

    if (!negativeBand && !positiveBand) {
        return 0;
    }

    int local = idx & 0x0F;
    int magnitude = 0;

    if (local < 2) {
        magnitude = 1;
    } else if (local < 4) {
        magnitude = 2;
    } else if (local < 8) {
        magnitude = 3;
    } else if (local < 10) {
        magnitude = 2;
    } else if (local < 12) {
        magnitude = 1;
    }

    return negativeBand ? -magnitude : magnitude;
}

void main()
{
    // Fragment centres in viewport space (0..ViewportWidth/Height),
    // origin at bottom-left.
    float viewportX = gl_FragCoord.x - ViewportOffsetX;
    float viewportY = gl_FragCoord.y - ViewportOffsetY;

    if (viewportX < 0.0 || viewportY < 0.0 || viewportX >= ViewportWidth || viewportY >= ViewportHeight) {
        discard;
    }

    // Convert physical viewport pixels to logical game pixels, snapping to whole
    // game pixels so scanline/layer sampling stays stable under upscaling.
    // Keep centres through division: flooring an exact integer boundary can
    // select the preceding row when the GPU reciprocal rounds downward.
    float pixelX = floor((viewportX * WindowWidth) / ViewportWidth);
    // Match shader_parallax_bg at exact row boundaries, including 224 to 240.
    float pixelYFromTop = float(int((ViewportHeight - viewportY) * WindowHeight) / int(ViewportHeight));

    // Apply underwater shimmer distortion to horizontal position
    float shimmerDistortion = 0.0;
    if (UseUnderwaterPalette == 1 && pixelYFromTop >= WaterlineScreenY && ShimmerStyle > 0) {
        if (ShimmerStyle == 1) {
            // ROM-accurate S1 foreground shimmer:
            // Deform_LZ writes FG underwater HScroll as:
            //   fgScroll = -screenposx + Lz_Scroll_Data[(v_lz_deform + screenposy + line) & 0xFF]
            // with v_lz_deform incrementing by +0x80 each frame.
            // On 68000, move.b from a word address reads the high byte first (big-endian),
            // so the sampled phase advances by +1 every 2 frames (not 0/128 flip).
            int deformPhase = (FrameCounter >> 1) & 0xFF;
            int worldLine = int(floor(WorldOffsetY + pixelYFromTop));
            int tableIndex = (worldLine + deformPhase) & 0xFF;
            int tableOffset = sampleS1LzForegroundShimmer(tableIndex);

            // Convert HScroll delta to world-space sample offset.
            shimmerDistortion = -float(tableOffset);
        }
    }

    float worldX;
    float sourceY = pixelYFromTop;
    if (PerLineScroll == 1) {
        // Each scanline has its own BG offset from the VDP HScroll table.
        float scanline = clamp(pixelYFromTop - PerLineScrollSampleYOffsetPx, 0.0, ScreenHeight - 1.0);
        float lineCoord = (scanline + 0.5) / ScreenHeight;
        float hScroll = texture(HScrollTexture, vec2(lineCoord, 0.5)).r * 32767.0;
        worldX = pixelX - hScroll;
        if (BackgroundProjection.x > 0.0) {
            // Resolve the same source pixel that the wide FBO compositor would sample.
            // Keep its logical modulo even when only the screen-width result is rasterized.
            float vScroll = texture(BackgroundLineVScrollTexture, vec2(lineCoord, 0.5)).r * 32767.0;
            if (PerColumnVScroll == 1) {
                float columns = max(1.0, ceil((WindowWidth + ColumnPhaseX) / 16.0));
                float column = clamp(floor((pixelX + ColumnPhaseX) / 16.0), 0.0, columns - 1.0);
                vScroll += texture(VScrollColumnTexture, vec2((column + 0.5) / columns, 0.5)).r * 32767.0;
            }
            float distortion = 0.0;
            if (BackgroundShimmer.x == 1.0 && pixelYFromTop >= BackgroundShimmer.y) {
                float angle = ((pixelYFromTop - BackgroundShimmer.y) * 0.031) + (float(FrameCounter) * 0.025);
                distortion = floor(sin(angle) * 3.0 + 0.5);
            }
            float sourceX = mod(pixelX - round(hScroll) + distortion - BackgroundProjection.z, BackgroundProjection.x);
            if (sourceX < 0.0) sourceX += BackgroundProjection.x;
            // A non-power-of-two period can return the upper endpoint after
            // float modulo. The first column must wrap to zero, not the gutter.
            sourceX = floor(sourceX + 0.5);
            worldX = WorldOffsetX + (sourceX >= BackgroundProjection.x ? 0.0 : sourceX);
            sourceY = floor(clamp(pixelYFromTop + BackgroundProjection.w + vScroll,
                    0.0, BackgroundProjection.y - 1.0) + 0.5);
        }
    } else {
        worldX = WorldOffsetX + pixelX + shimmerDistortion;
    }
    float columnVScroll = 0.0;
    if (BackgroundProjection.x == 0.0 && PerColumnVScroll == 1) {
        float vScrollColumnCount = VScrollColumnCount > 0.0
            ? VScrollColumnCount
            : max(1.0, ceil(WindowWidth / 16.0));
        float column = clamp(floor((pixelX + ColumnPhaseX) / 16.0), 0.0, vScrollColumnCount - 1.0);
        float columnTexCoord = (column + 0.5) / vScrollColumnCount;
        columnVScroll = texture(VScrollColumnTexture, vec2(columnTexCoord, 0.5)).r * 32767.0;
    }
    float worldY = WorldOffsetY + sourceY + columnVScroll;

    float tileXf = floor(worldX / 8.0);
    float tileYf = floor(worldY / 8.0);
    float localBandY = worldY;
    if (WrapY == 1) {
        float wrapHeightPx = TilemapHeight * 8.0;
        localBandY = mod(localBandY, wrapHeightPx);
        if (localBandY < 0.0) localBandY += wrapHeightPx;
    }

    // Native VDP planes wrap; the 320px camera hides finite layout edges.
    // Widescreen clipping is our presentation extension, measured in camera/world
    // space. HScroll is a texture coordinate, not a physical level boundary:
    // SSZ2's Plane A clouds drift indefinitely through ApplyFGDeformation. Testing
    // tileXf here erased those clouds when their samples passed the layout width.
    // Keep that native texture wrap inside the finite visible world, including
    // the identical sampling used by the sprite-priority mask.
    float finiteWorldX = WorldOffsetX + pixelX;
    if (ClipHorizontal == 1 && (finiteWorldX < 0.0 || finiteWorldX >= TilemapWidth * 8.0)) discard;

    if (UpperBandWrapWidthTiles > 0.0 && UpperBandWrapHeightPx > 0.0 && localBandY < UpperBandWrapHeightPx) {
        tileXf = mod(tileXf, UpperBandWrapWidthTiles);
        if (tileXf < 0.0) tileXf += UpperBandWrapWidthTiles;
    } else if (VDPWrapWidth > 0.0) {
        // VDP nametable simulation for AIZ ocean-to-beach transition.
        // Two modes based on whether the camera has started revealing beach tiles:
        //
        // Transition (NametableBase > 0) with tileXf >= 0:
        //   Read tiles directly from the level layout. The layout already has
        //   ocean at low positions and beach further right, so per-line HScroll
        //   naturally produces the correct mix without any ring-buffer boundary
        //   artifacts (no staircase).
        //
        // Ocean phase (NametableBase == 0) or negative tileXf:
        //   Wrap within VDP width so the 64-tile ocean pattern repeats.
        //   Deep bands with negative worldX always see ocean here, which is
        //   the visually correct result for underwater scroll layers.
        if (NametableBase > 0.0 && tileXf >= 0.0) {
            tileXf = mod(tileXf, TilemapWidth);
            if (tileXf < 0.0) tileXf += TilemapWidth;
        } else {
            float pos = mod(tileXf, VDPWrapWidth);
            if (pos < 0.0) pos += VDPWrapWidth;
            tileXf = pos;
        }
    } else {
        tileXf = mod(tileXf, TilemapWidth);
        if (tileXf < 0.0) tileXf += TilemapWidth;
    }

    if (WrapY == 1) {
        tileYf = mod(tileYf, TilemapHeight);
        if (tileYf < 0.0) tileYf += TilemapHeight;
    } else {
        if (tileYf < 0.0 || tileYf >= TilemapHeight) {
            discard;
        }
    }

    // VDP vertical nametable wrap - maps tall tilemaps back into valid data range.
    // On real hardware the BG nametable is 64x32 cells; tiles beyond row 31 wrap
    // back to row 0.  Zones whose BG data fits within 32 rows (e.g. HTZ) set
    // VDPWrapHeight = 32 so the earthquake scroll (tileY ~98) reads valid tiles.
    // Zones with taller BG data (e.g. MCZ, 85+ rows) leave VDPWrapHeight = 0.
    if (VDPWrapHeight > 0.0) {
        tileYf = mod(tileYf, VDPWrapHeight);
        if (tileYf < 0.0) tileYf += VDPWrapHeight;
    }

    float physicalTileX = mod(tileXf + TilemapRingBaseX, TilemapWidth);
    if (physicalTileX < 0.0) physicalTileX += TilemapWidth;
    float physicalTileY = mod(tileYf + TilemapRingBaseY, TilemapHeight);
    if (physicalTileY < 0.0) physicalTileY += TilemapHeight;
    // Layout wrap is complete. Fetch the descriptor by its exact cell,
    // independently of the allocation and sampler wrap mode.
    vec4 desc = texelFetch(TilemapTexture, ivec2(physicalTileX, physicalTileY), 0);

    if (desc.a < 0.5) {
        discard;
    }

    // Convert the normalized samples back to bytes before decoding bit fields.
    // A sample that lands just below an integer must still recover that byte.
    ivec2 descriptor = ivec2(round(desc.rg * 255.0));
    int patternIndex = descriptor.r | ((descriptor.g & 7) << 8);
    int paletteIndex = (descriptor.g >> 3) & 3;
    int priority = descriptor.g >> 7;

    if (PriorityPass >= 0 && priority != PriorityPass) {
        discard;
    }

    float localX = mod(worldX, 8.0);
    if (localX < 0.0) localX += 8.0;
    float localY = mod(worldY, 8.0);
    if (localY < 0.0) localY += 8.0;
    localX = floor(localX);
    localY = floor(localY);

    if ((descriptor.g & 32) != 0) {
        localX = 7.0 - localX;
    }
    // Note: VFlip=false means flip (matching PatternDesc behavior)
    if ((descriptor.g & 64) != 0) {
        localY = 7.0 - localY;
    }

    float lookupU = (float(patternIndex) + 0.5) / LookupSize;
    vec4 lookup = texture(PatternLookup, vec2(lookupU, 0.5));
    vec2 atlasTile = round(lookup.rg * 255.0);

    float atlasPixelX = atlasTile.x * 8.0 + localX + 0.5;
    float atlasPixelY = atlasTile.y * 8.0 + localY + 0.5;

    vec2 atlasUv = vec2(atlasPixelX / AtlasWidth, atlasPixelY / AtlasHeight);
    // The normalized blue byte of the RGBA8 lookup identifies the atlas page.
    float index = (lookup.b > 0.5 / 255.0
            ? texture(SecondAtlasTexture, atlasUv).r
            : texture(AtlasTexture, atlasUv).r) * 255.0;

    if (index < 0.1) {
        discard;
    }

    // Preserve the palette line in the priority buffer. Some ROM scenes use
    // palette priority to place a sprite between two high-priority tile groups.
    if (MaskOutput == 1) {
        FragColor = vec4(1.0, float(paletteIndex) / 3.0, 0.0, 1.0);
        return;
    }

    float paletteX = (index + 0.5) / 16.0;
    // Each sampler owns its capacity; normal and underwater textures can differ.
    float paletteY = (float(paletteIndex) + 0.5) / float(textureSize(Palette, 0).y);
    float underwaterPaletteY = (float(paletteIndex) + 0.5) / float(textureSize(UnderwaterPalette, 0).y);
    vec4 color;
    if (UseUnderwaterPalette == 1 && sourceY >= WaterlineScreenY) {
        color = texture(UnderwaterPalette, vec2(paletteX, underwaterPaletteY));
    } else {
        color = texture(Palette, vec2(paletteX, paletteY));
    }

    if (PriorityPass == -2) {
        // Combined background or logical terrain pass: keep tile priority and palette in
        // unused alpha so color and sprite-mask replay share one sampled image.
        // Zero pixels were discarded above and remain fully transparent.
        FragColor = vec4(color.rgb, priority == 0 ? 0.25 : 0.5 + float(paletteIndex) / 8.0);
    } else {
        FragColor = color;
    }
}
