package com.openggf.debug;

import com.openggf.game.MenuChrome;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.graphics.ShaderProgram;
import com.openggf.platform.memory.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import static com.openggf.platform.gl.GL.*;

/**
 * Renders the performance profiling panel in the debug overlay.
 * Displays:
 * - Per-section timing statistics
 * - Pie chart showing relative time distribution
 * - Frame history graph showing frame time spikes
 */
public class PerformancePanelRenderer {

    private static final int MAX_ROWS = 6;
    private static final int MARGIN = 5;
    private static final int PAD = 5;
    // Keep the chart still as the longest built-in identifiers trade places.
    private static final int MIN_CONTENT_WIDTH = 180;
    private static final int RADIUS = 20;
    private static final int PIE_LANE = 2 * RADIUS + 7;
    private static final int SWATCH_LANE = 8;
    private static final float[][] SECTION_COLORS = {
            MenuChrome.CYAN, MenuChrome.GOLD, MenuChrome.GREEN,
            MenuChrome.RED, MenuChrome.mix(MenuChrome.FOCUS_FILL, MenuChrome.CYAN, .50f), MenuChrome.WHITE
    };

    private static final float[] OTHER_COLOR = MenuChrome.mix(MenuChrome.INK, MenuChrome.WHITE, .41f);
    private static final float TARGET_FRAME_MS = 1000f / 60;

    private final PixelFontTextRenderer textRenderer;
    private final GraphicsManager graphicsManager;
    private final PerformanceProfiler profiler;
    private final int baseWidth;
    private final int baseHeight;
    private final float[] projection = new float[16];
    private int canvasWidth;
    private int canvasHeight;
    private final StringBuilder perfBuilder = new StringBuilder(64);
    private final List<SectionStats> legendSections = new ArrayList<>(MAX_ROWS);
    private final String[] times = new String[MAX_ROWS];
    private final List<String> allocationSizes = new ArrayList<>(5);

    // Keep colours attached to a section through changes in rank. Only recycle a
    // colour once its owner leaves the legend. The rest share one neutral slice.
    private final List<String> colorOwners = new ArrayList<>(Collections.nCopies(MAX_ROWS, null));

    // VAO/VBO for primitive rendering
    private int vaoId;
    private int vboId;
    private FloatBuffer vertexBuffer;
    private static final int VERTEX_SIZE = 6; // 2 floats position + 4 floats color
    private static final int MAX_VERTICES = 512;

    // Cached uniform locations
    private int cachedProjectionLoc = -1;
    private int cachedCameraOffsetLoc = -1;
    private int lastProgramId = -1;

    public PerformancePanelRenderer(int baseWidth, int baseHeight, PixelFontTextRenderer textRenderer,
                                    GraphicsManager graphicsManager, PerformanceProfiler profiler) {
        this.baseWidth = baseWidth;
        this.baseHeight = baseHeight;
        this.textRenderer = Objects.requireNonNull(textRenderer, "textRenderer");
        this.graphicsManager = Objects.requireNonNull(graphicsManager, "graphicsManager");
        this.profiler = Objects.requireNonNull(profiler, "profiler");
        updateViewport(baseWidth, baseHeight);
    }

    List<SectionStats> legendSections(ProfileSnapshot snapshot) {
        List<SectionStats> sorted = snapshot.getSectionsSortedByTime();
        legendSections.clear();
        for (int i = 0; i < Math.min(MAX_ROWS, sorted.size()); i++) {
            legendSections.add(sorted.get(i));
        }
        SectionStats audio = snapshot.sections().get("audio");
        if (audio != null && !legendSections.contains(audio)) {
            legendSections.set(MAX_ROWS - 1, audio);
        }
        return legendSections;
    }

    private void assignColors(ProfileSnapshot snapshot) {
        for (int i = 0; i < MAX_ROWS; i++) {
            String name = colorOwners.get(i);
            if (name != null && !legendSections.contains(snapshot.sections().get(name))) {
                colorOwners.set(i, null);
            }
        }
        for (SectionStats section : legendSections) {
            if (!colorOwners.contains(section.name())) {
                colorOwners.set(colorOwners.indexOf(null), section.name());
            }
        }
    }

    /**
     * Keep the authored menu pixels on an integer grid. At larger window sizes a
     * diagnostic pixel takes about half a game pixel, leaving the action visible.
     * MenuPixelFont uses y=224 as the top edge even on a taller drawing surface.
     */
    public void updateViewport(int viewportWidth, int viewportHeight) {
        int gameScale = Math.min(viewportWidth / baseWidth, viewportHeight / baseHeight);
        int scale = Math.max(1, (gameScale + 1) / 2);
        canvasWidth = Math.max(baseWidth, viewportWidth / scale);
        canvasHeight = Math.max(baseHeight, viewportHeight / scale);
        OrthoMatrix.ortho2D(projection, 0, canvasWidth, MenuChrome.SCREEN_H - canvasHeight, MenuChrome.SCREEN_H);
    }

    private void ensureBuffers() {
        if (vaoId == 0) {
            vaoId = glGenVertexArrays();
            vboId = glGenBuffers();
            vertexBuffer = MemoryUtil.memAllocFloat(MAX_VERTICES * VERTEX_SIZE);
        }
    }

    private void setupShader() {
        ShaderProgram debugShader = graphicsManager.getDebugShaderProgram();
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
            glUniformMatrix4fv(cachedProjectionLoc, false, projection);
        }

        // Set camera offset to zero - positions are in screen space
        if (cachedCameraOffsetLoc != -1) {
            glUniform2f(cachedCameraOffsetLoc, 0.0f, 0.0f);
        }
    }

    private void putVertex(float x, float y, float r, float g, float b, float a) {
        putVertex(vertexBuffer, x, y, r, g, b, a);
    }

    private static void putVertex(FloatBuffer buffer, float x, float y, float r, float g, float b, float a) {
        buffer.put(x).put(y).put(r).put(g).put(b).put(a);
    }

    private void drawVertices(int drawMode, int vertexCount) {
        if (vertexCount <= 0) return;

        glBindVertexArray(vaoId);
        glBindBuffer(GL_ARRAY_BUFFER, vboId);
        glBufferData(GL_ARRAY_BUFFER, vertexBuffer, GL_DYNAMIC_DRAW);

        // Position attribute (location 0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, VERTEX_SIZE * 4, 0L);
        glEnableVertexAttribArray(0);

        // Color attribute (location 1)
        glVertexAttribPointer(1, 4, GL_FLOAT, false, VERTEX_SIZE * 4, 2 * 4L);
        glEnableVertexAttribArray(1);

        glDrawArrays(drawMode, 0, vertexCount);

        glDisableVertexAttribArray(0);
        glDisableVertexAttribArray(1);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    /**
     * All rectangles start at the top left. The chart and the legend occupy
     * adjacent columns of one band. Only the two GL plots convert y at draw time.
     */
    record Layout(int x, int width, int pitch, int graphHeight, int allocations, int liveLines, int others) {
        int left() { return x + PAD; }
        int right() { return x + width - PAD; }
        int legendY() { return MARGIN + 20; }
        int pieX() { return left() + RADIUS + 1; }
        int pieY() { return legendY() + (MAX_ROWS * pitch - (others > 0 ? 10 : 0)) / 2; }
        int swatchX() { return left() + PIE_LANE; }
        int nameX() { return swatchX() + SWATCH_LANE; }
        int graphY() { return legendY() + MAX_ROWS * pitch + 2; }
        int heapY() { return graphY() + graphHeight + 3; }
        int allocTitleY() { return heapY() + 2 * pitch + 2; }
        int allocY() { return allocTitleY() + pitch + 1; }
        int afterMemory() { return allocations == 0 ? heapY() + 2 * pitch : allocY() + allocations * pitch; }
        int liveY() { return afterMemory() + 3; }
        int bottom() { return (liveLines == 0 ? afterMemory() : liveY() + liveLines * pitch) + 3; }
    }

    private Layout layout(int contentWidth, int allocations, int liveLines, int others) {
        int width = Math.max(MIN_CONTENT_WIDTH, contentWidth) + 2 * PAD;
        int x = canvasWidth - MARGIN - width;
        Layout regular = new Layout(x, width, 10, 24, allocations, liveLines, others);
        // Pack the gaps, never the glyphs, when the live host adds its four rows.
        return regular.bottom() <= canvasHeight - MARGIN ? regular
                : new Layout(x, width, 9, 18, allocations, liveLines, others);
    }

    public void render(ProfileSnapshot snapshot) {
        if (!snapshot.hasData()) {
            textRenderer.setProjectionMatrix(projection);
            PixelFont font = textRenderer.font();
            String waiting = "Perf: collecting...";
            int w = MenuChrome.compactWidth(waiting) + 2 * PAD;
            int x = canvasWidth - MARGIN - w;
            textRenderer.beginBatch();
            MenuChrome.panel(font, x, MARGIN, w, 18);
            MenuChrome.compact(font, waiting, x + PAD, MARGIN + PAD, MenuChrome.CYAN);
            textRenderer.endBatch();
            return;
        }

        renderStats(snapshot, profiler.memoryStats().snapshot(), com.openggf.Engine.livePresentationPanelLines());
    }

    Layout renderStats(ProfileSnapshot snapshot, MemoryStats.Snapshot memory, List<String> live) {
        textRenderer.setProjectionMatrix(projection);
        PixelFont font = textRenderer.font();
        legendSections(snapshot);
        assignColors(snapshot);
        StringBuilder b = perfBuilder;
        b.setLength(0);
        String fps = appendFixed1(b, snapshot.fps()).append(" fps").toString();
        b.setLength(0);
        double workMs = snapshot.totalFrameTimeMs();
        DebugRenderContext.appendFixed2(b, (float) workMs);
        String work = b.append(" ms   ")
                .append(Math.round(workMs * 100 / TARGET_FRAME_MS)).append('%').toString();
        String heap = formatHeapLine(b, memory.heapUsedMB(), memory.heapMaxMB(), memory.heapPercentage());
        String gc = formatGcLine(b, memory.gcCount(), memory.gcTimeMs(), memory.allocationRateMBPerSec());
        int width = Math.max(MenuChrome.labelWidth(fps) + 6 + MenuChrome.compactWidth(work),
                MenuChrome.compactWidth("Heap") + 4 + Math.max(MenuChrome.compactWidth(heap), MenuChrome.compactWidth(gc)));
        for (int i = 0; i < legendSections.size(); i++) {
            SectionStats section = legendSections.get(i);
            b.setLength(0);
            DebugRenderContext.appendFixed2(b, (float) section.timeMs());
            times[i] = b.toString();
            width = Math.max(width, PIE_LANE + SWATCH_LANE + MenuChrome.compactWidth(section.name())
                    + 4 + MenuChrome.compactWidth(times[i]));
        }
        for (String line : live) width = Math.max(width, MenuChrome.compactWidth(line));
        List<MemoryStats.SectionAllocation> allocations = memory.topAllocators();
        allocationSizes.clear();
        for (MemoryStats.SectionAllocation alloc : allocations) {
            b.setLength(0);
            String size = appendFixed1(b, alloc.kbPerFrame()).append(" KB").toString();
            allocationSizes.add(size);
            width = Math.max(width, MenuChrome.compactWidth(alloc.name()) + 4 + MenuChrome.compactWidth(size));
        }
        Layout box = layout(width, allocations.size(), live.size(), snapshot.sections().size() - legendSections.size());
        float graphMax = graphMaximum(snapshot.frameHistory());
        b.setLength(0);
        String ceiling = appendFixed1(b, graphMax).append(" ms").toString();
        int graphX = box.left() + Math.max(36, MenuChrome.compactWidth(ceiling) + 4);
        int graphWidth = box.right() - graphX;

        textRenderer.beginBatch();
        MenuChrome.panel(font, box.x(), MARGIN, box.width(), box.bottom() - MARGIN);
        MenuChrome.fill(font, box.x() + 1, MARGIN + 1, box.width() - 2, 15, MenuChrome.HEAD);
        MenuChrome.label(font, fps, box.left(), MARGIN + 3, MenuChrome.GOLD);
        right(font, work, box.right(), MARGIN + 4, workMs > TARGET_FRAME_MS ? MenuChrome.RED : MenuChrome.TEXT);
        MenuChrome.fill(font, box.x() + 1, MARGIN + 16, box.width() - 2, 1, MenuChrome.EDGE);

        for (int i = 0; i < legendSections.size(); i++) {
            String name = legendSections.get(i).name();
            int y = box.legendY() + i * box.pitch();
            float[] color = SECTION_COLORS[colorOwners.indexOf(name)];
            MenuChrome.fill(font, box.swatchX(), y + 1, 5, 5, color);
            MenuChrome.compact(font, name, box.nameX(), y, MenuChrome.TEXT);
            right(font, times[i], box.right(), y, color);
        }
        if (box.others() > 0) {
            String more = "+" + box.others();
            int x = box.pieX() - (SWATCH_LANE + MenuChrome.compactWidth(more)) / 2;
            int y = box.graphY() - box.pitch() - 2;
            MenuChrome.fill(font, x, y + 1, 5, 5, OTHER_COLOR);
            MenuChrome.compact(font, more, x + SWATCH_LANE, y, MenuChrome.MUTED);
        }

        right(font, ceiling, graphX - 4, box.graphY(), MenuChrome.MUTED);
        right(font, "0", graphX - 4, box.graphY() + box.graphHeight() - 8, MenuChrome.MUTED);
        // Batch the frame and guide with the plate. A GL line on the top
        // boundary can land one pixel above it, in the legend's gutter.
        MenuChrome.fill(font, graphX, box.graphY(), graphWidth, box.graphHeight(), MenuChrome.NAVY);
        MenuChrome.outline(font, graphX, box.graphY(), graphWidth, box.graphHeight(), MenuChrome.EDGE, 1f, 1);
        MenuChrome.fill(font, graphX + 1, box.graphY() + box.graphHeight() / 2,
                graphWidth - 2, 1, MenuChrome.EDGE, .6f);
        MenuChrome.compact(font, "Heap", box.left(), box.heapY(), MenuChrome.MUTED);
        right(font, heap, box.right(), box.heapY(), MenuChrome.TEXT);
        MenuChrome.compact(font, "GC", box.left(), box.heapY() + box.pitch(), MenuChrome.MUTED);
        right(font, gc, box.right(), box.heapY() + box.pitch(), MenuChrome.TEXT);
        if (!allocations.isEmpty()) {
            MenuChrome.section(font, "ALLOC / FRAME", box.left(), box.allocTitleY(), box.right() - box.left());
            for (int i = 0; i < allocations.size(); i++) {
                MemoryStats.SectionAllocation alloc = allocations.get(i);
                int y = box.allocY() + i * box.pitch();
                MenuChrome.compact(font, alloc.name(), box.left(), y, MenuChrome.TEXT);
                right(font, allocationSizes.get(i), box.right(), y, MenuChrome.GOLD);
            }
        }
        for (int i = 0; i < live.size(); i++) {
            MenuChrome.compact(font, live.get(i), box.left(), box.liveY() + i * box.pitch(), MenuChrome.CYAN);
        }
        textRenderer.endBatch();

        ensureBuffers();
        setupShader();
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        drawPieChart(box.pieX(), MenuChrome.SCREEN_H - box.pieY(), snapshot);
        drawFrameHistoryGraph(graphX, MenuChrome.SCREEN_H - box.graphY() - box.graphHeight(),
                graphWidth, box.graphHeight(), graphMax, snapshot);
        glUseProgram(0);
        return box;
    }

    private static void right(PixelFont font, String text, int x, int y, float[] color) {
        MenuChrome.compact(font, text, x - MenuChrome.compactWidth(text), y, color);
    }

    private void drawPieChart(int centerX, int centerY, ProfileSnapshot snapshot) {
        vertexBuffer.clear();
        int vertexCount = 0;
        float startAngle = 90;
        // Draw in name order so swapping ranks doesn't move the sectors. Sum
        // unlisted sections into a single slice, including sub-degree samples.
        float remainder = 0;
        for (SectionStats section : snapshot.getSectionsSortedByName()) {
            float sweep = (float) (section.percentage() * 3.6);
            int slot = colorOwners.indexOf(section.name());
            if (slot < 0) {
                remainder += sweep;
            } else {
                vertexCount += appendPieSliceTriangles(vertexBuffer, centerX, centerY, RADIUS,
                        startAngle, sweep, SECTION_COLORS[slot]);
                startAngle -= sweep;
            }
        }
        vertexCount += appendPieSliceTriangles(vertexBuffer, centerX, centerY, RADIUS,
                startAngle, remainder, OTHER_COLOR);
        vertexBuffer.flip();
        drawVertices(GL_TRIANGLES, vertexCount);
    }

    private static float graphMaximum(float[] history) {
        // Find max value for auto-scaling
        float maxVal = 0.1f; // Minimum scale of 0.1ms
        for (float val : history) {
            if (val > maxVal) {
                maxVal = val;
            }
        }
        // Add 20% headroom and round up to nice values
        float graphMax = maxVal * 1.2f;
        if (graphMax < 1.0f) {
            graphMax = (float) Math.ceil(graphMax * 10) / 10; // Round to 0.1ms
        } else if (graphMax < 5.0f) {
            graphMax = (float) Math.ceil(graphMax * 2) / 2; // Round to 0.5ms
        } else {
            graphMax = (float) Math.ceil(graphMax); // Round to 1ms
        }

        return graphMax;
    }

    private void drawFrameHistoryGraph(int x, int y, int width, int height,
                                       float graphMax, ProfileSnapshot snapshot) {
        float[] history = snapshot.frameHistory();
        int currentIndex = snapshot.historyIndex();
        int historySize = history.length;

        // Map the oldest and newest samples to the centres of the first and
        // last interior pixels. Both ends of the line stay inside the border.
        vertexBuffer.clear();
        float step = (width - 3f) / Math.max(1, historySize - 1);
        for (int i = 0; i < historySize; i++) {
            int idx = (currentIndex + i) % historySize;
            float frameTime = history[idx];
            float graphX = x + 1.5f + i * step;
            float normalizedY = Math.min(frameTime / graphMax, 1.0f);
            float graphY = y + 1.5f + normalizedY * (height - 3);
            putVertex(graphX, graphY, MenuChrome.GREEN[0], MenuChrome.GREEN[1], MenuChrome.GREEN[2], 1.0f);
        }
        vertexBuffer.flip();
        drawVertices(GL_LINE_STRIP, historySize);
    }

    private static int appendPieSliceTriangles(FloatBuffer buffer, int centerX, int centerY, int radius,
                                               float startAngle, float sweepAngle, float[] color) {
        float endAngle = startAngle - sweepAngle;
        float segmentStart = startAngle;
        int vertices = 0;
        while (segmentStart > endAngle) {
            float segmentEnd = Math.max(endAngle, segmentStart - 10.0f);
            putVertex(buffer, centerX, centerY, color[0], color[1], color[2], 1.0f);
            putPieEdgeVertex(buffer, centerX, centerY, radius, segmentStart, color);
            putPieEdgeVertex(buffer, centerX, centerY, radius, segmentEnd, color);
            vertices += 3;
            segmentStart = segmentEnd;
        }
        return vertices;
    }

    private static void putPieEdgeVertex(FloatBuffer buffer, int centerX, int centerY, int radius,
                                         float angle, float[] color) {
        float rad = (float) Math.toRadians(angle);
        putVertex(buffer,
                centerX + radius * (float) Math.cos(rad),
                centerY + radius * (float) Math.sin(rad),
                color[0], color[1], color[2], 1.0f);
    }

    static String formatHeapLine(StringBuilder sb, double heapUsedMB, double heapMaxMB, int heapPercentage) {
        sb.setLength(0);
        appendFixed0(sb, heapUsedMB).append('/');
        appendFixed0(sb, heapMaxMB).append(" MB  ");
        sb.append(heapPercentage).append('%');
        return sb.toString();
    }

    static String formatGcLine(StringBuilder sb, long gcCount, long gcTimeMs, double allocationRateMBPerSec) {
        sb.setLength(0);
        sb.append(gcCount).append(" / ")
                .append(gcTimeMs).append(" ms   ");
        appendFixed1(sb, allocationRateMBPerSec).append(" MB/s");
        return sb.toString();
    }

    /** Append a double formatted to 1 decimal place without String.format. */
    private static StringBuilder appendFixed1(StringBuilder sb, double value) {
        if (value < 0) { sb.append('-'); value = -value; }
        long scaled = Math.round(value * 10);
        sb.append(scaled / 10).append('.').append(scaled % 10);
        return sb;
    }

    /** Append a double formatted to 0 decimal places without String.format. */
    private static StringBuilder appendFixed0(StringBuilder sb, double value) {
        sb.append(Math.round(value));
        return sb;
    }

    /** Cleanup GL resources */
    public void cleanup() {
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
    }
}
