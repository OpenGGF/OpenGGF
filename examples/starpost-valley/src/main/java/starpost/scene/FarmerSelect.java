package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import starpost.art.Anim;
import starpost.core.Game;
import starpost.ui.Text;

/** Choose the farmer, in the Sonic 3 &amp; Knuckles way; the other two become neighbours. */
final class FarmerSelect implements Screen {
    private int cursor;
    private final Anim wait = new Anim();

    private static String code(int i) {
        return i == 0 ? "sonic" : i == 1 ? "tails" : "knuckles";
    }

    private static String perk(Shell shell, int i) {
        return switch (i) {
            case 0 -> shell.t("farmer.perk.sonic");
            case 1 -> shell.t("farmer.perk.tails");
            default -> shell.t("farmer.perk.knuckles");
        };
    }

    @Override
    public boolean overlay() {
        return true;
    }

    @Override
    public void update(Shell shell) {
        wait.set(Anim.WAIT, 6);
        wait.tick();
        if (shell.in.rightPressed) {
            cursor = (cursor + 1) % 3;
            shell.sfx(Sfx.SWITCH);
        } else if (shell.in.leftPressed) {
            cursor = (cursor + 2) % 3;
            shell.sfx(Sfx.SWITCH);
        } else if (shell.in.back) {
            shell.pop();
        } else if (shell.in.confirm) {
            shell.beginNewGame(System.nanoTime(), code(cursor));
            shell.sfx(Sfx.STARPOST);
            shell.go(new IntroScreen());
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        int w = canvas.width();
        Text.panel(canvas, 20, 36, w - 40, 152);
        Text.centred(canvas, shell.t("farmer.choose_title"), 46, Text.YELLOW);
        for (int i = 0; i < 3; i++) {
            int cx = w / 2 + (i - 1) * 100;
            SceneSprite pose = wait.pose(shell.art.farmer(code(i)));
            SceneDraw style = i == cursor ? SceneDraw.plain() : SceneDraw.plain().withTint(0xFF808080);
            float originY = 116 - (pose.height() - pose.originY());
            if (i == 1) Anim.drawTails(canvas, shell.art.tailsTails, wait.id(), shell.ticks, cx, originY, style);
            canvas.draw(pose, cx, originY, style);
            String name = starpost.core.Msg.farmerName(shell.messages(), code(i));
            Text.shadow(canvas, name, cx - canvas.textWidth(name) / 2, 124, i == cursor ? Text.YELLOW : Text.GREY);
        }
        java.util.List<String> perkLines = Text.wrap(canvas, perk(shell, cursor), w - 60, shell.langTag());
        int pitch = Math.min(13, Text.lineHeight(canvas, perkLines));
        for (int i = 0; i < Math.min(2, perkLines.size()); i++) {
            Text.centred(canvas, perkLines.get(i), 144 + i * pitch, Text.WHITE);
        }
        Text.centred(canvas, shell.t("farmer.controls"), 172, Text.GREY);
    }
}
