package typinghog.hub;

import com.openggf.mods.scene.SceneCanvas;
import java.util.List;
import typinghog.core.KeyLayout;
import typinghog.core.KeyboardChoice;
import typinghog.core.KeyboardText;

/**
 * The one-time "confirm your keyboard" screen: shown on first launch when the operating
 * system's layout cannot be read and the player's language is not English, so the guide's
 * layout is only a guess from the language. Left and Right step through the layouts with Tails'
 * keyboard redrawn in each; Enter (or Escape, or a pad's A/B) keeps the one shown. Keeping the
 * guess leaves the setting on AUTO, so a layout the host can read later still wins; picking
 * another saves it. Either way the question is not asked again.
 */
final class KeyboardScreen implements Screen {
    private final Keyboard keyboard = new Keyboard();
    /** AUTO's guess first, then every manual layout. */
    private List<String> choices = List.of(KeyboardText.AUTO);
    private int index;
    /** The layout the current choice draws, resolved when the choice changes. */
    private KeyboardChoice.Active shown;

    @Override public String name() { return "KEYBOARD"; }

    @Override public void open(HubScene hub) {
        choices = KeyboardChoice.settings();
        index = Math.max(0, choices.indexOf(hub.profile.keyboard()));
        shown = resolve(hub);
        hub.audio.theme(HubAudio.Theme.MENU);
    }

    @Override public void update(HubScene hub) {
        Controls in = hub.controls;
        if (in.left() || in.right()) {
            index = Math.floorMod(index + (in.left() ? -1 : 1), choices.size());
            shown = resolve(hub);
            hub.audio.cue(HubAudio.Cue.MOVE);
        }
        if (in.accept() || in.back()) {
            hub.profile.keyboard(choices.get(index));
            hub.profile.keyboardConfirmed(true);
            hub.refreshKeyboard();
            hub.save();
            hub.audio.cue(HubAudio.Cue.CONFIRM);
            hub.go(hub.title);
        }
    }

    /** The layout the current choice draws: AUTO's guess, or the manual layout. */
    private KeyboardChoice.Active resolve(HubScene hub) {
        return KeyboardChoice.resolve(choices.get(index), hub.profile.keyboardReading(), hub.languageTag());
    }

    @Override public void draw(HubScene hub, SceneCanvas c) {
        long t = hub.ticks;
        int w = c.width();
        hub.backdrop(c, 0.6f);
        hub.header(c, KeyboardText.CONFIRM_TITLE, null);
        int x = 16, pw = w - 32;
        List<String> body = hub.font.wrap(KeyboardText.CONFIRM_BODY, pw - 16, 1);
        List<String> later = hub.font.wrap(KeyboardText.CONFIRM_LATER, pw - 16, 1);
        Gfx.panel(c, x, 30, pw, (body.size() + later.size()) * 10 + 13);
        int y = 35;
        for (String line : body) {
            hub.font.shadow(c, line, x + 8, y, Gfx.TEXT, 1);
            y += 10;
        }
        y += 3;
        for (String line : later) {
            hub.font.shadow(c, line, x + 8, y, Gfx.DIM, 1);
            y += 10;
        }
        KeyboardChoice.Active active = shown == null ? resolve(hub) : shown;
        String label = "< " + active.label() + " >";
        hub.font.centred(c, label, w / 2, y + 12, Gfx.GOLD, 1);
        int key = w >= 380 ? 17 : 15;
        int kw = Keyboard.width(key);
        keyboard.draw(c, hub.font, active.layout(), (w - kw) / 2, y + 34, key, 13, -1, null, t);
        hub.footer(c, "", KeyboardText.CONFIRM_HINT);
    }

    /** The layout the screen currently offers (for tests and tools). */
    KeyLayout offered(HubScene hub) { return resolve(hub).layout(); }
}
