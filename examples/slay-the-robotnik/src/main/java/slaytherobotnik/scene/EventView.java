package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import java.util.List;
import slaytherobotnik.core.EventOption;
import slaytherobotnik.core.Msg;
import slaytherobotnik.core.TextKeys;
import slaytherobotnik.run.EventRoom;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.Hotspots;
import slaytherobotnik.ui.SmallFont;

/** A "?" event: illustration, text and options. */
final class EventView implements RunScreen.RoomView {
    private final EventRoom room;
    private final Hotspots spots = new Hotspots();
    private int bannerTicks;
    private EventPicture picture;
    private boolean showing;
    private Msg lastBanner;

    EventView(EventRoom room) {
        this.room = room;
    }

    private int optionRowH(Shell shell, SceneCanvas c) {
        boolean hostText = false;
        for (EventOption o : room.options()) {
            if (!shell.font.ownFont(shell.tr(o.label())) || !shell.font.ownFont(shell.tr(o.detail()))) {
                hostText = true;
                break;
            }
        }
        return hostText ? 18 : 15;
    }

    private int optionsTop(Shell shell, SceneCanvas c, int rowH) {
        int count = room.options().size();
        int step = rowH + 2;
        int needed = count * step;
        return Math.min(150, shell.height() - 4 - needed);
    }

    private void layout(Shell shell, SceneCanvas c) {
        spots.clear();
        int rowH = optionRowH(shell, c);
        int y = optionsTop(shell, c, rowH);
        for (int i = 0; i < room.options().size(); i++) {
            EventOption o = room.options().get(i);
            spots.add("o" + i, 146, y, shell.width() - 152, rowH, o.enabled());
            y += rowH + 2;
        }
    }

    @Override
    public void update(Shell shell, RunScreen screen) {
        if (room.banner() != null) {
            bannerTicks = 120;
            shell.sfx(Sounds.SFX_SUPER_EMERALD);
        }
        if (bannerTicks > 0) {
            bannerTicks--;
        }
        if (playIllustration(shell)) {
            return;
        }
        layout(shell, null);
        String picked = spots.update(shell.in);
        if (picked != null) {
            shell.sfx(Sounds.SFX_STARPOST);
            room.choose(Integer.parseInt(picked.substring(1)));
        }
    }

    private EventPicture picture(Shell shell) {
        if (picture == null) {
            picture = EventPictures.create(shell, room.def().art());
        }
        return picture;
    }

    private boolean playIllustration(Shell shell) {
        EventPicture p = picture(shell);
        if (room.awaitingIllustration() && !showing) {
            p.show(shell, room.illustration());
            showing = true;
        }
        p.tick(shell);
        if (showing && !p.busy()) {
            showing = false;
            room.illustrationShown();
        }
        return room.awaitingIllustration();
    }

    @Override
    public void draw(Shell shell, RunScreen screen, SceneCanvas c) {
        int w = shell.width();
        LevelStages.draw(shell, c, 160);
        c.fill(0, 0, w, shell.height(), 0x70000010);
        SmallFont f = shell.font;
        String title = shell.tr(TextKeys.eventTitle(room.def().id()));
        int titleX = 146 + (w - 152) / 2;
        if (TitleWords.width(shell, c, title) <= w - 152) {
            TitleWords.heading(shell, c, title, titleX, 32);
        } else {
            String shownTitle = f.ellipsis(c, title, w - 156);
            f.drawOutlined(c, shownTitle, 150, 36, Colors.GOLD, 1);
        }
        // Illustration panel.
        Gfx.panel(c, 10, 34, 130, 150);
        c.clip(12, 36, EventPicture.WIDTH, EventPicture.HEIGHT);
        picture(shell).draw(shell, c, 12, 36, EventPicture.WIDTH, EventPicture.HEIGHT);
        c.unclip();

        int rowH = optionRowH(shell, c);
        int optTop = optionsTop(shell, c, rowH);
        int textPanelTop = 56;
        int textPanelH = Math.max(48, Math.min(90, optTop - textPanelTop - 4));
        Gfx.panel(c, 146, textPanelTop, w - 152, textPanelH);
        List<String> lines = f.wrap(c, shell.tr(room.text()), w - 164);
        c.clip(149, textPanelTop + 3, w - 158, textPanelH - 6);
        f.drawParagraph(c, lines, 152, textPanelTop + 5, Colors.TEXT);
        c.unclip();

        layout(shell, c);
        for (int i = 0; i < room.options().size(); i++) {
            EventOption o = room.options().get(i);
            Hotspots.Spot s = spots.spot("o" + i);
            TitleWords.option(shell, c, shell.tr(o.label()), shell.tr(o.detail()), s.x(), s.y(), s.w(), s.h(),
                    spots.isFocused(s.id()), o.enabled(), false);
        }
        if (room.banner() != null) {
            lastBanner = room.banner();
            room.clearBanner();
        }
        if (bannerTicks > 0 && lastBanner != null) {
            String b = shell.tr(lastBanner);
            f.drawOutlined(c, b, (w - f.width(c, b)) / 2, textPanelTop + textPanelH - f.height(c, b) - 2, Colors.GOLD, 1);
        }
    }
}
