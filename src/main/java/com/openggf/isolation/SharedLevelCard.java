package com.openggf.isolation;

import com.openggf.game.GameId;
import com.openggf.game.ModKeySyntax;
import com.openggf.platform.image.PixelImage;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import static com.openggf.isolation.SessionWire.bounded;

/**
 * What a player sees of a shared level before playing it. The worker that read the file is as
 * little trusted as the file, so only plain, bounded values are accepted from it: the text is for
 * display, the cover is raw pixels.
 */
public record SharedLevelCard(String sha256, String modId, GameId game, String title, String author,
                              String description, int levels, boolean remix, PixelImage cover) {
    static final int COVER_WIDTH = 160;
    static final int COVER_HEIGHT = 112;
    static final int MAX_BYTES = 128 << 10;
    private static final int MAX_TEXT = 256;

    void write(DataOutputStream out) throws IOException {
        out.writeUTF(modId);
        out.writeByte(SessionPlan.GAMES.indexOf(game.romGame().identity()));
        out.writeUTF(title);
        out.writeUTF(author);
        out.writeUTF(description);
        out.writeShort(levels);
        out.writeBoolean(remix);
        double scale = cover == null ? 0 : Math.min(1, Math.min(COVER_WIDTH / (double) cover.getWidth(),
                COVER_HEIGHT / (double) cover.getHeight()));
        int width = cover == null ? 0 : Math.max(1, (int) (cover.getWidth() * scale));
        int height = cover == null ? 0 : Math.max(1, (int) (cover.getHeight() * scale));
        out.writeByte(width);
        out.writeByte(height);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            out.writeInt(cover.getRGB(x * cover.getWidth() / width, y * cover.getHeight() / height));
        }
    }

    /** The digest is the player's own. It names the file that the rest of the card describes. */
    static SharedLevelCard read(DataInputStream in, String sha256) throws IOException {
        String id;
        try { id = ModKeySyntax.requireManifestId(in.readUTF()); }
        catch (IllegalArgumentException invalid) { throw new IOException("Invalid level card", invalid); }
        var rom = SessionPlan.GAMES.get(bounded(in.readUnsignedByte(), 0, SessionPlan.GAMES.size() - 1));
        GameId game = switch (rom) {
            case S1 -> GameId.S1;
            case S2 -> GameId.S2;
            default -> GameId.S3K;
        };
        String title = text(in), author = text(in), description = text(in);
        if (title.isBlank()) title = id;
        int levels = bounded(in.readUnsignedShort(), 1, 256);
        boolean remix = in.readBoolean();
        int width = bounded(in.readUnsignedByte(), 0, COVER_WIDTH);
        int height = bounded(in.readUnsignedByte(), width == 0 ? 0 : 1, width == 0 ? 0 : COVER_HEIGHT);
        PixelImage cover = null;
        if (width > 0) {
            int[] pixels = new int[width * height];
            for (int i = 0; i < pixels.length; i++) pixels[i] = in.readInt() | 0xff000000;
            cover = new PixelImage(width, height, pixels);
        }
        return new SharedLevelCard(sha256, id, game, title, author, description, levels, remix, cover);
    }

    private static String text(DataInputStream in) throws IOException {
        String text = SessionLibrary.clean(in.readUTF());
        return text.codePointCount(0, text.length()) <= MAX_TEXT ? text
                : text.substring(0, text.offsetByCodePoints(0, MAX_TEXT));
    }
}
