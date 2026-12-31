package mansion;

/** Logical pixels shared by the painter, the mouse and scene taps. Only the
 * layout changes on resize. A language change cannot shrink a hit target. */
final class MenuLayout {
    record Rows(int x, int top, int pitch, int width) {
        int y(int index) { return top + pitch * index; }

        int hit(int px, int py, int count) {
            int dy = py - top + pitch / 2;
            if (Math.abs(px - x) > width / 2 || dy < 0 || dy >= count * pitch) return -1;
            return dy / pitch;
        }
    }

    final int width, middle, arrow;
    final boolean touch, compact;
    final Rows title, pause, lab, confirm, results, games;

    MenuLayout(int width, boolean touch) {
        this.width = width;
        this.touch = touch;
        middle = width / 2;
        compact = touch && width < 480;
        title = new Rows(touch ? Math.max(middle - 78, 164) : middle - 78, 116, 16, 111);
        games = new Rows(middle, 58, 24, compact ? Math.min(158, width - 122) : 170);
        pause = new Rows(middle, 60, 22, 135);
        lab = new Rows(compact ? middle : middle - 146 + 111 / 2, 148, 16, 111);
        int lane = touch ? Math.max(111, width - 210) : width;
        confirm = new Rows(middle, 137, 21, Math.min(178, lane));
        results = new Rows(middle, 128, 23, Math.min(212, lane));
        arrow = touch ? Math.min(middle - 71, 125) : 125;
    }

    int spacing() { return compact ? Math.min(50, (width - 112) / 5) : 54; }
    int shelfX(int index) { return middle + (index - 2) * spacing(); }
    int shelfHit(int x, int y, int count) {
        if (Math.abs(y - 57) < 25)
            for (int i = 0; i < count; i++) if (Math.abs(x - shelfX(i)) <= spacing() / 2) return i;
        return -1;
    }
    boolean confirmHit(int x, int y) { return Math.abs(x - middle) <= 55 && y >= 169 && y < 202; }
    boolean arrowHit(int x, int y) { return Math.abs(Math.abs(x - middle) - arrow) < 17 && y >= 31 && y < 72; }

    int doorX(int i) { return middle + (i == 0 ? -1 : 1) * (compact ? 46 : 61); }
    int doorHit(int x, int y, boolean finalDoor) {
        if (y < 33 || y >= 120) return -1;
        if (finalDoor) return Math.abs(x - middle) <= 43 ? 0 : -1;
        for (int i = 0; i < 2; i++) if (Math.abs(x - doorX(i)) <= 43) return i;
        return -1;
    }
    int cabinetW() { return compact ? Math.min(48, (width - 112) / 5) : 54; }
    int cabinetH() { return compact ? 41 : 49; }
    int cabinetX(int i) { return middle + (i % 5 - 2) * cabinetW(); }
    int cabinetY(int i) { return 31 + (i / 5) * cabinetH(); }
    int roomHit(int x, int y) {
        for (int i = 0; i < 10; i++) {
            if (Math.abs(x - cabinetX(i)) <= cabinetW() / 2 && y >= cabinetY(i)
                    && y < cabinetY(i) + cabinetH()) return i;
        }
        return -1;
    }
    int stepWidth(HideAndSeek game) { return compact ? Math.min(46, (width - 112) / game.places()) : 46; }
    int itemX(HideAndSeek game, int i) { return middle + game.position(i) * stepWidth(game) / 2; }
    int objectHit(HideAndSeek game, int x, int y) {
        if (Math.abs(y - 81) <= 30)
            for (int i = 0; i < game.places(); i++) if (Math.abs(x - itemX(game, i)) <= stepWidth(game) / 2) return i;
        return -1;
    }

    static int floor(House h) {
        int room = h.cursor == h.rooms.length ? h.lastRoom : h.cursor;
        return room < 4 ? 0 : room < 7 ? 1 : 2;
    }

    static int first(int floor) { return floor == 0 ? 0 : floor * 3 + 1; }
    static int count(int floor) { return floor == 0 ? 4 : 3; }
    // Keep all the doors in the lane above the D-pad and between the
    // upper face buttons. Crop the edges of a miniature at native scale.
    int doorWidth(int floor) {
        return compact ? Math.min(72, (width - 128) / (count(floor) + 1) / 2 * 2) : 72;
    }

    int roomX(int floor, int i) {
        int index = 2 * (i - first(floor)) + (compact ? 2 : 1) - count(floor);
        return middle + index * doorWidth(floor) / 2;
    }

    int kitchenX(int floor) { return compact ? middle - count(floor) * doorWidth(floor) / 2 : middle - 108; }
    int kitchenY() { return compact ? 39 : 114; }

    int tile(House h, int x, int y) {
        int floor = floor(h);
        int half = doorWidth(floor) / 2;
        if (x >= kitchenX(floor) - half && x < kitchenX(floor) + half
                && y >= kitchenY() && y < kitchenY() + 63) return h.rooms.length;
        if (y >= 39 && y < 102) {
            for (int i = first(floor); i < first(floor) + count(floor); i++)
                if (x >= roomX(floor, i) - half && x < roomX(floor, i) + half) return i;
        }
        return -1;
    }

    // The album is a fixed grid painted into the paper. At narrow widths
    // shrink paper, artwork and hit areas together above the D-pad.
    int bookSize(int pixels) { return compact ? pixels * 3 / 4 : pixels; }
    int pageX() { return middle - bookSize(40); }
    int pageY() { return 22 + bookSize(106); }
    int stickerX(int cell) {
        int column = cell < 4 ? cell : (cell - 4) * 3;
        return middle + bookSize(-104 + column * 64 + (column >= 2 ? 16 : 0));
    }

    int stickerY(int cell) { return 22 + bookSize(36 + cell / 4 * 55); }
}
