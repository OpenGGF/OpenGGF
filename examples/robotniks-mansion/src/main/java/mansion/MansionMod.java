package mansion;

import com.openggf.mods.code.GgfMod;
import com.openggf.mods.code.ModContext;
import java.io.IOException;

/** Read only our own, bounded PNGs inside the registration transaction. */
public final class MansionMod implements GgfMod {
    @Override public void register(ModContext context) {
        Room[] places = Room.values();
        byte[][] rooms = new byte[places.length][];
        for (Room room : places) rooms[room.ordinal()] = read(context, room.id);
        Art.Source source = new Art.Source(rooms, read(context, "guests"), read(context, "kit"),
                read(context, "manor"), read(context, "lettering"), read(context, "kitchen"), read(context, "details"),
                read(context, "album"), read(context, "props"), read(context, "company"), read(context, "cards"),
                read(context, "umbrella"));
        context.registerStartupScene(() -> new MansionScene(source));
    }

    private byte[] read(ModContext context, String id) {
        try {
            return context.modAssets().readBounded("art/" + id + ".png", 1 << 20);
        } catch (IOException failure) {
            throw new IllegalStateException("Missing mansion plate " + id, failure);
        }
    }
}
