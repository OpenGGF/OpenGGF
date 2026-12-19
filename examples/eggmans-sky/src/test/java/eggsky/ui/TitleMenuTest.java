package eggsky.ui;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The title menu lists only the mod's entries; Back, not a menu row, returns to the stock game. */
class TitleMenuTest {
    @Test void menuHasNoStockGameEntry() {
        assertEquals(List.of("NEW EXPEDITION", "HOW TO PLAY"), TitleMode.menu(false));
        assertEquals(List.of("CONTINUE", "NEW EXPEDITION", "HOW TO PLAY"), TitleMode.menu(true));
    }
}
