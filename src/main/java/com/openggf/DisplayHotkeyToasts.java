package com.openggf;

import com.openggf.graphics.DisplayHotkeyNotice;
import com.openggf.graphics.shaderlib.DisplayShaderPresetRef;
import com.openggf.i18n.UiMessages;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Formats the startup driver warning and display hotkey toasts from the facts graphics
 * publishes, as complete catalog messages. The shader's file name is an exact value, never translated.
 * The last text is kept until the notice or the UI language changes, so a toast held on screen does not
 * reformat every frame.
 */
final class DisplayHotkeyToasts {
    private static final long DRIVER_WARNING_NANOS = TimeUnit.SECONDS.toNanos(8);
    private final LongSupplier clock;
    private String driverUpdate;
    private long firstShown;
    private DisplayHotkeyNotice lastNotice;
    private long lastRevision = -1;
    private String lastText;

    DisplayHotkeyToasts() { this(System::nanoTime); }

    DisplayHotkeyToasts(LongSupplier clock) { this.clock = clock; }

    void suggestIntelDriver(String version) {
        driverUpdate = version;
        firstShown = Long.MIN_VALUE;
        lastRevision = -1;
    }

    /** The toast for {@code notice}, or null when there is nothing to show. */
    String text(DisplayHotkeyNotice notice) {
        if (driverUpdate != null) {
            // A slow startup should not use up the warning before the first visible frame.
            long now = clock.getAsLong();
            if (firstShown == Long.MIN_VALUE) firstShown = now;
            if (notice != null || now - firstShown >= DRIVER_WARNING_NANOS) driverUpdate = null;
        }
        if (notice == null && driverUpdate == null) return null;
        long revision = UiMessages.revision();
        if (notice != lastNotice || revision != lastRevision) {
            lastNotice = notice;
            lastRevision = revision;
            lastText = notice == null
                    ? UiMessages.text("menu.display_toast.intel_driver", Map.of("version", driverUpdate))
                    : format(notice);
        }
        return lastText;
    }

    /** A special stage display by the name it has in the settings. */
    static String specialStage(String display) {
        return UiMessages.text("settings.value." + display);
    }

    static String format(DisplayHotkeyNotice notice) {
        return switch (notice) {
            case DisplayHotkeyNotice.Interpolation interpolation -> interpolation.enabled()
                    ? UiMessages.text("menu.display_toast.interpolation_on")
                    : UiMessages.text("menu.display_toast.interpolation_off");
            case DisplayHotkeyNotice.SpecialStage stage -> UiMessages.text("menu.display_toast.special_stage",
                    Map.of("display", specialStage(stage.display())));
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
