package com.openggf.android;

import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.host.SceneDrawOp;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * One synchronous producer, one frame in flight. Positive handles reuse pixels. A negative
 * handle carries a definition or a complete update, and zero is a solid quad. No paths,
 * Java objects, GL handles or guest pointers cross the boundary.
 */
final class FrameWire {
    static final int CAPACITY = 1024 * 1024;
    // A frame can span multiple renderer batches. Flappy's ROM-free course exceeds 2,800.
    private static final int MAX_OPS = 4096;
    private static final int MAX_IMAGES = 128;
    private static final int MAX_PIXELS = 256 * 1024;

    private static void check(boolean ok) {
        if (!ok) throw new IllegalArgumentException("Invalid scene frame");
    }

    static final class Writer {
        private final IdentityHashMap<SceneImage, Integer> ids = new IdentityHashMap<>();
        private final long[] revisions = new long[MAX_IMAGES + 1];

        int write(ByteBuffer out, List<SceneDrawOp> ops) {
            if (ops.isEmpty() || ops.size() > MAX_OPS) {
                throw new IllegalArgumentException("Unexpected draw count " + ops.size());
            }
            out.clear();
            out.order(ByteOrder.LITTLE_ENDIAN);
            out.putInt(ops.size());
            for (SceneDrawOp op : ops) {
                image(out, op.image());
                out.putFloat(op.u0()).putFloat(op.v0()).putFloat(op.u1()).putFloat(op.v1());
                out.putFloat(op.x0()).putFloat(op.y0()).putFloat(op.x1()).putFloat(op.y1());
                out.putInt(op.tint()).putInt(op.flash());
                int[] clip = op.clip();
                out.putInt(clip == null ? 0 : 1);
                if (clip != null) for (int v : clip) out.putInt(v);
            }
            return out.position();
        }

        private void image(ByteBuffer out, SceneImage image) {
            if (image == null) {
                out.putInt(0);
                return;
            }
            Integer id = ids.get(image);
            if (id != null && revisions[id] == image.revision()) {
                out.putInt(id);
                return;
            }
            if (id == null) {
                id = ids.size() + 1;
                check(id <= MAX_IMAGES);
                ids.put(image, id);
            }
            revisions[id] = image.revision();
            out.putInt(-id).putInt(image.width()).putInt(image.height());
            // Only immutable images are eligible for the renderer's texture atlas.
            out.putInt(image.isStreaming() ? 1 : 0);
            int[] pixels = image.pixels();
            out.asIntBuffer().put(pixels);
            out.position(out.position() + pixels.length * 4);
        }
    }

    static final class Reader {
        private final ByteBuffer snapshot = ByteBuffer.allocate(CAPACITY).order(ByteOrder.LITTLE_ENDIAN);
        private final SceneImage[] images = new SceneImage[MAX_IMAGES + 1];
        private final int[][] pixels = new int[MAX_IMAGES + 1][];
        private int totalPixels;

        List<SceneDrawOp> read(ByteBuffer shared, int bytes) {
            // Never validate then re-read memory writable by the other process.
            check(bytes >= 4 && bytes <= CAPACITY && bytes <= shared.capacity() && bytes % 4 == 0);
            shared.clear();
            shared.limit(bytes);
            snapshot.clear();
            snapshot.put(shared);
            snapshot.flip();
            int count = snapshot.getInt();
            check(count > 0 && count <= MAX_OPS);
            var frame = new ArrayList<SceneDrawOp>(count);
            for (int i = 0; i < count; i++) {
                SceneImage image = image(snapshot.getInt());
                float u0 = coord(), v0 = coord(), u1 = coord(), v1 = coord();
                float x0 = coord(), y0 = coord(), x1 = coord(), y1 = coord();
                int tint = snapshot.getInt(), flash = snapshot.getInt(), clipped = snapshot.getInt();
                check(clipped == 0 || clipped == 1);
                int[] clip = null;
                if (clipped == 1) {
                    clip = new int[4];
                    for (int j = 0; j < 4; j++) {
                        clip[j] = snapshot.getInt();
                        check(clip[j] >= (j < 2 ? -65536 : 0) && clip[j] <= 65536);
                    }
                }
                frame.add(new SceneDrawOp(image, u0, v0, u1, v1, x0, y0, x1, y1, tint, flash, clip));
            }
            check(!snapshot.hasRemaining());
            return frame;
        }

        private float coord() {
            float value = snapshot.getFloat();
            check(Math.abs(value) <= 65536);
            return value;
        }

        private SceneImage image(int handle) {
            if (handle == 0) return null;
            check(handle >= -MAX_IMAGES && handle <= MAX_IMAGES);
            int id = Math.abs(handle);
            if (handle < 0) {
                int w = snapshot.getInt(), h = snapshot.getInt(), streaming = snapshot.getInt();
                check(streaming == 0 || streaming == 1);
                check(w > 0 && w <= 2048 && h > 0 && h <= 2048 && w * h <= snapshot.remaining() / 4);
                if (images[id] == null) {
                    totalPixels += w * h;
                    check(totalPixels <= MAX_PIXELS);
                    if (streaming == 1) images[id] = SceneImage.streaming(w, h);
                    pixels[id] = new int[w * h];
                } else {
                    check(streaming == 1 && images[id].isStreaming());
                    check(images[id].width() == w && images[id].height() == h);
                }
                snapshot.asIntBuffer().get(pixels[id]);
                snapshot.position(snapshot.position() + w * h * 4);
                if (streaming == 1) {
                    images[id].update(pixels[id]);
                } else {
                    images[id] = new SceneImage(w, h, pixels[id]);
                    pixels[id] = null;
                }
            }
            check(images[id] != null);
            return images[id];
        }
    }
}
