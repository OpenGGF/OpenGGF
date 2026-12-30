package mansion;

import com.openggf.mods.scene.SceneCanvas;

/** A guest breaks out of an enamel pocket watch on the first bar of the
 * march. The case and the inscription arrive from opposite wings. */
final class CallingCard {
    private CallingCard() { }

    static void draw(SceneCanvas c, Art a, Lettering letters, Room room, int left) {
        int middle = c.width() / 2;
        int time = House.ENTRANCE - left;
        int fly = Tug.ease(middle + 172, 0, time, 22) + Tug.ease(0, middle + 172, 19 - left, 19);
        int board = middle - 160 + fly;
        int watch = middle - 99 - fly;
        int y = 107 + RoomView.wave(time, 75, 2);
        int colour = room == Room.DINING ? 0 : room == Room.MUSIC ? 1 : 2;
        for (int x = watch - 61 - 64; x >= -64; x -= 64)
            c.drawRegion(a.cards, 320, 0, 64, 104, x, y - 52, 64, 104, a.plain);
        for (int x = board + 320; x < c.width(); x += 64)
            c.drawRegion(a.cards, 320, 0, 64, 104, x, y - 52, 64, 104, a.plain);
        c.drawRegion(a.cards, 0, 0, 320, 104, board, y - 52, 320, 104, a.plain);
        c.drawRegion(a.cards, colour * 128, 104, 128, 152, watch - 64, y - 76, 128, 152, a.plain);

        // A glint runs from the crown to the name as the ribbon settles.
        int star = time - 21;
        if (star >= 0 && star < 26) {
            a.icon(c, 19, watch - 34, y - 35);
            a.icon(c, 20, board + 122 + star * 7, y - 44);
        }
        int row = room.guest(room.first).ordinal();
        int bob = RoomView.wave(time, 50, 3);
        int pose = time < 33 ? 2 : time < 45 ? 3 : time >= 97 && time < 122 ? 5 : time / 13 % 2;
        if (room == Room.MUSIC) {
            int spread = Tug.ease(0, 19, time - 19, 18);
            a.guest(c, Art.PARTNER, pose, watch + spread, y - 16 - bob, 73, a.plain);
            a.guest(c, row, pose, watch - spread, y + 16 + bob, 73, a.flip);
        } else {
            int size = Tug.ease(39, 107, time - 13, 21) - Tug.ease(0, 9, time - 34, 10);
            a.guest(c, row, pose, watch, y + bob, size, a.flip);
            if (room == Room.DINING && time < 38)
                a.guest(c, Art.LID, 0, watch, y - Tug.ease(0, 165, time - 21, 17), 106, a.plain);
        }
        if (time >= 97 && time < 122) {
            var guest = room.guest(room.first);
            boolean pair = room == Room.MUSIC;
            int dx = guest.browX * (pair ? 73 : 98) / 64;
            int dy = guest.browY * (pair ? 73 : 98) / 64;
            int sy = 640 + (time / 5 % 2 + 1) * 32;
            a.prop(c, 480, sy, 32, watch - dx - (pair ? 19 : 0), y + bob + dy + (pair ? 16 : 0), a.flip);
            if (pair) a.prop(c, 480, sy, 32, watch + 19 + dx, y - 16 - bob + dy, a.plain);
        }
        if (time > 50 && time < 72) a.icon(c, 19, watch + 33, y + 34);
        letters.entrance(c, room, board + 211, y);
    }
}
