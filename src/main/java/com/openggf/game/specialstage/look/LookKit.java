package com.openggf.game.specialstage.look;

import com.openggf.graphics.ShaderLoader;
import com.openggf.platform.gl.GlAside;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.openggf.platform.gl.GL.*;

/**
 * The GL plumbing every look needs, so a look is mostly its own shaders and shapes: programs,
 * meshes, an anti-aliased canvas and the ROM's sprites in one draw call.
 *
 * <p>Shader files live under {@code resources/shaders/special-stage-looks/}. They have no
 * {@code #version} line, and {@code #include "halfpipe/track.glsl"} pastes another file in. On a phone they
 * find {@code PHONE} defined.</p>
 */
public final class LookKit {
    private static final String ROOT = "shaders/special-stage-looks/";
    public static final double NEAR = 0.05, FAR = 120;
    private static final int GL_MAX_SAMPLES = 0x8D57, GL_STREAM_DRAW = 0x88E0, GL_DEPTH_COMPONENT24 = 0x81A6;
    /** From this many lines on, a phone's pixels are too small for anyone to tell a rough edge from a smooth one. */
    public static final int FINE = 900;

    private LookKit() { }

    /**
     * How many samples to a pixel smooth the edges of solid shapes. Every GPU this must run on has 4. A phone keeps them in
     * its ordinary memory, and taking them there and back costs about a quarter of a picture's time. That time is better
     * spent on more lines, unless thin shapes would fall to pieces.
     */
    public static int samples(boolean thin) {
        return isEmbedded() && !thin ? 1 : 4;
    }

    /** Something on the graphics card that has to be deleted. */
    public interface Resource extends AutoCloseable {
        @Override void close();
    }

    /** Deletes everything that it was given to keep. */
    public static class Keeper implements Resource {
        private final List<Resource> kept = new ArrayList<>();

        public final <R extends Resource> R keep(R resource) {
            kept.add(resource);
            return resource;
        }

        @Override public void close() {
            kept.forEach(Resource::close);
            kept.clear();
        }
    }

    /** A linked vertex and fragment shader. */
    public static final class Program implements Resource {
        private final int id;
        private final Map<String, Integer> locations = new HashMap<>();

        /** Paths are below {@code special-stage-looks/}, such as {@code "halfpipe/plain-pipe.vert"}. Both shaders see the given names as defined. */
        public Program(String vertex, String fragment, String... defined) throws IOException {
            int vertexShader = compile(vertex, GL_VERTEX_SHADER, defined), fragmentShader = compile(fragment, GL_FRAGMENT_SHADER, defined);
            id = glCreateProgram();
            glAttachShader(id, vertexShader);
            glAttachShader(id, fragmentShader);
            glLinkProgram(id);
            glDeleteShader(vertexShader);
            glDeleteShader(fragmentShader);
            if (glGetProgrami(id, GL_LINK_STATUS) == 0) {
                String log = glGetProgramInfoLog(id);
                glDeleteProgram(id);
                throw new IOException(vertex + " + " + fragment + ": " + log);
            }
        }

        private static int compile(String path, int type, String... defined) throws IOException {
            StringBuilder defines = new StringBuilder(isEmbedded() ? "#define PHONE\n" : "");
            for (String each : defined) defines.append("#define ").append(each).append('\n');
            int shader = glCreateShader(type);
            glShaderSource(shader, ShaderLoader.versionHeader() + defines + source(path, new HashSet<>()));
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) {
                String log = glGetShaderInfoLog(shader);
                glDeleteShader(shader);
                throw new IOException(path + ": " + log);
            }
            return shader;
        }

        private static String source(String path, Set<String> seen) throws IOException {
            if (!seen.add(path)) return "";
            String text;
            try (InputStream in = LookKit.class.getClassLoader().getResourceAsStream(ROOT + path)) {
                if (in == null) throw new IOException("No shader " + ROOT + path);
                text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            StringBuilder out = new StringBuilder();
            for (String line : text.split("\n", -1)) {
                String include = line.strip();
                if (include.startsWith("#include \"")) {
                    out.append(source(include.substring(10, include.lastIndexOf('"')), seen));
                } else {
                    out.append(line);
                }
                out.append('\n');
            }
            return out.toString();
        }

        /** Make this the current program. The setters below need it to be current. */
        public Program use() {
            glUseProgram(id);
            return this;
        }

        private int at(String name) {
            return locations.computeIfAbsent(name, n -> glGetUniformLocation(id, n));
        }

        /** Whether the shaders use a uniform of this name. */
        public boolean has(String name) {
            return at(name) >= 0;
        }

        public Program set(String name, int x) {
            glUniform1i(at(name), x);
            return this;
        }

        public Program set(String name, float x) {
            glUniform1f(at(name), x);
            return this;
        }

        public Program set(String name, float x, float y) {
            glUniform2f(at(name), x, y);
            return this;
        }

        public Program set(String name, float x, float y, float z) {
            glUniform3f(at(name), x, y, z);
            return this;
        }

        public Program set(String name, float x, float y, float z, float w) {
            glUniform4f(at(name), x, y, z, w);
            return this;
        }

        /** A place or a direction. */
        public Program vector(String name, double[] v) {
            return set(name, (float) v[0], (float) v[1], (float) v[2]);
        }

        /** A {@code uniform float name[n]}. */
        public Program array(String name, float[] values) {
            glUniform1fv(at(name), values);
            return this;
        }

        /** Column-major. */
        public Program matrix(String name, float[] m) {
            glUniformMatrix4fv(at(name), false, m);
            return this;
        }

        public Program texture(String name, int unit, int texture) {
            glActiveTexture(GL_TEXTURE0 + unit);
            glBindTexture(GL_TEXTURE_2D, texture);
            glUniform1i(at(name), unit);
            return this;
        }

        /** One of the 64 ROM colours, without its fade. */
        public Program colour(String name, LookFrame frame, int entry) {
            float[] p = frame.plainPalette;
            return set(name, p[entry * 3], p[entry * 3 + 1], p[entry * 3 + 2]);
        }

        /** One of the colours that are on the screen now. */
        public Program live(String name, LookFrame frame, int entry) {
            float[] p = frame.palette;
            return set(name, p[entry * 3], p[entry * 3 + 1], p[entry * 3 + 2]);
        }

        /** For shaders that include {@code common/fade.glsl}. */
        public Program fade(LookFrame frame) {
            return set("uFade", frame.fade.ordinal(), frame.fadeProgress * 3);
        }

        @Override public void close() {
            glDeleteProgram(id);
        }
    }

    /**
     * Vertices made of floats, at attribute locations 0, 1, 2 and so on, and optionally a second
     * set that steps once per instance and takes the locations after them.
     */
    public static final class Mesh implements Resource {
        private final int[] sizes, instanceSizes;
        private final int stride, instanceStride;
        private final int vertexBuffer, instanceBuffer;
        private final Inputs inputs = new Inputs();
        private FloatBuffer scratch = floats(4096);
        private int vertices, instances;

        public Mesh(int... sizes) {
            this(sizes, new int[0]);
        }

        public Mesh(int[] sizes, int[] instanceSizes) {
            this.sizes = sizes;
            this.instanceSizes = instanceSizes;
            stride = Arrays.stream(sizes).sum();
            instanceStride = Arrays.stream(instanceSizes).sum();
            vertexBuffer = stride == 0 ? 0 : glGenBuffers();
            instanceBuffer = instanceStride == 0 ? 0 : glGenBuffers();
        }

        private void bind() {
            if (inputs.use()) inputs.from(vertexBuffer, sizes, 0, 0).from(instanceBuffer, instanceSizes, sizes.length, 1);
        }

        /** For geometry that stays the same. */
        public Mesh vertices(float[] data) {
            return vertices(data, data.length, false);
        }

        /** {@code changing} hints that new vertices come every frame. */
        public Mesh vertices(float[] data, int count, boolean changing) {
            vertices = count / stride;
            upload(vertexBuffer, data, count, changing);
            return this;
        }

        public Mesh instances(float[] data, int count) {
            instances = count / instanceStride;
            upload(instanceBuffer, data, count, true);
            return this;
        }

        /**
         * A buffer that changes every frame keeps its size. Given a new size each time, a driver now and then has
         * to ask the system for memory, and that can hold a picture up.
         */
        private void upload(int buffer, float[] data, int count, boolean changing) {
            if (count == 0) return;
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            if (!changing) {
                glBufferData(GL_ARRAY_BUFFER, floats(count).put(data, 0, count).flip(), GL_STATIC_DRAW);
                return;
            }
            if (scratch.capacity() < count) scratch = floats(Math.max(count, scratch.capacity() * 2));
            scratch.clear().put(data, 0, count).flip();
            glBufferData(GL_ARRAY_BUFFER, scratch.capacity() * 4L, GL_STREAM_DRAW);
            glBufferSubData(GL_ARRAY_BUFFER, 0, scratch);
        }

        public void draw(int mode) {
            draw(mode, 0, vertices);
        }

        public void draw(int mode, int first, int count) {
            if (count <= 0) return;
            bind();
            glDrawArrays(mode, first, count);
        }

        /** Every instance of the whole mesh. */
        public void drawInstances(int mode) {
            drawInstances(mode, vertices);
        }

        public void drawInstances(int mode, int verticesEach) {
            if (instances == 0) return;
            bind();
            glDrawArraysInstanced(mode, 0, verticesEach, instances);
        }

        @Override public void close() {
            inputs.close();
            if (vertexBuffer != 0) glDeleteBuffers(vertexBuffer);
            if (instanceBuffer != 0) glDeleteBuffers(instanceBuffer);
        }
    }

    /**
     * A vertex array: where a shader's inputs come from. It works only in the context that made it, and so for one
     * thread. Another thread that draws gets a new one, and the old one goes with its context.
     */
    public static final class Inputs implements Resource {
        private Thread maker;
        private int array;

        /** Makes it current. Returns whether it is a new one that knows no inputs yet. */
        public boolean use() {
            boolean fresh = maker != Thread.currentThread();
            if (fresh) {
                maker = Thread.currentThread();
                array = glGenVertexArrays();
            }
            glBindVertexArray(array);
            return fresh;
        }

        /** The buffer has {@code sizes} floats for each of the inputs from number {@code first} on. */
        public Inputs from(int buffer, int[] sizes, int first, int divisor) {
            if (sizes.length == 0) return this;
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            int stride = Arrays.stream(sizes).sum() * 4;
            long offset = 0;
            for (int i = 0; i < sizes.length; i++) {
                glEnableVertexAttribArray(first + i);
                glVertexAttribPointer(first + i, sizes[i], GL_FLOAT, false, stride, offset);
                if (divisor != 0) glVertexAttribDivisor(first + i, divisor);
                offset += sizes[i] * 4L;
            }
            return this;
        }

        @Override public void close() {
            if (maker == Thread.currentThread()) glDeleteVertexArrays(array);
        }
    }

    /** An off-screen picture. It can have smooth edges, and a depth buffer. */
    public static final class Canvas implements Resource {
        private static final int[] COLOUR = {GL_COLOR_ATTACHMENT0}, DEPTH = {GL_DEPTH_ATTACHMENT}, ALL = {GL_COLOR_ATTACHMENT0, GL_DEPTH_ATTACHMENT};
        private final boolean solid;
        private int width, height, samples;
        private int drawBuffer, colourBuffer, depthBuffer, pictureBuffer, picture;

        /** @param solid whether what is drawn here hides what is behind it */
        public Canvas(boolean solid) {
            this.solid = solid;
        }

        /** Draw here from now on. The contents are undefined until you clear or cover them. */
        public Canvas begin(int newWidth, int newHeight) {
            return begin(newWidth, newHeight, 1);
        }

        /** @param newSamples for every pixel, or as many as there can be. {@link LookKit#samples} knows a good number */
        public Canvas begin(int newWidth, int newHeight, int newSamples) {
            if (newWidth != width || newHeight != height || newSamples != samples) {
                close();
                width = newWidth;
                height = newHeight;
                samples = newSamples;
                picture = glGenTextures();
                glActiveTexture(GL_TEXTURE0);
                glBindTexture(GL_TEXTURE_2D, picture);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
                filter(GL_LINEAR, GL_CLAMP_TO_EDGE);
                pictureBuffer = glGenFramebuffers();
                glBindFramebuffer(GL_FRAMEBUFFER, pictureBuffer);
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, picture, 0);
                drawBuffer = pictureBuffer;
                if (samples > 1) {
                    check();
                    drawBuffer = glGenFramebuffers();
                    glBindFramebuffer(GL_FRAMEBUFFER, drawBuffer);
                    colourBuffer = storage(GL_RGBA8);
                    glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, colourBuffer);
                }
                if (solid) {
                    depthBuffer = storage(GL_DEPTH_COMPONENT24);
                    glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depthBuffer);
                }
                check();
            }
            resume();
            glInvalidateFramebuffer(GL_FRAMEBUFFER, solid ? ALL : COLOUR);
            return this;
        }

        private void check() {
            int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
            if (status == GL_FRAMEBUFFER_COMPLETE) return;
            String what = "Canvas of " + width + "x" + height + " status " + status;
            close();
            throw new IllegalStateException(what);
        }

        /** Draw over what is in it. */
        public void resume() {
            glBindFramebuffer(GL_FRAMEBUFFER, drawBuffer);
            glViewport(0, 0, width, height);
        }

        private int storage(int format) {
            int buffer = glGenRenderbuffers();
            glBindRenderbuffer(GL_RENDERBUFFER, buffer);
            if (samples > 1) glRenderbufferStorageMultisample(GL_RENDERBUFFER, Math.min(samples, glGetInteger(GL_MAX_SAMPLES)), format, width, height);
            else glRenderbufferStorage(GL_RENDERBUFFER, format, width, height);
            return buffer;
        }

        public boolean is(int thisWide, int thisHigh) {
            return width == thisWide && height == thisHigh;
        }

        /** Put the finished picture on the screen, which has as many pixels. */
        public void show(LookTarget target) {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, pictureBuffer);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target.framebuffer);
            glBlitFramebuffer(0, 0, width, height, target.x, target.y, target.x + width, target.y + height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
        }

        /** Smooth the edges and return the finished picture as a texture. */
        public int finish() {
            glBindFramebuffer(GL_FRAMEBUFFER, drawBuffer);
            if (solid) glInvalidateFramebuffer(GL_FRAMEBUFFER, DEPTH);
            if (samples > 1) {
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, pictureBuffer);
                glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
                glInvalidateFramebuffer(GL_READ_FRAMEBUFFER, COLOUR);
            }
            return picture;
        }

        @Override public void close() {
            if (picture == 0) return;
            if (drawBuffer != pictureBuffer) glDeleteFramebuffers(drawBuffer);
            glDeleteFramebuffers(pictureBuffer);
            glDeleteTextures(picture);
            if (colourBuffer != 0) glDeleteRenderbuffers(colourBuffer);
            if (depthBuffer != 0) glDeleteRenderbuffers(depthBuffer);
            picture = colourBuffer = depthBuffer = 0;
            width = height = samples = 0;
        }
    }

    /** Covers the current viewport with one shader. Pair with {@code common/fullscreen.vert}. */
    public static final class Screen implements Resource {
        private final Inputs none = new Inputs();

        public void draw() {
            none.use();
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        }

        @Override public void close() {
            none.close();
        }
    }

    /** Go back to drawing on the target. */
    public static void begin(LookTarget target) {
        glBindFramebuffer(GL_FRAMEBUFFER, target.framebuffer);
        glViewport(target.x, target.y, target.width, target.height);
    }

    /**
     * Draws the ROM's pictures, any number of them in one draw call, crisp at any size. They go
     * through the current palette, so they fade and cycle with the stage.
     */
    public static final class Sprites implements Resource {
        private static final int ATLAS = 1024, FLOATS = 20;
        private final boolean raw;
        private final Program program;
        private final Mesh quads = new Mesh(new int[0], new int[] {4, 4, 4, 4, 4});
        private final int atlas = glGenTextures(), palette = glGenTextures();
        private final Map<Integer, int[]> placed = new HashMap<>();
        private final ByteBuffer colours = ByteBuffer.allocateDirect(LookFrame.PALETTE_COLOURS * 4);
        /** The atlas as it should be, and which of its lines the graphics card has yet to get. */
        private final ByteBuffer pixels = ByteBuffer.allocateDirect(ATLAS * ATLAS);
        private int newFrom = ATLAS, newTo;
        private int shelfX, shelfY, shelfHeight;
        private float[] queue = new float[64 * FLOATS];
        private int queued;
        private LookFrame frame;
        private LookTarget target;

        /**
         * @param halfpipe the half-pipe has the ROM's special highlight and shadow entries, and fades its picture as one.
         *                 Other stages use the colours that are on the screen now
         */
        public Sprites(boolean halfpipe) throws IOException {
            raw = !halfpipe;
            program = new Program("common/sprite.vert", "common/sprite.frag", raw ? new String[] {"RAW_COLOURS"} : new String[0]);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, palette);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, LookFrame.PALETTE_COLOURS, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE,
                    (ByteBuffer) null);
            filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
            glBindTexture(GL_TEXTURE_2D, atlas);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, ATLAS, ATLAS, 0, GL_RED, GL_UNSIGNED_BYTE, (ByteBuffer) null);
            filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
        }

        /** The same 256 colours for a background or the floor, after begin. */
        public int palette() { return palette; }

        /** Start a batch. */
        public void begin(LookFrame newFrame, LookTarget newTarget) {
            frame = newFrame;
            target = newTarget;
            queued = 0;
            colours.clear();
            for (int i = 0; i < LookFrame.PALETTE_COLOURS; i++) {
                float[] from = raw || i >= 64 ? frame.palette : frame.plainPalette;
                for (int c = 0; c < 3; c++) colours.put((byte) Math.round(from[i * 3 + c] * 255));
                colours.put((byte) 255);
            }
            colours.flip();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, palette);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, LookFrame.PALETTE_COLOURS, 1, GL_RGBA, GL_UNSIGNED_BYTE, colours);
        }

        /** Exactly where the ROM puts it, as wide as a TV showed it. */
        public void original(LookSprite sprite) {
            add(sprite.image, target.screenX(sprite.x), sprite.y, 1, 0, -1, 1, 1, 1, 1);
        }

        /**
         * Queue one picture. {@code x} and {@code y} place its origin in 224-high screen pixels from
         * the top left, {@code size} 1 is the ROM's size, {@code degrees} turns it clockwise, and
         * {@code depth} comes from {@link #depthAt} (−1 is in front of everything).
         */
        public void add(LookImage image, float x, float y, float size, float degrees, float depth,
                        float red, float green, float blue, float alpha) {
            add(image, x, y, size, size, degrees, depth, red, green, blue, alpha, 0, 0, 0, 0);
        }

        /**
         * Queue one tile of a larger drawing that stands still, with its top left corner at {@code left + x} and {@code y}.
         * Its edges lie on whole pixels of the screen, so that nothing shines through where it meets the next one.
         */
        public void tile(LookImage image, float left, float x, float y) {
            float across = target.width / target.logicalWidth, down = target.height / 224f;
            int first = Math.round((left + x) * across), last = Math.round((left + (x + image.width)) * across);
            int top = Math.round(y * down), bottom = Math.round((y + image.height) * down);
            add(image, first / across, top / down, (last - first) / across / image.width / target.pixelAspect,
                    (bottom - top) / down / image.height, 0, -1, 1, 1, 1, 1, 0, 0, 0, 0);
        }

        /** As above with separate width and height, and a colour mixed in by {@code glow} 0..1. */
        public void add(LookImage image, float x, float y, float wide, float high, float degrees, float depth,
                        float red, float green, float blue, float alpha,
                        float glowRed, float glowGreen, float glowBlue, float glow) {
            if (image == null || target == null) return;
            int[] rect = place(image);
            float a = (float) Math.toRadians(degrees), c = (float) Math.cos(a), s = (float) Math.sin(a);
            float w = wide * target.pixelAspect, toX = 2 / target.logicalWidth, toY = 2 / 224f;
            float dx = (image.width / 2f - image.originX) * w, dy = (image.height / 2f - image.originY) * high;
            float cx = x + dx * c - dy * s, cy = y + dx * s + dy * c;
            float hw = image.width / 2f * w, hh = image.height / 2f * high;
            if (queued + FLOATS > queue.length) queue = Arrays.copyOf(queue, queue.length * 2);
            float[] q = queue;
            int i = queued;
            q[i++] = cx * toX - 1;
            q[i++] = 1 - cy * toY;
            q[i++] = depth;
            q[i++] = 0;
            q[i++] = hw * c * toX;
            q[i++] = -hw * s * toY;
            q[i++] = -hh * s * toX;
            q[i++] = -hh * c * toY;
            q[i++] = rect[0];
            q[i++] = rect[1];
            q[i++] = image.width;
            q[i++] = image.height;
            q[i++] = red;
            q[i++] = green;
            q[i++] = blue;
            q[i++] = alpha;
            q[i++] = glowRed;
            q[i++] = glowGreen;
            q[i++] = glowBlue;
            q[i++] = glow;
            queued = i;
        }

        /** Draw the batch, first added furthest back. Turns blending on. */
        public void flush() {
            if (queued == 0) return;
            upload();
            bind();
            if (!raw) program.fade(frame);
            quads.instances(queue, queued).drawInstances(GL_TRIANGLE_STRIP, 4);
            queued = 0;
        }

        /** One that has no size. See {@link StageLook#rehearse}. */
        public void rehearse() {
            bind();
            quads.instances(new float[FLOATS], FLOATS).drawInstances(GL_TRIANGLE_STRIP, 4);
        }

        private void bind() {
            glEnable(GL_BLEND);
            glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            program.use().texture("uAtlas", 0, atlas).texture("uPalette", 1, palette);
        }

        private int[] place(LookImage image) {
            int[] rect = placed.get(image.id);
            if (rect != null) return rect;
            if (shelfX + image.width > ATLAS) {
                shelfX = 0;
                shelfY += shelfHeight;
                shelfHeight = 0;
            }
            if (shelfY + image.height > ATLAS) {
                flush();
                placed.clear();
                shelfX = shelfY = shelfHeight = 0;
            }
            rect = new int[] {shelfX, shelfY};
            shelfX += image.width;
            shelfHeight = Math.max(shelfHeight, image.height);
            placed.put(image.id, rect);
            for (int y = 0; y < image.height; y++) {
                pixels.clear().position((rect[1] + y) * ATLAS + rect[0]);
                pixels.put(image.pixels, y * image.width, image.width);
            }
            newFrom = Math.min(newFrom, rect[1]);
            newTo = Math.max(newTo, rect[1] + image.height);
            return rect;
        }

        /** All that is new goes in one piece. A display's first picture needs forty, and one by one they held it up for 100 ms. */
        private void upload() {
            if (newTo == 0) return;
            pixels.clear().position(newFrom * ATLAS);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, atlas);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, newFrom, ATLAS, newTo - newFrom, GL_RED, GL_UNSIGNED_BYTE, pixels);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
            newFrom = ATLAS;
            newTo = 0;
        }

        @Override public void close() {
            program.close();
            quads.close();
            glDeleteTextures(atlas);
            glDeleteTextures(palette);
        }
    }

    /** Depth-buffer value for something this far ahead of the camera, in world units. */
    public static float depthAt(double distance) {
        return (float) ((FAR + NEAR - 2 * FAR * NEAR / distance) / (FAR - NEAR));
    }

    /** A texture of palette entries for {@code texelFetch}, one byte each. */
    public static int entries(LookImage image) {
        int texture = glGenTextures();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        ByteBuffer bytes = ByteBuffer.allocateDirect(image.pixels.length).put(image.pixels).flip();
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, image.width, image.height, 0, GL_RED, GL_UNSIGNED_BYTE, bytes);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        filter(GL_NEAREST, GL_REPEAT);
        return texture;
    }

    /** Filter and edge rule for the bound texture. */
    public static void filter(int filter, int wrap) {
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, wrap);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, wrap);
    }

    /**
     * Between the parts of long work. On a thread beside the game's own it waits until the graphics card is done with this
     * part, so that the game's next picture waits for no more than one of them.
     */
    public static void giveWay() {
        if (GlAside.here()) glFinish();
        else glFlush();
    }

    /** Smaller copies of the bound texture, for where it is seen from far away. */
    public static void mipmaps() {
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glGenerateMipmap(GL_TEXTURE_2D);
    }

    /** {@code a} times {@code b}, column-major. */
    public static void multiply(float[] a, float[] b, float[] out) {
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                float sum = 0;
                for (int k = 0; k < 4; k++) sum += a[k * 4 + r] * b[c * 4 + k];
                out[c * 4 + r] = sum;
            }
        }
    }

    public static FloatBuffer floats(int count) {
        return ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }
}
