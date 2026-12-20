package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import starpost.ui.Text;

/** A yes/no question over the game. */
final class ConfirmMenu implements Screen {
    private final String question;
    private final Runnable yes;
    private boolean choiceYes = true;

    ConfirmMenu(String question, Runnable yes) {
        this.question = question;
        this.yes = yes;
    }

    @Override
    public boolean overlay() {
        return true;
    }

    @Override
    public void update(Shell shell) {
        if (shell.in.leftPressed || shell.in.rightPressed || shell.in.upPressed || shell.in.downPressed) {
            choiceYes = !choiceYes;
            shell.sfx(Sfx.SWITCH);
        } else if (shell.in.confirm) {
            shell.pop();
            if (choiceYes) {
                yes.run();
            }
        } else if (shell.in.back) {
            shell.pop();
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        int maxW = canvas.width() - 32;
        java.util.List<String> lines = Text.wrap(canvas, question, maxW - 24, shell.langTag());
        int pitch = Text.lineHeight(canvas, lines);
        int textW = 0;
        for (String line : lines) {
            textW = Math.max(textW, canvas.textWidth(line));
        }
        int w = Math.min(maxW, Math.max(200, textW + 32));
        int h = 34 + lines.size() * pitch;
        int x = (canvas.width() - w) / 2, y = (canvas.height() - h) / 2 - 12;
        Text.panel(canvas, x, y, w, h);
        for (int i = 0; i < lines.size(); i++) {
            Text.centred(canvas, lines.get(i), y + 10 + i * pitch, Text.WHITE);
        }
        String yes = (choiceYes ? "> " : "  ") + shell.t("confirm.yes");
        String no = (choiceYes ? "  " : "> ") + shell.t("confirm.no");
        int btnY = y + 14 + lines.size() * pitch;
        Text.shadow(canvas, yes, canvas.width() / 2 - 64, btnY, choiceYes ? Text.YELLOW : Text.GREY);
        Text.shadow(canvas, no, canvas.width() / 2 + 16, btnY, choiceYes ? Text.GREY : Text.YELLOW);
    }
}
