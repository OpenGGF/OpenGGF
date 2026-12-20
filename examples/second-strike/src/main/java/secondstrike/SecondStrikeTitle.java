package secondstrike;

import com.openggf.control.InputHandler;
import com.openggf.game.TitleScreenProvider;
import com.openggf.mods.ModMessages;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.PixelCanvas;

import java.util.Objects;

/** Small identity badge over the interactive native title; native input and fades are unchanged. */
final class SecondStrikeTitle implements TitleScreenProvider {
    private static final String COMPACT_EXTRA = " .:-_/+><=!?%[]()*, '&;@$#";
    private final TitleScreenProvider nativeTitle;
    private final ModMessages messages;
    SecondStrikeTitle(TitleScreenProvider nativeTitle, ModMessages messages) {
        this.nativeTitle = Objects.requireNonNull(nativeTitle);
        this.messages = messages;
    }
    @Override public void initialize() { nativeTitle.initialize(); }
    @Override public void update(InputHandler input) { nativeTitle.update(input); }
    @Override public void draw() { nativeTitle.draw(); }
    @Override public void drawOverlay(PixelCanvas canvas) {
        nativeTitle.drawOverlay(canvas);
        if (nativeTitle.getState() != State.ACTIVE) return;
        String label = messages != null ? messages.text("title.badge") : "SECOND STRIKE";
        if (fitsCompact(label)) {
            int width = CompactFont.width(label, 1);
            int labelX = (canvas.width() - width) / 2;
            canvas.fill(labelX - 7, 195, width + 14, 12, 0xEF102438);
            CompactFont.draw(canvas, label, labelX, 198, 1, 0xFFFFD685);
        } else {
            int width = canvas.textWidth(label);
            int labelX = (canvas.width() - width) / 2;
            canvas.fill(labelX - 7, 192, width + 14, 20, 0xEF102438);
            canvas.text(label, labelX, 194, 0xFFFFD685);
        }
    }
    private static boolean fitsCompact(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean asciiAlnum = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
            if (!asciiAlnum && COMPACT_EXTRA.indexOf(c) < 0) return false;
        }
        return true;
    }
    @Override public void setClearColor() { nativeTitle.setClearColor(); }
    @Override public void reset() { nativeTitle.reset(); }
    @Override public State getState() { return nativeTitle.getState(); }
    @Override public boolean isExiting() { return nativeTitle.isExiting(); }
    @Override public boolean isActive() { return nativeTitle.isActive(); }
    @Override public boolean ownsEscapeInput() { return nativeTitle.ownsEscapeInput(); }
    @Override public boolean supportsLevelSelectOverlay() { return nativeTitle.supportsLevelSelectOverlay(); }
    @Override public void drawFrozenForLevelSelect() { nativeTitle.drawFrozenForLevelSelect(); }
    @Override public TitleScreenAction consumeExitAction() { return nativeTitle.consumeExitAction(); }
    @Override public int startZoneIndex() { return nativeTitle.startZoneIndex(); }
    @Override public int startActIndex() { return nativeTitle.startActIndex(); }
    @Override public void setExitToLevelHandler(Runnable handler) { nativeTitle.setExitToLevelHandler(handler); }
}
