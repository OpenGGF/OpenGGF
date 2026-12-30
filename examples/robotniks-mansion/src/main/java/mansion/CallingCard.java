package mansion;

import com.openggf.mods.scene.SceneCanvas;

/** A guest breaks out of an enamel pocket watch on the first bar of the
 * march. The case and the inscription arrive from opposite wings. */
final class CallingCard {
    private CallingCard() { }

    static void draw(SceneCanvas c, Art a, Lettering letters, Room room, int left, boolean compact) {
        int middle = c.width() / 2;
        int time = House.ENTRANCE - left;
        int fly = Tug.ease(middle + 172, 0, time, 22) + Tug.ease(0, middle + 172, 19 - left, 19);
        int board = compact ? middle - 211 : middle - 160 + fly;
        int watch = compact ? middle : middle - 99 - fly;
        int wave = RoomView.wave(time, 75, 2);
        int y = compact ? 161 + wave + fly : 107 + wave;
        int band = compact ? 53 - fly : y;
        int scale = compact ? 3 : 4;
        int colour = room == Room.DINING ? 0 : room == Room.MUSIC ? 1 : 2;
        // With a pad on the glass, hang the portrait below the name.
        // Both are then clear of either thumb, even with the sides swapped.
        int chain = compact ? middle - 108 : watch - 61;
        for (int x = chain - 64; x >= -64; x -= 64)
            c.drawRegion(a.cards, 320, 0, 64, 104, x, band - 52, 64, 104, a.plain);
        for (int x = board + 320; x < c.width(); x += 64)
            c.drawRegion(a.cards, 320, 0, 64, 104, x, band - 52, 64, 104, a.plain);
        if (compact) {
            c.drawRegion(a.cards, 50, 0, 20, 104, chain, band - 52, 20, 104, a.plain);
            c.drawRegion(a.cards, 123, 0, 197, 104, chain + 20, band - 52, 197, 104, a.plain);
        } else c.drawRegion(a.cards, 0, 0, 320, 104, board, band - 52, 320, 104, a.plain);
        c.drawRegion(a.cards, colour * 128, 104, 128, 152, watch - 16 * scale, y - 19 * scale,
                32 * scale, 38 * scale, a.plain);

        // A glint runs from the crown to the name as the ribbon settles.
        int star = time - 21;
        if (star >= 0 && star < 26) {
            a.icon(c, 19, watch - 34, y - 35);
            a.icon(c, 20, board + 122 + star * 7, band - 44);
        }
        int row = room.guest(room.first).ordinal();
        int bob = RoomView.wave(time, 50, 3);
        int pose = time < 33 ? 2 : time < 45 ? 3 : time >= 97 && time < 122 ? 5 : time / 13 % 2;
        boolean pair = room == Room.MUSIC;
        int portrait = (pair ? 73 : 98) * scale / 4;
        int spacing = pair ? Tug.ease(0, 19, time - 19, 18) * scale / 4 : 0;
        int offset = pair ? 4 * scale + bob : bob;
        if (pair) {
            a.guest(c, Art.PARTNER, pose, watch + spacing, y - offset, portrait, a.plain);
            a.guest(c, row, pose, watch - spacing, y + offset, portrait, a.flip);
        } else {
            int size = Tug.ease(39, 107, time - 13, 21) - Tug.ease(0, 9, time - 34, 10);
            a.guest(c, row, pose, watch, y + bob, size * scale / 4, a.flip);
            if (room == Room.DINING && time < 38) {
                if (compact) c.clip(0, 105, c.width(), 119);
                a.guest(c, Art.LID, 0, watch, y - Tug.ease(0, 165, time - 21, 17), 106 * scale / 4, a.plain);
                if (compact) c.unclip();
            }
        }
        if (time >= 97 && time < 122) {
            var guest = room.guest(room.first);
            int dx = guest.browX * portrait / 64;
            int dy = guest.browY * portrait / 64;
            int sy = 640 + (time / 5 % 2 + 1) * 32;
            a.prop(c, 480, sy, 32, watch - dx - spacing, y + offset + dy, a.flip);
            if (pair) a.prop(c, 480, sy, 32, watch + spacing + dx, y - offset + dy, a.plain);
        }
        if (time > 50 && time < 72) a.icon(c, 19, watch + 33, y + 34);
        letters.entrance(c, room, board + 211, band);
    }
}
