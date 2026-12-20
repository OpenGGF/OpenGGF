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
        hub.header(c, hub.msg("keyboard.confirm.title"), null);
        String bodyText = hub.msg("keyboard.confirm.body");
        String laterText = hub.msg("keyboard.confirm.later");
        String footerHint = hub.msg("keyboard.confirm.hint");
        int footerY = hub.footerTop(c, footerHint);
        int x = 16, pw = w - 32;
        boolean forceFallback = !hub.font.coversAll(bodyText, laterText);
        HubFont.Block body = hub.font.layout(c, bodyText, pw - 16, 1, hub.languageTag(), forceFallback, 10);
        HubFont.Block later = hub.font.layout(c, laterText, pw - 16, 1, hub.languageTag(), forceFallback, 10);
        boolean rtl = typinghog.ModText.isRtl(hub.languageTag());
        int panelTop = 27;
        int gap = forceFallback ? 2 : 3;
        int panelH = body.height() + later.height() + gap + 8;
        Gfx.panel(c, x, panelTop, pw, panelH);
        int y = panelTop + 4;
        hub.font.drawBlock(c, body, x + 8, y, pw - 16, Gfx.TEXT, 1, rtl);
        y += body.height() + gap;
        hub.font.drawBlock(c, later, x + 8, y, pw - 16, forceFallback ? 0xFFC0D0EA : Gfx.DIM, 1, rtl);
        y = panelTop + panelH;
        KeyboardChoice.Active active = shown == null ? resolve(hub) : shown;
        String label = "< " + typinghog.ModText.keyboardLabel(hub.messages(), active) + " >";
        boolean labelOwn = hub.font.covers(label);
        int labelH = hub.font.height(c, label, 1, labelOwn);
        int labelY = y + (labelOwn ? 8 : 3);
        hub.font.drawCentred(c, label, w / 2, labelY, Gfx.GOLD, 1, labelOwn);
        int kbTop = labelY + labelH + (labelOwn ? 10 : 5);
        int availKbH = footerY - 5 - kbTop;
        int keyH = Math.max(9, Math.min(13, (availKbH - 8) / 5 - 2));
        int key = w >= 380 ? 17 : 15;
        int kw = Keyboard.width(key);
        keyboard.draw(c, hub.font, active.layout(), (w - kw) / 2, kbTop + 4, key, keyH, -1, null, t);
        hub.footer(c, "", footerHint);
    }

    /** The layout the screen currently offers (for tests and tools). */
    KeyLayout offered(HubScene hub) { return resolve(hub).layout(); }
}
