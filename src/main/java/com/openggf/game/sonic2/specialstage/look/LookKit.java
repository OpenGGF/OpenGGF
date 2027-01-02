package com.openggf.game.sonic2.specialstage.look;

import com.openggf.graphics.ShaderLoader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static com.openggf.platform.gl.GL.*;

/**
 * The GL plumbing every look needs, so a look is mostly its own shaders and shapes: programs,
 * meshes, an anti-aliased canvas, the track on the GPU, and the ROM's sprites in one draw call.
 *
 * <p>Shader files live under {@code resources/shaders/special-stage-looks/}. They have no
 * {@code #version} line, and {@code #include "common/track.glsl"} pastes another file in.</p>
 */
public final class LookKit {
    private static final String ROOT = "shaders/special-stage-looks/";
    public static final double NEAR = 0.05, FAR = 120;
    private static final int GL_MAX_SAMPLES = 0x8D57, GL_RGBA32F = 0x8814, GL_STREAM_DRAW = 0x88E0;

    private LookKit() { }

    /** A linked vertex and fragment shader. */
    public static final class Program implements AutoCloseable {
        private final int id;
        private final Map<String, Integer> locations = new HashMap<>();

        /** Paths are below {@code special-stage-looks/}, such as {@code "plain/pipe.vert"}. Both shaders see the given names as defined. */
        public Program(String vertex, String fragment, String... defined) throws IOException {
            this(vertex + " + " + fragment, compile(vertex, GL_VERTEX_SHADER, defined), compile(fragment, GL_FRAGMENT_SHADER, defined));
        }

        private Program(String name, int vertex, int fragment) throws IOException {
            id = glCreateProgram();
            glAttachShader(id, vertex);
            glAttachShader(id, fragment);
            glLinkProgram(id);
            glDeleteShader(vertex);
            glDeleteShader(fragment);
            if (glGetProgrami(id, GL_LINK_STATUS) == 0) {
                String log = glGetProgramInfoLog(id);
                glDeleteProgram(id);
                throw new IOException(name + ": " + log);
            }
        }

        /** The same a third at a time, for programs that take long to make: one shader, the other, then the two together. */
        public static List<HalfpipeLook.Step> inSteps(String vertex, String fragment, Consumer<Program> then, String... defined) {
            int[] shaders = new int[2];
            return List.of(() -> shaders[0] = compile(vertex, GL_VERTEX_SHADER, defined),
                    () -> shaders[1] = compile(fragment, GL_FRAGMENT_SHADER, defined),
                    () -> then.accept(new Program(vertex + " + " + fragment, shaders[0], shaders[1])));
        }

        private static int compile(String path, int type, String... defined) throws IOException {
            StringBuilder defines = new StringBuilder();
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

        /** One of the 64 ROM colours, such as {@code HalfpipeFrame.PIPE[0]}, without its fade. */
        public Program colour(String name, HalfpipeFrame frame, int entry) {
            float[] p = frame.plainPalette;
            return set(name, p[entry * 3], p[entry * 3 + 1], p[entry * 3 + 2]);
        }

        /** For shaders that include {@code common/fade.glsl}. */
        public Program fade(HalfpipeFrame frame) {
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
    public static final class Mesh implements AutoCloseable {
        private final int array = glGenVertexArrays();
        private final int stride, instanceStride;
        private final int vertexBuffer, instanceBuffer;
        private FloatBuffer scratch = floats(4096);
        private int vertices, instances;

        public Mesh(int... sizes) {
            this(sizes, new int[0]);
        }

        public Mesh(int[] sizes, int[] instanceSizes) {
            glBindVertexArray(array);
            stride = Arrays.stream(sizes).sum();
            instanceStride = Arrays.stream(instanceSizes).sum();
            vertexBuffer = attributes(sizes, stride, 0, 0);
            instanceBuffer = attributes(instanceSizes, instanceStride, sizes.length, 1);
            glBindVertexArray(0);
        }

        private static int attributes(int[] sizes, int stride, int first, int divisor) {
            if (sizes.length == 0) return 0;
            int buffer = glGenBuffers();
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            int offset = 0;
            for (int i = 0; i < sizes.length; i++) {
                glEnableVertexAttribArray(first + i);
                glVertexAttribPointer(first + i, sizes[i], GL_FLOAT, false, stride * 4, offset * 4L);
                if (divisor != 0) glVertexAttribDivisor(first + i, divisor);
                offset += sizes[i];
            }
            return buffer;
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
            glBindVertexArray(array);
            glDrawArrays(mode, first, count);
        }

        /** Every instance of the whole mesh. */
        public void drawInstances(int mode) {
            drawInstances(mode, vertices);
        }

        public void drawInstances(int mode, int verticesEach) {
            if (instances == 0) return;
            glBindVertexArray(array);
            glDrawArraysInstanced(mode, 0, verticesEach, instances);
        }

        @Override public void close() {
            glDeleteVertexArrays(array);
            if (vertexBuffer != 0) glDeleteBuffers(vertexBuffer);
            if (instanceBuffer != 0) glDeleteBuffers(instanceBuffer);
        }
    }

    /** An off-screen picture with a depth buffer and smooth edges. */
    public static final class Canvas implements AutoCloseable {
        private final int samples;
        private int width, height;
        private int drawBuffer, colourBuffer, depthBuffer, pictureBuffer, picture;

        /** 4 samples suit every GPU this must run on; 1 turns smoothing off. */
        public Canvas(int samples) {
            this.samples = Math.min(samples, Math.max(1, glGetInteger(GL_MAX_SAMPLES)));
        }

        /** Draw here from now on. The contents are undefined until you clear or cover them. */
        public Canvas begin(int newWidth, int newHeight) {
            if (newWidth != width || newHeight != height) {
                close();
                width = newWidth;
                height = newHeight;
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
                    drawBuffer = glGenFramebuffers();
                    glBindFramebuffer(GL_FRAMEBUFFER, drawBuffer);
                    colourBuffer = storage(GL_RGBA8);
                    glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, colourBuffer);
                }
                depthBuffer = storage(GL_DEPTH24_STENCIL8);
                glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, depthBuffer);
                int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
                if (status != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Canvas status " + status);
            }
            glBindFramebuffer(GL_FRAMEBUFFER, drawBuffer);
            glViewport(0, 0, width, height);
            return this;
        }

        private int storage(int format) {
            int buffer = glGenRenderbuffers();
            glBindRenderbuffer(GL_RENDERBUFFER, buffer);
            if (samples > 1) glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, format, width, height);
            else glRenderbufferStorage(GL_RENDERBUFFER, format, width, height);
            return buffer;
        }

        /** Smooth the edges and return the finished picture as a texture. */
        public int finish() {
            if (samples > 1) {
                glBindFramebuffer(GL_READ_FRAMEBUFFER, drawBuffer);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, pictureBuffer);
                glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
            }
            return picture;
        }

        @Override public void close() {
            if (picture == 0) return;
            if (drawBuffer != pictureBuffer) glDeleteFramebuffers(drawBuffer);
            glDeleteFramebuffers(pictureBuffer);
            glDeleteTextures(picture);
            if (colourBuffer != 0) glDeleteRenderbuffers(colourBuffer);
            glDeleteRenderbuffers(depthBuffer);
            picture = 0;
            width = 0;
            height = 0;
        }
    }

    /** Covers the current viewport with one shader. Pair with {@code common/fullscreen.vert}. */
    public static final class Screen implements AutoCloseable {
        private final int array = glGenVertexArrays();

        public void draw() {
            glBindVertexArray(array);
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        }

        @Override public void close() {
            glDeleteVertexArrays(array);
        }
    }

    /** Go back to drawing on the target. */
    public static void begin(HalfpipeTarget target) {
        glBindFramebuffer(GL_FRAMEBUFFER, target.framebuffer);
        glViewport(target.x, target.y, target.width, target.height);
    }

    /**
     * The track near the camera, on the GPU. Shaders that include {@code common/track.glsl} can then
     * place anything by (x, y, pictures along the track), and one fixed mesh can be the whole pipe.
     */
    public static final class TrackSpace implements AutoCloseable {
        private static final int PER_PICTURE = 8;
        private final double behind;
        private final int samples;
        private final int texture = glGenTextures();
        private final FloatBuffer poses;
        private final HalfpipeTrack.Pose pose = new HalfpipeTrack.Pose();
        private final float[] rotation = new float[16], projection = new float[16], viewProjection = new float[16];
        private double first;

        /** How many pictures behind and ahead of the camera to cover. */
        public TrackSpace(double behind, double ahead) {
            this.behind = behind;
            samples = (int) Math.ceil((behind + ahead) * PER_PICTURE) + 2;
            poses = floats(samples * 4 * 4);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
        }

        /** Call once per frame, before the programs that use it. */
        public void update(HalfpipeFrame frame, HalfpipeTarget target) {
            first = Math.floor((frame.s - behind) * PER_PICTURE) / PER_PICTURE;
            double[] eye = frame.camera.eye;
            for (int i = 0; i < samples; i++) {
                frame.track.pose(first + (double) i / PER_PICTURE, pose);
                double[] p = pose.position;
                put(i, 0, p[0] - eye[0], p[1] - eye[1], p[2] - eye[2]);
                put(i, 1, pose.right[0], pose.right[1], pose.right[2]);
                put(i, 2, pose.up[0], pose.up[1], pose.up[2]);
                put(i, 3, pose.forward[0], pose.forward[1], pose.forward[2]);
            }
            poses.clear();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, samples, 4, 0, GL_RGBA, GL_FLOAT, poses);
            frame.camera.viewRotation(rotation);
            HalfpipeCamera.projection(target.logicalWidth, NEAR, FAR, projection);
            for (int c = 0; c < 4; c++) {
                for (int r = 0; r < 4; r++) {
                    float sum = 0;
                    for (int k = 0; k < 4; k++) sum += projection[k * 4 + r] * rotation[c * 4 + k];
                    viewProjection[c * 4 + r] = sum;
                }
            }
        }

        private void put(int sample, int row, double x, double y, double z) {
            int at = (row * samples + sample) * 4;
            poses.put(at, (float) x).put(at + 1, (float) y).put(at + 2, (float) z).put(at + 3, 0);
        }

        /** Projection times rotation, for positions relative to the eye. */
        public float[] viewProjection() {
            return viewProjection;
        }

        /** Give a current program the track. It uses one texture unit. */
        public void apply(Program program, int unit) {
            program.texture("uTrackPoses", unit, texture)
                    .set("uTrackRange", (float) first, PER_PICTURE, samples - 1)
                    .matrix("uViewProjection", viewProjection);
        }

        @Override public void close() {
            glDeleteTextures(texture);
        }
    }

    /**
     * Draws the ROM's pictures, any number of them in one draw call, crisp at any size. They go
     * through the current palette, so they fade and cycle with the stage.
     */
    public static final class Sprites implements AutoCloseable {
        private static final int ATLAS = 1024, FLOATS = 20;
        private final Program program = new Program("common/sprite.vert", "common/sprite.frag");
        private final Mesh quads = new Mesh(new int[0], new int[] {4, 4, 4, 4, 4});
        private final int atlas = glGenTextures(), palette = glGenTextures();
        private final Map<Integer, int[]> placed = new HashMap<>();
        private final ByteBuffer colours = ByteBuffer.allocateDirect(HalfpipeFrame.PALETTE_COLOURS * 4);
        private ByteBuffer pixels = ByteBuffer.allocateDirect(1 << 16);
        private int shelfX, shelfY, shelfHeight;
        private float[] queue = new float[64 * FLOATS];
        private int queued;
        private HalfpipeTarget target;

        public Sprites() throws IOException {
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, palette);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, HalfpipeFrame.PALETTE_COLOURS, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE,
                    (ByteBuffer) null);
            filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
            glBindTexture(GL_TEXTURE_2D, atlas);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, ATLAS, ATLAS, 0, GL_RED, GL_UNSIGNED_BYTE, (ByteBuffer) null);
            filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
        }

        /** Start a batch. {@code faded} uses the colours on screen now, otherwise the unfaded ones. */
        public Sprites begin(HalfpipeFrame frame, HalfpipeTarget newTarget, boolean faded) {
            target = newTarget;
            queued = 0;
            colours.clear();
            for (int i = 0; i < HalfpipeFrame.PALETTE_COLOURS; i++) {
                float[] from = faded || i >= 64 ? frame.palette : frame.plainPalette;
                for (int c = 0; c < 3; c++) colours.put((byte) Math.round(from[i * 3 + c] * 255));
                colours.put((byte) 255);
            }
            colours.flip();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, palette);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, HalfpipeFrame.PALETTE_COLOURS, 1, GL_RGBA, GL_UNSIGNED_BYTE, colours);
            return this;
        }

        /** Exactly where the ROM puts it, as wide as a TV showed it. */
        public void original(HalfpipeSprite sprite) {
            add(sprite.image, target.screenX(sprite.x), sprite.y, 1, 0, -1, 1, 1, 1, 1);
        }

        /**
         * Queue one picture. {@code x} and {@code y} place its origin in 224-high screen pixels from
         * the top left, {@code size} 1 is the ROM's size, {@code degrees} turns it clockwise, and
         * {@code depth} comes from {@link #depthAt} (−1 is in front of everything).
         */
        public void add(HalfpipeImage image, float x, float y, float size, float degrees, float depth,
                        float red, float green, float blue, float alpha) {
            add(image, x, y, size, size, degrees, depth, red, green, blue, alpha, 0, 0, 0, 0);
        }

        /** As above with separate width and height, and a colour mixed in by {@code glow} 0..1. */
        public void add(HalfpipeImage image, float x, float y, float wide, float high, float degrees, float depth,
                        float red, float green, float blue, float alpha,
                        float glowRed, float glowGreen, float glowBlue, float glow) {
            if (image == null || target == null) return;
            int[] rect = place(image);
            float a = (float) Math.toRadians(degrees), c = (float) Math.cos(a), s = (float) Math.sin(a);
            float w = wide * HalfpipeTarget.H32_PIXEL_ASPECT, toX = 2 / target.logicalWidth, toY = 2 / 224f;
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
            glEnable(GL_BLEND);
            glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            program.use().texture("uAtlas", 0, atlas).texture("uPalette", 1, palette);
            quads.instances(queue, queued).drawInstances(GL_TRIANGLE_STRIP, 4);
            queued = 0;
        }

        private int[] place(HalfpipeImage image) {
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
            if (pixels.capacity() < image.pixels.length) pixels = ByteBuffer.allocateDirect(image.pixels.length);
            pixels.clear();
            pixels.put(image.pixels).flip();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, atlas);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glTexSubImage2D(GL_TEXTURE_2D, 0, rect[0], rect[1], image.width, image.height, GL_RED, GL_UNSIGNED_BYTE, pixels);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
            return rect;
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
    public static int entries(HalfpipeImage image) {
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

    public static FloatBuffer floats(int count) {
        return ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }
}
