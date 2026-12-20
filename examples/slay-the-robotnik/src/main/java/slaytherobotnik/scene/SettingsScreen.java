package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import java.util.Map;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.Hotspots;

/** Options kept in the profile: combat speed, screen shake, music and sound effects. */
final class SettingsScreen implements Screen {
    /** Profile keys; each is 0 (the default) or 1. */
    static final String FAST_COMBAT = "setting.fast";
    static final String NO_SHAKE = "setting.noshake";
    static final String NO_MUSIC = "setting.nomusic";
    static final String NO_SFX = "setting.nosfx";

    private final Hotspots spots = new Hotspots();

    private void layout(Shell shell) {
        spots.clear();
        int bw = 260;
        int x = shell.width() / 2 - bw / 2;
        int y = 52;
        for (String id : new String[] {FAST_COMBAT, NO_SHAKE, NO_MUSIC, NO_SFX}) {
            spots.add(id, x, y, bw, 20);
            y += 24;
        }
        spots.add("back", shell.width() / 2 - 50, 192, 100, 18);
    }

    @Override
    public void update(Shell shell) {
        layout(shell);
        String before = spots.focused();
        String picked = spots.update(shell.in);
        if (before != null && !before.equals(spots.focused())) {
            shell.sfx(Sounds.SFX_CURSOR);
        }
        if (shell.in.back || shell.in.mouse.rightPressed() || "back".equals(picked)) {
            shell.saveProfile();
            shell.sfx(Sounds.SFX_SWITCH);
            shell.go(new TitleScreen());
            return;
        }
        if (picked != null) {
            shell.profile.set(picked, 1 - shell.profile.get(picked));
            shell.saveProfile();
            if (picked.equals(NO_MUSIC)) {
                if (shell.profile.get(NO_MUSIC) == 1) {
                    shell.ctx.audio().stopMusic();
                } else {
                    shell.resumeMusic();
                }
            }
            shell.sfx(Sounds.SFX_STARPOST);
        }
    }

    private static String label(Shell shell, String id) {
        boolean on = shell.profile.get(id) == 1;
        return switch (id) {
            case FAST_COMBAT -> shell.tr("settings.combat_speed", Map.of("mode", on ? "fast" : "normal"));
            case NO_SHAKE -> shell.tr("settings.screen_shake", Map.of("state", on ? "off" : "on"));
            case NO_MUSIC -> shell.tr("settings.music", Map.of("state", on ? "off" : "on"));
            default -> shell.tr("settings.sfx", Map.of("state", on ? "off" : "on"));
        };
    }

    @Override
    public void draw(Shell shell, SceneCanvas c) {
        Backdrops.menu(c, shell.width(), shell.height(), shell.ticks);
        var f = shell.font;
        String heading = shell.tr("settings.title");
        f.drawOutlined(c, heading, (shell.width() - f.width(c, heading, 2)) / 2, 18, Colors.GOLD, 2);
        layout(shell);
        for (Hotspots.Spot s : spots.spots()) {
            String text = s.id().equals("back") ? shell.tr("ui.back") : label(shell, s.id());
            Gfx.button(c, f, text, s.x(), s.y(), s.w(), s.h(), spots.isFocused(s.id()), true, shell.ticks);
        }
        String hint = shell.tr("settings.speed_hint");
        int hy = 156;
        for (String line : f.wrap(c, hint, shell.width() - 24)) {
            f.drawShadowed(c, line, (shell.width() - f.width(c, line)) / 2, hy, Colors.TEXT_DIM);
            hy += f.lineHeight(c, line);
        }
    }
}
