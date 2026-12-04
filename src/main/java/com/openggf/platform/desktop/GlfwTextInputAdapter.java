package com.openggf.platform.desktop;

import com.openggf.control.Composition;
import com.openggf.control.TextInputSession;
import com.openggf.platform.HostWindow.Events;
import com.openggf.platform.HostWindow.TextViewport;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryUtil;
import java.util.function.Supplier;
import static org.lwjgl.glfw.GLFW.*;

public final class GlfwTextInputAdapter {
    private GlfwTextInputAdapter() { }
    public record Rectangle(int x, int y, int width, int height) { }

    static void configureBeforeInit() {
        if (GLFW.Functions.SetPreeditCallback != 0) {
            glfwInitHint(GLFW_X11_ONTHESPOT, GLFW_TRUE);
            glfwInitHint(GLFW_MANAGE_PREEDIT_CANDIDATE, GLFW_FALSE);
        }
    }

    static TextInputSession.NativeHost attach(long window, Events events, Supplier<TextViewport> viewport) {
        glfwSetKeyCallback(window, (handle, key, scan, action, mods) -> events.key(key, action, mods));
        glfwSetCharCallback(window, (handle, cp) -> events.character(cp));
        if (GLFW.Functions.SetPreeditCallback != 0) {
            glfwSetPreeditCallback(window, (handle, count, text, blocks, sizes, focused, caret) -> {
                try { events.composition(copyPreedit(count, text, blocks, sizes, focused, caret)); }
                catch (IllegalArgumentException malformed) { events.malformedComposition(); }
            });
        }
        return new TextInputSession.NativeHost() {
            public void reset() { if (GLFW.Functions.ResetPreeditText != 0) glfwResetPreeditText(window); }
            public void caretRectangle(int x, int y, int width, int height) {
                if (GLFW.Functions.SetPreeditCursorRectangle == 0) return;
                int[] ww = new int[1], wh = new int[1], fw = new int[1], fh = new int[1];
                glfwGetWindowSize(window, ww, wh);
                glfwGetFramebufferSize(window, fw, fh);
                Rectangle mapped = toWindowRectangle(viewport.get(), ww[0], wh[0], fw[0], fh[0], x, y, width, height);
                if (mapped != null) glfwSetPreeditCursorRectangle(window, mapped.x(), mapped.y(), mapped.width(), mapped.height());
            }
        };
    }

    /** Copies GLFW-owned UTF-32 arrays before the callback returns. Invalid pointers are never dereferenced for empty data. */
    public static Composition copyPreedit(int count, long text, int blocks, long sizes, int focused, int caret) {
        if (count < 0 || count > Composition.MAX_CODEPOINTS || blocks < 0 || blocks > Composition.MAX_CODEPOINTS)
            throw new IllegalArgumentException("Invalid native preedit counts");
        if (count == 0) return Composition.EMPTY;
        if (text == 0 || (text & 3) != 0 || blocks > 0 && (sizes == 0 || (sizes & 3) != 0))
            throw new IllegalArgumentException("Missing native preedit arrays");
        int[] codepoints = new int[count], blockSizes = new int[blocks];
        MemoryUtil.memIntBuffer(text, count).get(codepoints);
        if (blocks > 0) MemoryUtil.memIntBuffer(sizes, blocks).get(blockSizes);
        return Composition.fromCodepoints(codepoints, blockSizes, focused, caret);
    }

    /** Inverse of the live framebuffer viewport, with top-left window coordinates and outward-rounded edges. */
    public static Rectangle toWindowRectangle(TextViewport viewport, int windowWidth, int windowHeight,
            int framebufferWidth, int framebufferHeight, int x, int y, int width, int height) {
        if (viewport == null || windowWidth <= 0 || windowHeight <= 0 || framebufferWidth <= 0 || framebufferHeight <= 0
                || viewport.width() <= 0 || viewport.height() <= 0 || viewport.logicalWidth() <= 0 || viewport.logicalHeight() <= 0)
            return null;
        double sx = windowWidth / (double) framebufferWidth, sy = windowHeight / (double) framebufferHeight;
        double left = viewport.x() + x * (double) viewport.width() / viewport.logicalWidth();
        double top = framebufferHeight - viewport.y() - viewport.height() + y * (double) viewport.height() / viewport.logicalHeight();
        double right = left + Math.max(1, width) * (double) viewport.width() / viewport.logicalWidth();
        double bottom = top + Math.max(1, height) * (double) viewport.height() / viewport.logicalHeight();
        int wx = (int) Math.floor(left * sx), wy = (int) Math.floor(top * sy);
        return new Rectangle(wx, wy, Math.max(1, (int) Math.ceil(right * sx) - wx), Math.max(1, (int) Math.ceil(bottom * sy) - wy));
    }

}
