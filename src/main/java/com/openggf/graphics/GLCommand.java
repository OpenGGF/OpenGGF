package com.openggf.graphics;

import com.openggf.platform.memory.MemoryUtil;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameServices;

import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.List;

import static com.openggf.platform.gl.GL.*;

/**
 * OpenGL command for drawing primitives (rectangles, lines) using modern OpenGL.
 * Uses VAO/VBO with the debug color shader for core profile compatibility.
 */
@com.openggf.game.ModApi
public class GLCommand implements GLCommandable {
	private static boolean inGroup = false;

	@com.openggf.game.ModApi
	public enum CommandType {
		RECTI, VERTEX2I, USE_PROGRAM, ENABLE, DISABLE, CUSTOM;
	}

	@com.openggf.game.ModApi
	public enum BlendType {
		SOLID, ONE_MINUS_SRC_ALPHA, SUBTRACTIVE
	}

	public static void setInGroup(boolean inGroup) {
		GLCommand.inGroup = inGroup;
	}

	public static boolean isInGroup() {
		return inGroup;
	}

	public BlendType getBlendMode() {
		return blendMode;
	}

	private final BlendType defaultBlendMode = BlendType.SOLID;

	private CommandType glCmdCommandType;
	private int drawMethod;
	private BlendType blendMode;
	private float colour1;
	private float colour2;
	private float colour3;
	private float alpha = 1.0f;
	private int x1;
	private int y1;
	private int x2;
	private int y2;
	private int value;
	private GLCommandable customAction;
	private final GraphicsManager graphicsManager;
	private final int screenHeightPixels;
	private final int screenSpaceHeight;

	// Static VAO/VBO for primitive rendering (shared across all instances)
	private static Object bufferContext;
	private static int vaoId = 0;
	private static int vboId = 0;
	private static FloatBuffer vertexBuffer;
	private static int[] spareScreenRects;
	private static final int VERTEX_SIZE = 6; // 2 floats position + 4 floats color
	private static final int INITIAL_VERTICES = 64;

	// Cached uniform locations
	private static int cachedProjectionLoc = -1;
	private static int cachedCameraOffsetLoc = -1;
	private static int lastProgramId = -1;

	static boolean hasNativeScratch() {
		return vertexBuffer != null;
	}

	public GLCommand(CommandType commandType, int value) {
		this(commandType, value, bootstrapGraphicsManager(), bootstrapConfigService());
	}

	private GLCommand(CommandType commandType, int value,
			GraphicsManager graphicsManager,
			SonicConfigurationService configService) {
		this.graphicsManager = graphicsManager;
		this.screenHeightPixels = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
		this.screenSpaceHeight = 0;
		this.glCmdCommandType = commandType;
		this.value = value;
	}

	public GLCommand(CommandType commandType, GLCommandable customAction) {
		this(commandType, customAction, bootstrapGraphicsManager(), bootstrapConfigService());
	}

	private GLCommand(CommandType commandType, GLCommandable customAction,
			GraphicsManager graphicsManager,
			SonicConfigurationService configService) {
		this.graphicsManager = graphicsManager;
		this.screenHeightPixels = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
		this.screenSpaceHeight = 0;
		this.glCmdCommandType = commandType;
		this.customAction = customAction;
	}

	/**
	 * A new GLCommand to add to the GraphicsManager's draw queue.
	 *
	 * @param glCmdCommandType
	 * @param drawMethod
	 * @param colour1
	 * @param colour2
	 * @param colour3
	 * @param x1
	 * @param y1
	 * @param x2
	 * @param y2
	 */
	public GLCommand(CommandType glCmdCommandType, int drawMethod, float colour1, float colour2,
			float colour3, int x1, int y1, int x2, int y2) {
		this(glCmdCommandType, drawMethod, colour1, colour2, colour3, x1, y1, x2, y2,
				bootstrapGraphicsManager(), bootstrapConfigService());
	}

	private GLCommand(CommandType glCmdCommandType, int drawMethod, float colour1, float colour2,
			float colour3, int x1, int y1, int x2, int y2,
			GraphicsManager graphicsManager, SonicConfigurationService configService) {
		this.graphicsManager = graphicsManager;
		this.screenHeightPixels = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
		this.screenSpaceHeight = 0;
		this.glCmdCommandType = glCmdCommandType;
		this.drawMethod = drawMethod;
		this.colour1 = colour1;
		this.colour2 = colour2;
		this.colour3 = colour3;
		this.alpha = 1.0f;
		this.x1 = x1;
		this.y1 = screenHeightPixels - y1;
		this.x2 = x2;
		this.y2 = screenHeightPixels - y2;
		this.blendMode = defaultBlendMode;
	}

	public GLCommand(CommandType glCmdCommandType, int drawMethod, BlendType blendType, float colour1,
			float colour2,
			float colour3, int x1, int y1, int x2, int y2) {
		this(glCmdCommandType, drawMethod, blendType, colour1, colour2, colour3, x1, y1, x2, y2,
				bootstrapGraphicsManager(), bootstrapConfigService());
	}

	private GLCommand(CommandType glCmdCommandType, int drawMethod, BlendType blendType, float colour1,
			float colour2,
			float colour3, int x1, int y1, int x2, int y2,
			GraphicsManager graphicsManager, SonicConfigurationService configService) {
		this.graphicsManager = graphicsManager;
		this.screenHeightPixels = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
		this.screenSpaceHeight = 0;
		this.glCmdCommandType = glCmdCommandType;
		this.drawMethod = drawMethod;
		this.colour1 = colour1;
		this.colour2 = colour2;
		this.colour3 = colour3;
		this.alpha = 1.0f;
		this.x1 = x1;
		this.y1 = screenHeightPixels - y1;
		this.x2 = x2;
		this.y2 = screenHeightPixels - y2;
		this.blendMode = blendType;
	}

	public GLCommand(CommandType glCmdCommandType, int drawMethod, BlendType blendType, float colour1,
			float colour2,
			float colour3, float alpha, int x1, int y1, int x2, int y2) {
		this(glCmdCommandType, drawMethod, blendType, colour1, colour2, colour3, alpha, x1, y1, x2, y2,
				bootstrapGraphicsManager(), bootstrapConfigService());
	}

	private GLCommand(CommandType glCmdCommandType, int drawMethod, BlendType blendType, float colour1,
			float colour2,
			float colour3, float alpha, int x1, int y1, int x2, int y2,
			GraphicsManager graphicsManager, SonicConfigurationService configService) {
		this(glCmdCommandType, drawMethod, blendType, colour1, colour2, colour3, alpha,
				x1, y1, x2, y2, graphicsManager,
				configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS), 0);
	}

	private GLCommand(CommandType glCmdCommandType, int drawMethod, BlendType blendType, float colour1,
			float colour2, float colour3, float alpha, int x1, int y1, int x2, int y2,
			GraphicsManager graphicsManager, int displayHeight, int screenSpaceHeight) {
		this.graphicsManager = graphicsManager;
		this.screenHeightPixels = displayHeight;
		this.screenSpaceHeight = screenSpaceHeight;
		this.glCmdCommandType = glCmdCommandType;
		this.drawMethod = drawMethod;
		this.colour1 = colour1;
		this.colour2 = colour2;
		this.colour3 = colour3;
		this.alpha = alpha;
		this.x1 = x1;
		this.y1 = screenHeightPixels - y1;
		this.x2 = x2;
		this.y2 = screenHeightPixels - y2;
		this.blendMode = blendType;
	}

	/**
	 * Creates a filled ARGB rectangle in logical screen coordinates. Camera movement
	 * does not affect queued execution or immutable CPU sprite preparation. The
	 * supplied graphics host owns projection and shader state; logicalHeight is
	 * the fallback when that host has no projection. Bounds are not clipped here.
	 * Use the host from engine services; creator-defined host overrides are rejected
	 * before their virtual methods can become deferred render callbacks.
	 */
	public static GLCommand screenSpaceRect(GraphicsManager graphics, int logicalHeight,
			int x, int y, int width, int height, int argb) {
		requireScreenGraphics(graphics);
		int displayHeight = validateScreenRect(graphics, logicalHeight, y, width, height);
		int right = Math.addExact(x, width), bottom = Math.addExact(y, height);
		return new GLCommand(CommandType.RECTI, 0, BlendType.ONE_MINUS_SRC_ALPHA,
				((argb >>> 16) & 255) / 255f, ((argb >>> 8) & 255) / 255f, (argb & 255) / 255f,
				(argb >>> 24) / 255f, x, y, right, bottom, graphics, displayHeight, logicalHeight);
	}

	// Validate during the submitting mod's callback. Execution still resolves the
	// current display height because a prepared primitive can be replayed later.
	private static int validateScreenRect(GraphicsManager graphics, int logicalHeight,
			int top, int width, int height) {
		if (logicalHeight <= 0 || width <= 0 || height <= 0) {
			throw new IllegalArgumentException("Screen rectangle dimensions must be positive");
		}
		int displayHeight = screenDisplayHeight(graphics, logicalHeight);
		Math.subtractExact(displayHeight, top);
		Math.subtractExact(displayHeight, Math.addExact(top, height));
		return displayHeight;
	}

	private static GraphicsManager requireScreenGraphics(GraphicsManager graphics) {
		java.util.Objects.requireNonNull(graphics, "graphics");
		if (graphics.getClass().getClassLoader() != GraphicsManager.class.getClassLoader()) {
			throw new SecurityException("Screen-space drawing requires an engine-owned graphics host");
		}
		return graphics;
	}

	private static int screenDisplayHeight(GraphicsManager graphics, int fallback) {
		RenderProjection projection = graphics.getProjectionSource();
		int height = projection == null ? fallback : projection.getCurrentDisplayHeight();
		if (height <= 0) throw new IllegalStateException("Invalid rendering projection height");
		return height;
	}

	/** LevelOverlayCanvas can append only to the current queue's last command. */
	static void queueScreenRect(GraphicsManager graphics, int logicalHeight,
			int left, int top, int right, int bottom, int argb) {
		requireScreenGraphics(graphics);
		int width = Math.subtractExact(right, left), height = Math.subtractExact(bottom, top);
		if (graphics.spritePresentationBuilder != null || PreparedLevelGraphics.hasActiveBuild()) {
			// CPU sprite preparation needs individual immutable geometry. Level preparation
			// must still go through the host's draw admission check.
			graphics.registerCommand(screenSpaceRect(graphics, logicalHeight,
					left, top, width, height, argb));
			return;
		}
		validateScreenRect(graphics, logicalHeight, top, width, height);
		List<GLCommandable> queue = graphics.activeCommandQueue();
		if (queue != null && !queue.isEmpty() && queue.getLast() instanceof ScreenRectBatch batch
				&& batch.logicalHeight == logicalHeight && batch.rectangles != null) {
			batch.append(left, top, right, bottom, argb);
			return;
		}
		ScreenRectBatch batch = new ScreenRectBatch(graphics, logicalHeight);
		batch.append(left, top, right, bottom, argb);
		graphics.registerCommand(batch);
	}

	private static final class ScreenRectBatch implements GLCommandable {
		private static final int STRIDE = 5;
		private final GraphicsManager graphics;
		private final int logicalHeight;
		// Keep the queued data compact. Expand into the shared native buffer only
		// when the host has installed the projection for this pass.
		private int[] rectangles;
		private int used;

		private ScreenRectBatch(GraphicsManager graphics, int logicalHeight) {
			this.graphics = graphics;
			this.logicalHeight = logicalHeight;
			rectangles = spareScreenRects != null ? spareScreenRects : new int[16 * STRIDE];
			spareScreenRects = null;
		}

		private void append(int left, int top, int right, int bottom, int argb) {
			if (used == rectangles.length) rectangles = Arrays.copyOf(rectangles, used * 2);
			rectangles[used++] = left;
			rectangles[used++] = top;
			rectangles[used++] = right;
			rectangles[used++] = bottom;
			rectangles[used++] = argb;
		}

		@Override public void execute(int cameraX, int cameraY, int cameraWidth, int cameraHeight) {
			if (rectangles == null) return;
			try {
				if (isInGroup()) return;
				int displayHeight = screenDisplayHeight(graphics, logicalHeight);
				int count = Math.multiplyExact(used / STRIDE, 6);
				ensureBuffers(Math.multiplyExact(count, VERTEX_SIZE));
				glEnable(GL_BLEND);
				glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
				setupShaderAndUniforms(graphics, 0, 0);
				glBindVertexArray(vaoId);
				if (buffer == 0) buffer = glGenBuffers();
				glBindBuffer(GL_ARRAY_BUFFER, buffer);
				int first = updateBuffer(displayHeight);
				drawBoundVertices(GL_TRIANGLES, first * 6, count);
			} finally {
				discard();
			}
		}

		// One resident batch, separate from the scratch VBO used by other primitives.
		// Only the clipped, faded geometry survives. The live queue still owns every
		// draw, including its position in painter order and the current projection.
		private static final int FLOATS_PER_RECT = 6 * VERTEX_SIZE;
		private static int buffer, capacity, firstRect, previousCount, previousHeight;
		private static int[] previous;

		private int updateBuffer(int displayHeight) {
			int count = used / STRIDE;
			if (previousHeight == displayHeight && previousCount == count
					&& Arrays.equals(rectangles, 0, used, previous, 0, used)) return firstRect;

			int oldCount = previousHeight == displayHeight ? previousCount : 0;
			// Do not trust a partly written buffer if a driver call throws.
			previousCount = 0;
			int first = firstRect;
			if (oldCount > 0 && count != oldCount) {
				// A variable trail can precede a fixed HUD. Try lining up the
				// opposite ends as well so growing the trail needn't move the HUD.
				int aligned = firstRect + oldCount - count;
				if (aligned >= 0 && matches(count, oldCount, oldCount - count) > matches(count, oldCount, 0))
					first = aligned;
			}
			if (oldCount == 0 || first > capacity - count) {
				int size = Math.max(16, Integer.highestOneBit(count) * 2);
				glBufferData(GL_ARRAY_BUFFER, (long) size * FLOATS_PER_RECT * Float.BYTES, GL_DYNAMIC_DRAW);
				capacity = size;
				first = (size - count) / 2;
				oldCount = 0;
			}

			// Preserve the unchanged ends and the largest unchanged interior
			// run (e.g. lettering between a trail and a meter). At most two
			// writes, even when individual animated fills are interleaved.
			int delta = first - firstRect;
			int start = 0, end = count;
			while (start < end && same(start, start + delta, oldCount)) start++;
			while (end > start && same(end - 1, end - 1 + delta, oldCount)) end--;
			int gapStart = end, gapEnd = end;
			if (oldCount != 0) {
				for (int i = start + 1; i < end; i++) {
					int run = i;
					while (i < end && same(i, i + delta, oldCount)) i++;
					if (i - run > gapEnd - gapStart) {
						gapStart = run;
						gapEnd = i;
					}
				}
				// Let a mobile driver retire a fully replaced store without
				// waiting for an in-flight draw.
				if (start == 0 && end == count && gapStart == end)
					glBufferData(GL_ARRAY_BUFFER, (long) capacity * FLOATS_PER_RECT * Float.BYTES, GL_DYNAMIC_DRAW);
			}
			if (start < gapStart) upload(first, start, gapStart, displayHeight);
			if (gapEnd < end) upload(first, gapEnd, end, displayHeight);

			int[] spare = previous;
			previous = rectangles;
			rectangles = spare;
			previousHeight = displayHeight;
			previousCount = count;
			firstRect = first;
			return first;
		}

		private int matches(int count, int oldCount, int delta) {
			int matches = 0;
			for (int i = 0; i < count; i++) if (same(i, i + delta, oldCount)) matches++;
			return matches;
		}

		private boolean same(int index, int old, int oldCount) {
			return old >= 0 && old < oldCount && Arrays.equals(rectangles, index * STRIDE, (index + 1) * STRIDE,
					previous, old * STRIDE, (old + 1) * STRIDE);
		}

		private void upload(int first, int from, int to, int displayHeight) {
			vertexBuffer.clear();
			for (int i = from * STRIDE; i < to * STRIDE; i += STRIDE) {
				float left = rectangles[i], top = displayHeight - rectangles[i + 1];
				float right = rectangles[i + 2], bottom = displayHeight - rectangles[i + 3];
				int argb = rectangles[i + 4];
				float r = (argb >>> 16 & 255) / 255f, g = (argb >>> 8 & 255) / 255f;
				float b = (argb & 255) / 255f, a = (argb >>> 24) / 255f;
				putVertex(left, top, r, g, b, a);
				putVertex(right, top, r, g, b, a);
				putVertex(right, bottom, r, g, b, a);
				putVertex(left, top, r, g, b, a);
				putVertex(right, bottom, r, g, b, a);
				putVertex(left, bottom, r, g, b, a);
			}
			vertexBuffer.flip();
			glBufferSubData(GL_ARRAY_BUFFER, (long) (first + from) * FLOATS_PER_RECT * Float.BYTES, vertexBuffer);
		}

		private static void reset() {
			buffer = capacity = firstRect = previousCount = previousHeight = 0;
			previous = null;
		}

		@Override public void discard() {
			// Recycle one staging array in addition to the resident comparison data.
			if (rectangles != null && (spareScreenRects == null || spareScreenRects.length < rectangles.length)) {
				spareScreenRects = rectangles;
			}
			rectangles = null;
		}
	}

	// Accessor methods for GLCommandGroup batching
	public float getX1() { return x1; }
	public float getY1() { return y1; }
	public float getColour1() { return colour1; }
	public float getColour2() { return colour2; }
	public float getColour3() { return colour3; }
	public float getAlpha() { return alpha; }
	public CommandType getCommandType() { return glCmdCommandType; }

	/** Immutable CPU description for diagnostic/procedural sprite primitives. */
	record PresentationPrimitive(CommandType type, int method, BlendType blend,
			float red, float green, float blue, float alpha, int x1, int y1, int x2, int y2,
			int screenSpaceHeight) implements SpritePresentation.Geometry {
		public GLCommand command(int cameraX, int cameraY) {
			if (screenSpaceHeight > 0) return command(bootstrapGraphicsManager(), cameraX, cameraY);
			return new GLCommand(type, method, blend, red, green, blue, alpha,
					x1 + cameraX, y1 + cameraY, x2 + cameraX, y2 + cameraY);
		}
		public GLCommand command(GraphicsManager graphics, int cameraX, int cameraY) {
			if (screenSpaceHeight == 0) return command(cameraX, cameraY);
			return new GLCommand(type, method, blend, red, green, blue, alpha, x1, y1, x2, y2,
					requireScreenGraphics(graphics),
					screenDisplayHeight(graphics, screenSpaceHeight), screenSpaceHeight);
		}
	}

	PresentationPrimitive preparePrimitive(int cameraX, int cameraY) {
		if (glCmdCommandType != CommandType.RECTI && glCmdCommandType != CommandType.VERTEX2I)
			throw new IllegalStateException("Non-primitive GL command in CPU sprite preparation: " + glCmdCommandType);
		int offsetX = screenSpaceHeight > 0 ? 0 : cameraX, offsetY = screenSpaceHeight > 0 ? 0 : cameraY;
		return new PresentationPrimitive(glCmdCommandType, drawMethod, blendMode,
				colour1, colour2, colour3, alpha, x1 - offsetX, screenHeightPixels - y1 - offsetY,
				x2 - offsetX, screenHeightPixels - y2 - offsetY, screenSpaceHeight);
	}

	private static void ensureBuffers(int requiredFloats) {
		Object current = getCapabilities();
		if (bufferContext != null && bufferContext != current) cleanupHeadless();
		if (vaoId == 0) {
			bufferContext = current;
			vaoId = glGenVertexArrays();
			vboId = glGenBuffers();
		}
		ensureNativeScratch(requiredFloats);
	}

	static void ensureNativeScratch() {
		ensureNativeScratch(INITIAL_VERTICES * VERTEX_SIZE);
	}

	private static void ensureNativeScratch(int required) {
		if (vertexBuffer == null || vertexBuffer.capacity() < required) {
			int capacity = vertexBuffer == null ? INITIAL_VERTICES * VERTEX_SIZE : vertexBuffer.capacity();
			while (capacity < required) capacity = Math.multiplyExact(capacity, 2);
			if (vertexBuffer != null) MemoryUtil.memFree(vertexBuffer);
			vertexBuffer = MemoryUtil.memAllocFloat(capacity);
		}
	}

	private static void setupShaderAndUniforms(int cameraX, int cameraY) {
		setupShaderAndUniforms(bootstrapGraphicsManager(), cameraX, cameraY);
	}

	private static void setupShaderAndUniforms(GraphicsManager gm, int cameraX, int cameraY) {
		ShaderProgram debugShader = gm.getDebugShaderProgram();
		if (debugShader == null) {
			return;
		}

		int programId = debugShader.getProgramId();
		glUseProgram(programId);

		// Cache uniform locations if program changed
		if (programId != lastProgramId) {
			cachedProjectionLoc = glGetUniformLocation(programId, "ProjectionMatrix");
			cachedCameraOffsetLoc = glGetUniformLocation(programId, "CameraOffset");
			lastProgramId = programId;
		}

		// Set projection matrix
		if (cachedProjectionLoc != -1) {
			float[] projMatrix = gm.getProjectionMatrixBuffer();
			if (projMatrix != null) {
				glUniformMatrix4fv(cachedProjectionLoc, false, projMatrix);
			}
		}

		// Set camera offset to zero - the offset is already baked into vertex positions
		if (cachedCameraOffsetLoc != -1) {
			glUniform2f(cachedCameraOffsetLoc, 0.0f, 0.0f);
		}
	}

	private static GraphicsManager bootstrapGraphicsManager() {
		return GameServices.graphics();
	}

	private static SonicConfigurationService bootstrapConfigService() {
		return GameServices.configuration();
	}

	public void execute(int cameraX, int cameraY, int cameraWidth, int cameraHeight) {
		if (screenSpaceHeight > 0) { cameraX = 0; cameraY = 0; }
		switch (glCmdCommandType) {
			case USE_PROGRAM:
				glUseProgram(value);
				return;
			case ENABLE:
				glEnable(value);
				return;
			case DISABLE:
				glDisable(value);
				return;
			case CUSTOM:
				if (customAction != null) {
					customAction.execute(cameraX, cameraY, cameraWidth, cameraHeight);
				}
				return;
		}

		// Skip rendering when in a group - GLCommandGroup handles batch rendering
		if (isInGroup()) {
			return;
		}

		// Setup blending
		if (blendMode == BlendType.SOLID) {
			glDisable(GL_BLEND);
		} else if (blendMode == BlendType.ONE_MINUS_SRC_ALPHA) {
			glEnable(GL_BLEND);
			glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
		} else if (blendMode == BlendType.SUBTRACTIVE) {
			// result = dst - src (matching FadeManager.renderBlackFade)
			glEnable(GL_BLEND);
			glBlendEquation(GL_FUNC_REVERSE_SUBTRACT);
			glBlendFunc(GL_ONE, GL_ONE);
		}

		ensureBuffers(INITIAL_VERTICES * VERTEX_SIZE);
		if (screenSpaceHeight > 0) setupShaderAndUniforms(graphicsManager, cameraX, cameraY);
		else setupShaderAndUniforms(cameraX, cameraY);

		if (CommandType.RECTI.equals(glCmdCommandType)) {
			// Draw filled rectangle using GL_TRIANGLE_FAN
			int displayHeight = screenSpaceHeight > 0
					? screenDisplayHeight(graphicsManager, screenSpaceHeight) : screenHeightPixels;
			float rx1 = x1 - cameraX;
			float ry1 = screenSpaceHeight > 0
					? (float) displayHeight - (screenHeightPixels - y1)
					: y1 + cameraY;
			float rx2 = x2 - cameraX;
			float ry2 = screenSpaceHeight > 0
					? (float) displayHeight - (screenHeightPixels - y2)
					: y2 + cameraY;

			vertexBuffer.clear();
			// 4 vertices for rectangle (bottom-left, bottom-right, top-right, top-left)
			putVertex(rx1, ry1, colour1, colour2, colour3, alpha);
			putVertex(rx2, ry1, colour1, colour2, colour3, alpha);
			putVertex(rx2, ry2, colour1, colour2, colour3, alpha);
			putVertex(rx1, ry2, colour1, colour2, colour3, alpha);
			vertexBuffer.flip();

			drawVertices(GL_TRIANGLE_FAN, vertexBuffer, 4);

			// Restore additive blend equation after subtractive draw
			if (blendMode == BlendType.SUBTRACTIVE) {
				glBlendEquation(GL_FUNC_ADD);
			}
		} else if (CommandType.VERTEX2I.equals(glCmdCommandType)) {
			// Single vertex draw (usually used in groups, but handle standalone)
			float vx = x1 - cameraX;
			float vy = y1 + cameraY;

			vertexBuffer.clear();
			putVertex(vx, vy, colour1, colour2, colour3, alpha);
			vertexBuffer.flip();

			drawVertices(GL_POINTS, vertexBuffer, 1);
		}
	}

	private static void putVertex(float x, float y, float r, float g, float b, float a) {
		vertexBuffer.put(x).put(y).put(r).put(g).put(b).put(a);
	}

	private static void drawVertices(int drawMode, FloatBuffer vertices, int vertexCount) {
		glBindVertexArray(vaoId);
		glBindBuffer(GL_ARRAY_BUFFER, vboId);
		glBufferData(GL_ARRAY_BUFFER, vertices, GL_DYNAMIC_DRAW);
		drawBoundVertices(drawMode, 0, vertexCount);
	}

	private static void drawBoundVertices(int drawMode, int first, int vertexCount) {
		// Position attribute (location 0)
		glVertexAttribPointer(0, 2, GL_FLOAT, false, VERTEX_SIZE * 4, 0L);
		glEnableVertexAttribArray(0);

		// Color attribute (location 1)
		glVertexAttribPointer(1, 4, GL_FLOAT, false, VERTEX_SIZE * 4, 2 * 4L);
		glEnableVertexAttribArray(1);

		glDrawArrays(drawMode, first, vertexCount);

		glDisableVertexAttribArray(0);
		glDisableVertexAttribArray(1);
		glBindBuffer(GL_ARRAY_BUFFER, 0);
		glBindVertexArray(0);
		// This program and array replaced the pattern renderer's, so its next draw must bind its own again.
		PatternRenderCommand.resetFrameState();
	}

	/**
	 * Static method to draw batched vertices (used by GLCommandGroup).
	 */
	public static void drawBatch(int drawMode, FloatBuffer vertices, int vertexCount,
			int cameraX, int cameraY, BlendType blendMode) {
		if (vertexCount <= 0) {
			return;
		}

		// Setup blending
		if (blendMode == BlendType.SOLID) {
			glDisable(GL_BLEND);
		} else {
			glEnable(GL_BLEND);
			glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
		}

		ensureBuffers(INITIAL_VERTICES * VERTEX_SIZE);
		setupShaderAndUniforms(cameraX, cameraY);
		drawVertices(drawMode, vertices, vertexCount);
	}

	/**
	 * Cleanup static resources.
	 */
	public static void cleanup() {
		inGroup = false;
		spareScreenRects = null;
		if (bufferContext != null && bufferContext != getCapabilities()) {
			cleanupHeadless();
			return;
		}
		if (ScreenRectBatch.buffer != 0) glDeleteBuffers(ScreenRectBatch.buffer);
		ScreenRectBatch.reset();
		bufferContext = null;
		if (vboId != 0) {
			glDeleteBuffers(vboId);
			vboId = 0;
		}
		if (vaoId != 0) {
			glDeleteVertexArrays(vaoId);
			vaoId = 0;
		}
		if (vertexBuffer != null) {
			MemoryUtil.memFree(vertexBuffer);
			vertexBuffer = null;
		}
		lastProgramId = -1;
		cachedProjectionLoc = -1;
		cachedCameraOffsetLoc = -1;
	}

	/** Resets native/static state without issuing GL calls. */
	public static void cleanupHeadless() {
		inGroup = false;
		spareScreenRects = null;
		ScreenRectBatch.reset();
		bufferContext = null;
		vaoId = 0;
		vboId = 0;
		if (vertexBuffer != null) {
			MemoryUtil.memFree(vertexBuffer);
			vertexBuffer = null;
		}
		lastProgramId = -1;
		cachedProjectionLoc = -1;
		cachedCameraOffsetLoc = -1;
	}
}
