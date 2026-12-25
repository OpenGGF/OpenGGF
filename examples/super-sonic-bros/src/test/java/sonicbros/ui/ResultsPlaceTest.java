package sonicbros.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import sonicbros.view.BigFont;

/**
 * The results table writes a placing as a large number with a small suffix on its foot, inside its
 * 30-pixel row and clear of the portrait, for every placing form the shipped catalogues use.
 */
class ResultsPlaceTest {
    /** One drawn box: x, its solid rows' top, right and bottom; {@code big} marks the number. */
    private record Box(int x, int y, int right, int bottom, boolean big) { }

    private static List<Box> draw(String label) {
        List<Box> boxes = new ArrayList<>();
        SceneCanvas canvas = (SceneCanvas) Proxy.newProxyInstance(SceneCanvas.class.getClassLoader(),
                new Class<?>[] {SceneCanvas.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "draw" -> {
                        if (args[0] instanceof SceneImage img) {
                            float scale = args.length > 3 ? ((SceneDraw) args[3]).scaleX() : 1;
                            int x = Math.round((float) args[1]);
                            int y = Math.round((float) args[2]);
                            // The small font is a tinted mask; the number is drawn in its own colours.
                            boolean tinted = args.length > 3
                                    && ((SceneDraw) args[3]).tint() != SceneDraw.plain().tint();
                            int[] rows = BigFont.solidRows(img);
                            boxes.add(new Box(x, y + Math.round(rows[0] * scale),
                                    x + Math.round(img.width() * scale), y + Math.round(rows[1] * scale),
                                    !tinted));
                        }
                        yield null;
                    }
                    case "text" -> {
                        String s = (String) args[0];
                        int x = (int) args[1];
                        int y = (int) args[2];
                        boxes.add(new Box(x, y, x + 8 * s.length(), y + 12, false));
                        yield null;
                    }
                    case "textWidth" -> 8 * ((String) args[0]).length();
                    case "textHeight" -> 12;
                    default -> null;
                });
        ResultsScreen.drawPlace(canvas, new BigFont(), label, X, Y, MAX_RIGHT, 0xFFE0E0E0, 0xFF808090);
        return boxes;
    }

    private static final int X = 46;
    private static final int Y = 70;
    private static final int MAX_RIGHT = 86;

    /** Every placing form in the shipped catalogues, plus the English fourth place. */
    private static final String[] FORMS = {
            "1ST", "2ND", "3RD", "4TH", "1.", "1.º", "1º", "1°", "1ER", "2E", "1ला", "KE-1", "1位", "1위",
            "1-Е", "ที่ 1", "第1", "الأول", "پہلا", "১ম"};

    @Test
    void labelsSplitAroundTheirNumber() {
        assertEquals(new ResultsScreen.Place("", "1", "ST"), ResultsScreen.Place.of("1ST"));
        assertEquals(new ResultsScreen.Place("KE-", "1", ""), ResultsScreen.Place.of("KE-1"));
        assertEquals(new ResultsScreen.Place("第", "1", ""), ResultsScreen.Place.of("第1"));
        assertEquals(new ResultsScreen.Place("", "12", "TH"), ResultsScreen.Place.of("12TH"));
        assertEquals(new ResultsScreen.Place("ที่ ", "1", ""), ResultsScreen.Place.of("ที่ 1"));
        // Bengali digits are not ASCII digits: the label stays whole.
        assertEquals(new ResultsScreen.Place("১ম", "", ""), ResultsScreen.Place.of("১ম"));
    }

    @Test
    void everyFormStaysInsideItsRowAndClearOfThePortrait() {
        for (String form : FORMS) {
            List<Box> boxes = draw(form);
            assertTrue(!boxes.isEmpty(), form + " draws");
            for (Box b : boxes) {
                assertTrue(b.x() >= X - 1 && b.right() <= MAX_RIGHT + 1, form + " stays in x: " + b);
                assertTrue(b.y() >= Y && b.bottom() <= Y + ResultsScreen.ROW_H,
                        form + " stays in its row: " + b);
            }
        }
    }

    @Test
    void theNumberDominatesAndTheSuffixSitsOnItsFoot() {
        for (String form : new String[] {"1ST", "2ND", "3RD", "4TH"}) {
            List<Box> boxes = draw(form);
            assertEquals(2, boxes.size(), form);
            Box number = boxes.get(0);
            Box suffix = boxes.get(1);
            assertTrue(number.big() && !suffix.big(), form + " draws the number, then the suffix");
            int numberH = number.bottom() - number.y();
            int suffixH = suffix.bottom() - suffix.y();
            // Twice the suffix's glyph, less the one-pixel outline both share.
            assertTrue(numberH >= 2 * suffixH - 2,
                    form + " number " + numberH + " px against suffix " + suffixH);
            assertTrue(suffix.x() >= number.right() - 2, form + " suffix follows the number");
            assertTrue(Math.abs(suffix.bottom() - number.bottom()) <= 1,
                    form + " suffix foot " + suffix.bottom() + " sits on the number's foot "
                            + number.bottom());
        }
    }
}
