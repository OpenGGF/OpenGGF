package com.openggf.desktop;

import org.lwjgl.glfw.GLFWImage;
import com.openggf.platform.image.PixelImage;
import com.openggf.platform.image.PngCodec;
import com.openggf.platform.image.PngPixels;
import com.openggf.platform.memory.MemoryStack;
import com.openggf.platform.memory.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.SharedLibrary;
import org.lwjgl.system.macosx.ObjCRuntime;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.Reference;
import java.nio.ByteBuffer;


import static org.lwjgl.glfw.GLFW.GLFW_PLATFORM_WAYLAND;
import static org.lwjgl.glfw.GLFW.GLFW_WAYLAND_APP_ID;
import static org.lwjgl.glfw.GLFW.glfwGetPlatform;
import static org.lwjgl.glfw.GLFW.GLFW_X11_CLASS_NAME;
import static org.lwjgl.glfw.GLFW.GLFW_X11_INSTANCE_NAME;
import static org.lwjgl.glfw.GLFW.glfwSetWindowIcon;
import static org.lwjgl.glfw.GLFW.glfwWindowHintString;
import static org.lwjgl.system.JNI.invokePPP;
import static org.lwjgl.system.JNI.invokePPPP;
import static org.lwjgl.system.JNI.invokePPPPP;
import static org.lwjgl.system.JNI.invokePPPV;
import static org.lwjgl.system.JNI.invokePPV;
import static org.lwjgl.system.macosx.ObjCRuntime.objc_getClass;
import static org.lwjgl.system.macosx.ObjCRuntime.sel_registerName;

/**
 * Applies the application icon to a GLFW window.
 * Decodes the packaged PNG icon set with the engine PNG codec and hands the
 * RGBA buffers to GLFW, which picks whichever size the window manager asks for.
 */
public final class WindowIconLoader {

    private static final String[] ICON_RESOURCES = {
            "icon/openggf-16.png",
            "icon/openggf-24.png",
            "icon/openggf-32.png",
            "icon/openggf-48.png",
            "icon/openggf-64.png",
            "icon/openggf-128.png",
            "icon/openggf-256.png"
    };

    /** Matches the {@code StartupWMClass} in {@code packaging/linux/openggf.desktop}. */
    private static final String APP_ID = "openggf";

    private WindowIconLoader() {
    }

    /**
     * Declares the window class GLFW reports to the desktop shell. Wayland has no
     * client-side window icon protocol, so the compositor pairs the window with an
     * installed {@code .desktop} entry by app id instead; X11 uses the class hint the
     * same way. Must run before the window is created.
     */
    public static void applyWindowClassHints() {
        glfwWindowHintString(GLFW_WAYLAND_APP_ID, APP_ID);
        glfwWindowHintString(GLFW_X11_CLASS_NAME, APP_ID);
        glfwWindowHintString(GLFW_X11_INSTANCE_NAME, APP_ID);
    }

    /**
     * Sets the window icon, silently leaving the platform default in place if the icon
     * resources cannot be decoded.
     *
     * @param window GLFW window handle
     */
    public static void apply(long window) {
        if (isMacOs()) {
            applyCocoaApplicationIcon();
            return;
        }
        // Wayland has no client-set window icons; the compositor takes the icon from the
        // .desktop entry matching the app ID set in applyWindowClassHints().
        if (glfwGetPlatform() == GLFW_PLATFORM_WAYLAND) {
            return;
        }

        ByteBuffer[] pixelBuffers = new ByteBuffer[ICON_RESOURCES.length];
        try (MemoryStack stack = MemoryStack.stackPush()) {
            GLFWImage.Buffer icons = new GLFWImage.Buffer(stack.malloc(ICON_RESOURCES.length * GLFWImage.SIZEOF));
            int count = 0;

            for (String resource : ICON_RESOURCES) {
                byte[] bytes = readResource(resource);
                if (bytes == null) {
                    continue;
                }

                PixelImage image;
                try {
                    image = PngCodec.decode(bytes);
                } catch (IOException ignored) {
                    continue;
                }
                ByteBuffer pixels = PngPixels.rgba(image, false);
                pixelBuffers[count] = pixels;
                icons.get(count++)
                        .width(image.getWidth())
                        .height(image.getHeight())
                        .pixels(pixels);
            }

            if (count == 0) {
                return;
            }
            icons.limit(count);
            glfwSetWindowIcon(window, icons);
        } finally {
            Reference.reachabilityFence(pixelBuffers);
        }
    }

    private static boolean isMacOs() {
        return Platform.get() == Platform.MACOSX;
    }

    /**
     * Cocoa does not support per-window icons. Set the NSApplication icon instead so
     * direct JAR launches receive the same Dock icon as the packaged app.
     */
    private static void applyCocoaApplicationIcon() {
        byte[] bytes = readResource("icon/openggf-256.png");
        if (bytes == null) {
            return;
        }

        ByteBuffer encoded = MemoryUtil.memAlloc(bytes.length);
        try {
            encoded.put(bytes).flip();

            SharedLibrary objc = ObjCRuntime.getLibrary();
            long objcMsgSend = objc.getFunctionAddress("objc_msgSend");
            long nsDataClass = objc_getClass("NSData");
            long nsImageClass = objc_getClass("NSImage");
            long nsApplicationClass = objc_getClass("NSApplication");
            if (objcMsgSend == MemoryUtil.NULL
                    || nsDataClass == MemoryUtil.NULL
                    || nsImageClass == MemoryUtil.NULL
                    || nsApplicationClass == MemoryUtil.NULL) {
                return;
            }

            long data = invokePPPPP(nsDataClass, sel_registerName("dataWithBytes:length:"),
                    LwjglNativeMemory.address(encoded), bytes.length, objcMsgSend);
            Reference.reachabilityFence(encoded);
            long image = invokePPP(nsImageClass, sel_registerName("alloc"), objcMsgSend);
            image = invokePPPP(image, sel_registerName("initWithData:"), data, objcMsgSend);
            long application = invokePPP(nsApplicationClass,
                    sel_registerName("sharedApplication"), objcMsgSend);
            if (data != MemoryUtil.NULL && image != MemoryUtil.NULL
                    && application != MemoryUtil.NULL) {
                invokePPPV(application, sel_registerName("setApplicationIconImage:"),
                        image, objcMsgSend);
            }
            if (image != MemoryUtil.NULL) {
                invokePPV(image, sel_registerName("release"), objcMsgSend);
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Keep the platform default if Cocoa or the packaged image is unavailable.
        } finally {
            MemoryUtil.memFree(encoded);
        }
    }

    private static byte[] readResource(String resourcePath) {
        try (InputStream is = WindowIconLoader.class.getClassLoader().getResourceAsStream(resourcePath)) {
            return is == null ? null : is.readAllBytes();
        } catch (Exception e) {
            return null;
        }
    }
}
