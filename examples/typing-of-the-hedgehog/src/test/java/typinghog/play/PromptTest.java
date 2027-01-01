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

    @Test void storyRailsAcceptBothEditionsOfTheirOwnGameOnly() throws Exception {
        var sonic1 = java.util.List.of("6ddb7de1e17e7f6cdb88927bd906352030daa194", "69E102855D4389C3FD1A8F3DC7D193F8EEE5FE5B");
        var sonic2 = java.util.List.of("14dd06fc3aa19a59a818ea1f6de150c9061b14d4", "8BCA5DCEF1AF3E00098666FD892DC1C2A76333F9");
        for (String name : java.util.List.of("s1-ghz3", "s1-fz", "s2-ehz2", "s2-dez")) {
            try (var stream = getClass().getResourceAsStream("/rails/" + name + ".rail")) {
                var plan = Rail.parse(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).plan();
                for (String sha1 : sonic1) assertEquals(name.startsWith("s1"), plan.supportsRom(sha1), name);
                for (String sha1 : sonic2) assertEquals(name.startsWith("s2"), plan.supportsRom(sha1), name);
                assertFalse(plan.supportsRom("0".repeat(40)), name);
            }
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
