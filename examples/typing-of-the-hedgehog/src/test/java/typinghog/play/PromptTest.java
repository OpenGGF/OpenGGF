package typinghog.play;

import com.openggf.mods.ui.PixelCanvas;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import typinghog.art.PlateFont;
import typinghog.art.Plates;
import typinghog.core.Prompt;
import typinghog.rails.Rail;
import static org.junit.jupiter.api.Assertions.*;

class PromptTest {
    @Test void highlightSkipsTheExtraSpaceAroundRemovedPunctuation() throws Exception {
        var image = new BufferedImage(100, 20, BufferedImage.TYPE_INT_ARGB);
        var pixels = new PixelCanvas() {
            public int width() { return image.getWidth(); }
            public int height() { return image.getHeight(); }
            public void fill(int x, int y, int w, int h, int colour) {
                for (int i = x; i < x + w; i++)
                    for (int j = y; j < y + h; j++) image.setRGB(i, j, colour);
            }
        };
        try (var stream = getClass().getResourceAsStream("/art/plate-font.txt")) {
            var plates = new Plates(new PlateFont(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
            var prompt = Prompt.of("rock & roll", false, false);
            plates.draw(pixels, prompt, 6, Plates.Style.LOCKED, 50, 16, false, 0);
            int x = 50 - plates.width(prompt) / 2 + 3 + 7 * PlateFont.ADVANCE;
            assertTrue(java.util.Arrays.stream(image.getRGB(x, 5, 5, 9, null, 0, 5))
                    .anyMatch(pixel -> pixel == Plates.TYPED));
        }
    }

    @Test void missingRailFieldsAreFormatErrors() {
        String header = "format 2\ngame s1\nzone 0\nact 0\npolicy forward-v1\ncombat live-restore-v1\ncourse regular\nlaunch held-run\n";
        for (String key : java.util.List.of("policy", "course", "launch")) {
            var error = assertThrows(IllegalArgumentException.class,
                    () -> Rail.parse(header.replaceFirst(key + " .*", "")));
            assertTrue(error.getMessage().contains(key));
        }
    }
}
