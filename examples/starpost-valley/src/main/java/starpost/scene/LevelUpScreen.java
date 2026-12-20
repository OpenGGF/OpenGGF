package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import java.util.List;
import java.util.function.Supplier;
import starpost.core.Skills;
import starpost.ui.Text;

/**
 * A skill's new level, announced at night: levels 5 and 10 ask the farmer to choose one of two
 * professions. Several level-ups are shown one after another, then the next screen.
 */
final class LevelUpScreen implements Screen {
    private final int skill;
    private final int level;
    private final Supplier<Screen> next;
    private int choice;
    private long opened;

    private LevelUpScreen(int skill, int level, Supplier<Screen> next) {
        this.skill = skill;
        this.level = level;
        this.next = next;
    }

    /** The pending level-ups as a chain of screens ending in {@code last}. */
    static Screen chain(Shell shell, Supplier<Screen> last) {
        Skills skills = shell.game.section(Skills.class);
        if (skills == null) {
            return last.get();
        }
        List<int[]> pending = skills.pendingLevels();
        Supplier<Screen> tail = last;
        for (int i = pending.size() - 1; i >= 0; i--) {
            int[] p = pending.get(i);
            Supplier<Screen> after = tail;
            tail = () -> new LevelUpScreen(p[0], p[1], after);
        }
        return tail.get();
    }

    private boolean choosing() {
        return level == 5 || level == 10;
    }

    @Override
    public void enter(Shell shell) {
        opened = shell.ticks;
        shell.sfx(Sfx.PERFECT);
    }

    @Override
    public void update(Shell shell) {
        Skills skills = shell.game.section(Skills.class);
        if (choosing() && (shell.in.leftPressed || shell.in.rightPressed || shell.in.upPressed || shell.in.downPressed)) {
            choice = 1 - choice;
            shell.sfx(Sfx.SWITCH);
        }
        if (shell.ticks - opened > 30 && shell.in.confirm) {
            String chosen = choosing() ? skills.choices(skill, level)[choice] : null;
            skills.announce(skill, level, chosen);
            shell.goNow(next.get());
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        int w = canvas.width();
        var m = shell.messages();
        canvas.fill(0, 0, w, canvas.height(), 0xFF000018);
        shell.art.cardFont.centred(canvas, starpost.core.Msg.skill(m, skill), 40, SceneDraw.plain());
        Text.centred(canvas, shell.t("levelup.level", java.util.Map.of("level", level)), 72, Text.YELLOW);
        if (!choosing()) {
            Text.centred(canvas, shell.t("levelup.hang"), 110, Text.WHITE);
            Text.centred(canvas, shell.t("levelup.confirm"), 180, Text.GREY);
            return;
        }
        Skills skills = shell.game.section(Skills.class);
        String[] options = skills.choices(skill, level);
        Text.centred(canvas, shell.t("levelup.choose"), 96, Text.WHITE);
        String[] descs = {starpost.core.Msg.professionDesc(m, options[0]), starpost.core.Msg.professionDesc(m, options[1])};
        boolean compact = Text.isAscii(descs[0]) && Text.isAscii(descs[1]);
        for (int i = 0; i < 2; i++) {
            int x = w / 2 - 170 + i * 175, y = 114;
            Text.panel(canvas, x, y, 165, 64);
            if (i == choice) {
                canvas.fill(x + 2, y + 2, 161, 60, 0x40FFDB00);
            }
            String name = Text.fit(canvas, starpost.core.Msg.professionName(m, options[i]), 154);
            Text.shadow(canvas, name, x + 82 - canvas.textWidth(name) / 2, y + 8, i == choice ? Text.YELLOW : Text.WHITE);
            List<String> lines = Text.wrap(canvas, descs[i], 150, shell.langTag());
            int pitch = compact ? 10 : Math.min(14, Text.lineHeight(canvas, lines));
            for (int l = 0; l < Math.min(3, lines.size()); l++) {
                if (compact) {
                    com.openggf.mods.ui.CompactFont.shadowed(canvas, lines.get(l), x + 8, y + 24 + l * pitch, 1,
                            0xFFDBDBDB, 0xFF000000);
                } else {
                    Text.shadow(canvas, lines.get(l), x + 8, y + 23 + l * pitch, Text.GREY);
                }
            }
        }
    }
}
