package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import starpost.ui.Text;

/** Options: music, day length, Momentum or stamina, and (in play) quitting to the title. */
final class OptionsMenu implements Screen {
    private final boolean inGame;
    private int cursor;

    OptionsMenu(boolean inGame) {
        this.inGame = inGame;
    }

    @Override
    public boolean overlay() {
        return true;
    }

    private int rows(Settings settings) {
        return 3 + (settings.replacementRequired() ? 1 : 0) + (inGame ? 1 : 0);
    }

    @Override
    public void update(Shell shell) {
        Settings s = shell.settings;
        cursor = Math.min(cursor, rows(s) - 1);
        if (shell.in.back || shell.in.menu && !shell.in.confirm) {
            s.flush();
            shell.apply();
            shell.pop();
            return;
        }
        if (shell.in.downPressed) {
            cursor = (cursor + 1) % rows(s);
        } else if (shell.in.upPressed) {
            cursor = (cursor + rows(s) - 1) % rows(s);
        }
        boolean change = shell.in.confirm || shell.in.leftPressed || shell.in.rightPressed;
        if (!change) {
            return;
        }
        shell.sfx(Sfx.SWITCH);
        switch (cursor) {
            case 0 -> s.music = !s.music;
            case 1 -> s.dayMinutes = s.dayMinutes == 14 ? 20 : s.dayMinutes == 20 ? 28 : 14;
            case 2 -> s.stamina = !s.stamina;
            default -> {
                if (shell.in.confirm) {
                    if (s.replacementRequired() && cursor == 3) {
                        shell.push(new ConfirmMenu(shell.t("options.confirm.replace"), () -> s.replaceStoredOptions()));
                    } else {
                        shell.pop();
                        shell.push(new ConfirmMenu(shell.t("options.confirm.quit"), () -> shell.go(new TitleScreen())));
                    }
                }
                return;
            }
        }
        s.save();
        shell.apply();
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        Settings s = shell.settings;
        int w = 310, h = 40 + rows(s) * 18 + 24, x = (canvas.width() - w) / 2, y = 48;
        Text.panel(canvas, x, y, w, h);
        Text.shadow(canvas, shell.t("options.title"), x + 10, y + 8, Text.YELLOW);
        String[] labels = s.replacementRequired()
                ? new String[]{shell.t("options.music"), shell.t("options.day_length"), shell.t("options.energy"),
                        shell.t("options.replace_stored"), shell.t("options.quit_title")}
                : new String[]{shell.t("options.music"), shell.t("options.day_length"), shell.t("options.energy"),
                        shell.t("options.quit_title")};
        String[] values = {
                shell.t(s.music ? "options.on" : "options.off"),
                shell.t("options.minutes", java.util.Map.of("count", s.dayMinutes)),
                shell.t(s.stamina ? "options.stamina" : "options.momentum"),
                "", ""
        };
        for (int i = 0; i < rows(s); i++) {
            int ry = y + 28 + i * 18;
            int colour = i == cursor ? Text.YELLOW : Text.WHITE;
            Text.shadow(canvas, (i == cursor ? "> " : "  ") + labels[i], x + 12, ry, colour);
            Text.right(canvas, values[i], x + w - 12, ry, colour);
        }
        String hint = cursor == 2 ? shell.t(s.stamina ? "options.hint.stamina" : "options.hint.momentum")
                : cursor == 1 ? shell.t("options.hint.day_length") : "";
        Text.note(canvas, hint, x + 10, y + h - 18, w - 20, Text.GREY);
    }
}
