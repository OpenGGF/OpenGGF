package com.openggf;

import com.openggf.graphics.DisplayHotkeyNotice;
import com.openggf.graphics.shaderlib.DisplayShaderPresetRef;
import com.openggf.i18n.UiMessages;

import java.util.Map;

/**
 * Formats the display hotkey toasts (interpolation, colour profile, shader) from the facts graphics
 * publishes, as complete catalog messages. The shader's file name is an exact value, never translated.
 * The last text is kept until the notice or the UI language changes, so a toast held on screen does not
 * reformat every frame.
 */
final class DisplayHotkeyToasts {
    private DisplayHotkeyNotice lastNotice;
    private long lastRevision = -1;
    private String lastText;

    /** The toast for {@code notice}, or null when there is nothing to show. */
    String text(DisplayHotkeyNotice notice) {
        if (notice == null) return null;
        long revision = UiMessages.revision();
        if (notice != lastNotice || revision != lastRevision) {
            lastNotice = notice;
            lastRevision = revision;
            lastText = format(notice);
        }
        return lastText;
    }

    static String format(DisplayHotkeyNotice notice) {
        return switch (notice) {
            case DisplayHotkeyNotice.Interpolation interpolation -> interpolation.enabled()
                    ? UiMessages.text("menu.display_toast.interpolation_on")
                    : UiMessages.text("menu.display_toast.interpolation_off");
            case DisplayHotkeyNotice.ColorProfile color -> switch (color.profile()) {
                case RAW_RGB -> UiMessages.text("menu.display_toast.colour_raw_rgb");
                case MD_ANALOG -> UiMessages.text("menu.display_toast.colour_md_analog");
                case NTSC_SOFT -> UiMessages.text("menu.display_toast.colour_ntsc_soft");
            };
            case DisplayHotkeyNotice.Shader shader -> shader.ref().kind() == DisplayShaderPresetRef.Kind.OFF
                    ? UiMessages.text(shader.failed() ? "menu.display_toast.shader_off_failed" : "menu.display_toast.shader_off")
                    : UiMessages.text(shader.failed() ? "menu.display_toast.shader_failed" : "menu.display_toast.shader",
                            Map.of("name", shader.ref().shortLabel()));
        };
    }
}
