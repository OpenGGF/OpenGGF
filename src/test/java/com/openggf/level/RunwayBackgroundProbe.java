package com.openggf.level;

import com.openggf.game.GameServices;
import com.openggf.game.render.SpecialRenderEffect;
import com.openggf.game.render.SpecialRenderEffectContext;
import com.openggf.game.render.SpecialRenderEffectStage;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.render.ScenePresentationPass;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Background-only readback and state observations for the hosted runway route. */
public final class RunwayBackgroundProbe implements SpecialRenderEffect {
    private RgbaImage last;
    private final LevelManager level = GameServices.level();

    public void register() { GameServices.specialRenderEffectRegistry().register(this); }
    @Override public SpecialRenderEffectStage stage() { return SpecialRenderEffectStage.AFTER_BACKGROUND; }
    @Override public void render(SpecialRenderEffectContext context) {
        context.graphicsManager().registerCommand((x, y, w, h) ->
                last = ScreenshotCapture.captureFramebuffer(320, 224));
    }

    public boolean hasPreview() { return level.runway.background() != null; }
    public RgbaImage last() { return assertNotNullPicture(last); }

    private static RgbaImage assertNotNullPicture(RgbaImage image) {
        assertNotNull(image, "AFTER_BACKGROUND readback must run");
        return image;
    }

    public RgbaImage outgoing() {
        level.spritePresentationRenderer().renderBackgroundShader(new ArrayList<>());
        GraphicsSceneInternalAccess.flushHostScene(GameServices.graphics());
        return ScreenshotCapture.captureFramebuffer(320, 224);
    }

    public RgbaImage incoming() {
        var picture = level.runway.background().picture(level.getFrameCounter(), 320, 224);
        return new RgbaImage(picture.width(), picture.height(), picture.argb());
    }

    public int previewTexture() throws ReflectiveOperationException {
        var pass = RunwayBackground.class.getDeclaredField("pass");
        pass.setAccessible(true);
        var texture = ScenePresentationPass.class.getDeclaredField("sceneryTexture");
        texture.setAccessible(true);
        return texture.getInt(pass.get(level.runway.background()));
    }

    public record LiveState(int tiles, int palette, int scroll, int backgroundY) { }

    public LiveState liveState() {
        var current = level.getCurrentLevel();
        var scratch = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        int tiles = 1;
        var graphics = GameServices.graphics();
        for (int i = 0; i < current.getPatternCount(); i++) {
            current.getPattern(i).copyInto(scratch, 0);
            tiles = 31 * tiles + Arrays.hashCode(scratch);
            tiles = 31 * tiles + java.util.Objects.hashCode(graphics.getPatternAtlas().getEntry(i));
        }
        int palette = 1;
        for (int line = 0; line < current.getPaletteCount(); line++) {
            for (int i = 0; i < 16; i++) {
                var c = current.getPalette(line).getColor(i);
                palette = 31 * palette + (c.r & 255) * 65536 + (c.g & 255) * 256 + (c.b & 255);
            }
        }
        return new LiveState(tiles, palette, Arrays.hashCode(GameServices.parallax().getHScroll()),
                GameServices.parallax().getVscrollFactorBG());
    }
}
