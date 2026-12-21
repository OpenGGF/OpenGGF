package com.openggf.mods.scene.host;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneImage;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * A scene picture contains quads and pixels only. Positive handles reuse a previous
 * definition. Negative handles define an image or replace the pixels of a streaming
 * image. Zero means a solid quad. REPEAT_SOLIDS copies an unchanged run from the
 * previous picture. Both sides retire idle handles on the same picture.
 * A failed packet ends the visit, so a partially decoded table is never reused.
 */
public final class SceneFrameCodec {
    public static final int CAPACITY = 8 << 20;
    // Flappy Tails' outlined menu alone can exceed 13,000 tiny glyph runs.
    // The renderer batches them. The area, byte and live image limits still apply.
    private static final int MAX_OPS = 32 * 1024;
    private static final int MAX_IMAGES = 2048;
    private static final int MAX_PIXELS = 4 << 20;
    private static final int MIN_OP_BYTES = 48;
    private static final int REPEAT_SOLIDS = Integer.MIN_VALUE;

    private SceneFrameCodec() { }

    private static void check(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid isolated scene picture");
    }

    private abstract static class Handles {
        final SceneImage[] images = new SceneImage[MAX_IMAGES + 1];
        final long[] lastSeen = new long[MAX_IMAGES + 1];
        long frame;

        void advance() {
            frame++;
            if (frame % 30 != 0) return;
            for (int id = 1; id < images.length; id++) {
                if (images[id] != null && frame - lastSeen[id] > SceneTextureCache.IDLE_FRAMES + 1) {
                    release(id);
                    images[id] = null;
                }
            }
        }

        abstract void release(int id);
    }

    public static final class Writer extends Handles {
        private final IdentityHashMap<SceneImage, Integer> ids = new IdentityHashMap<>();
        private final long[] revisions = new long[MAX_IMAGES + 1];
        private List<SceneDrawOp> previous = List.of();

        @Override void release(int id) {
            ids.remove(images[id]);
        }

        public int write(ByteBuffer out, List<SceneDrawOp> ops) {
            advance();
            check(ops.size() <= MAX_OPS);
            out.clear();
            out.limit(Math.min(out.capacity(), CAPACITY));
            out.order(ByteOrder.LITTLE_ENDIAN);
            out.putInt(ops.size());
            // Compare from the end so a variable number of moving sprites behind
            // an outlined menu does not invalidate thousands of identical fills.
            int shift = previous.size() - ops.size();
            for (int i = 0; i < ops.size();) {
                int start = i;
                while (i < ops.size() && i + shift >= 0 && ops.get(i).image() == null
                        && ops.get(i).equals(previous.get(i + shift))) i++;
                if (i > start) {
                    out.putInt(REPEAT_SOLIDS).putInt(i - start);
                    continue;
                }
                SceneDrawOp op = ops.get(i++);
                image(out, op.image());
                out.putFloat(op.u0()).putFloat(op.v0()).putFloat(op.u1()).putFloat(op.v1());
                out.putFloat(op.x0()).putFloat(op.y0()).putFloat(op.x1()).putFloat(op.y1());
                out.putInt(op.tint()).putInt(op.flash());
                out.putInt(op.clipped() ? 1 : 0);
                if (op.clipped()) out.putInt(op.clipX()).putInt(op.clipY()).putInt(op.clipWidth()).putInt(op.clipHeight());
            }
            previous = List.copyOf(ops);
            return out.position();
        }

        private void image(ByteBuffer out, SceneImage image) {
            if (image == null) {
                out.putInt(0);
                return;
            }
            Integer id = ids.get(image);
            if (id != null && revisions[id] == image.revision()) {
                lastSeen[id] = frame;
                out.putInt(id);
                return;
            }
            if (id == null) {
                int free = 1;
                while (free <= MAX_IMAGES && images[free] != null) free++;
                check(free <= MAX_IMAGES);
                id = free;
                ids.put(image, id);
                images[id] = image;
            }
            lastSeen[id] = frame;
            revisions[id] = image.revision();
            out.putInt(-id).putInt(image.width()).putInt(image.height()).putInt(image.isStreaming() ? 1 : 0);
            check(image.width() * image.height() <= out.remaining() / Integer.BYTES);
            int[] pixels = image.pixels();
            out.asIntBuffer().put(pixels);
            out.position(out.position() + pixels.length * Integer.BYTES);
        }
    }

    public static final class Reader extends Handles {
        private ByteBuffer snapshot = ByteBuffer.allocate(0);
        private List<SceneDrawOp> previous = List.of();
        private final int[][] scratch = new int[MAX_IMAGES + 1][];
        private final int width, height;
        private int totalPixels;
        private boolean failed;

        public Reader(int width, int height) {
            check(width > 0 && width <= 4096 && height > 0 && height <= 4096);
            this.width = width;
            this.height = height;
        }

        @Override void release(int id) {
            totalPixels -= images[id].width() * images[id].height();
            scratch[id] = null;
        }

        public void replay(SceneCanvas canvas, ByteBuffer shared, int bytes) {
            // No part of an invalid picture reaches the canvas.
            ((RecordingCanvas) canvas).ops().addAll(read(shared, bytes));
        }

        public List<SceneDrawOp> read(ByteBuffer shared, int bytes) {
            check(!failed);
            failed = true;
            // Copy once. A worker can still write to its mapping after announcing completion.
            check(bytes >= 4 && bytes <= CAPACITY && bytes <= shared.capacity() && bytes % 4 == 0);
            if (snapshot.capacity() < bytes) {
                int size = Math.max(bytes, Math.max(4096, snapshot.capacity() * 2));
                snapshot = ByteBuffer.allocate(Math.min(CAPACITY, size)).order(ByteOrder.LITTLE_ENDIAN);
            }
            shared.clear();
            shared.limit(bytes);
            snapshot.clear();
            snapshot.put(shared);
            snapshot.flip();
            advance();
            int count = snapshot.getInt();
            check(count >= 0 && count <= MAX_OPS);
            var frame = new ArrayList<SceneDrawOp>(count);
            double budget = 64.0 * width * height;
            while (frame.size() < count) {
                check(snapshot.remaining() >= 8);
                int handle = snapshot.getInt();
                if (handle == REPEAT_SOLIDS) {
                    int length = snapshot.getInt();
                    int remaining = count - frame.size();
                    int start = previous.size() - remaining;
                    check(start >= 0 && length > 0 && length <= remaining);
                    for (int i = start; i < start + length; i++) {
                        SceneDrawOp op = previous.get(i);
                        check(op.image() == null);
                        budget -= area(op.x0(), op.y0(), op.x1(), op.y1());
                        check(budget >= 0);
                        frame.add(op);
                    }
                    continue;
                }
                SceneImage image = image(handle);
                check(snapshot.remaining() >= MIN_OP_BYTES - 4);
                float u0 = coord(), v0 = coord(), u1 = coord(), v1 = coord();
                float x0 = coord(), y0 = coord(), x1 = coord(), y1 = coord();
                budget -= area(x0, y0, x1, y1);
                check(budget >= 0);
                int tint = snapshot.getInt(), flash = snapshot.getInt(), clipped = snapshot.getInt();
                check(clipped == 0 || clipped == 1);
                int[] clip = null;
                if (clipped == 1) {
                    check(snapshot.remaining() >= 16);
                    clip = new int[4];
                    for (int j = 0; j < 4; j++) {
                        clip[j] = snapshot.getInt();
                        check(clip[j] >= (j < 2 ? -65536 : 0) && clip[j] <= 65536);
                    }
                }
                frame.add(new SceneDrawOp(image, u0, v0, u1, v1, x0, y0, x1, y1, tint, flash, clip));
            }
            check(!snapshot.hasRemaining());
            previous = java.util.Collections.unmodifiableList(frame);
            failed = false;
            return previous;
        }

        private double area(float x0, float y0, float x1, float y1) {
            return span(x0, x1, width) * span(y0, y1, height);
        }

        private static double span(float a, float b, int limit) {
            return Math.max(0, Math.min(limit, Math.max(a, b)) - Math.max(0, Math.min(a, b)));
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
                check(lastSeen[id] != frame && snapshot.remaining() >= 12);
                int w = snapshot.getInt(), h = snapshot.getInt(), streaming = snapshot.getInt();
                check(streaming == 0 || streaming == 1);
                check(w > 0 && w <= 4096 && h > 0 && h <= 4096 && w * h <= snapshot.remaining() / 4);
                if (images[id] == null) {
                    totalPixels += w * h;
                    check(totalPixels <= MAX_PIXELS);
                    if (streaming == 1) images[id] = SceneImage.streaming(w, h);
                    scratch[id] = new int[w * h];
                } else {
                    check(streaming == 1 && images[id].isStreaming());
                    check(images[id].width() == w && images[id].height() == h);
                }
                snapshot.asIntBuffer().get(scratch[id]);
                snapshot.position(snapshot.position() + w * h * 4);
                if (streaming == 1) {
                    images[id].update(scratch[id]);
                } else {
                    images[id] = new SceneImage(w, h, scratch[id]);
                    scratch[id] = null;
                }
            }
            check(images[id] != null);
            lastSeen[id] = frame;
            return images[id];
        }
    }
}
