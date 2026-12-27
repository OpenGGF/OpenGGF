package com.openggf.desktop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.function.LongFunction;

/** Only a local X server with a live Xvfb lock owner is positive evidence. */
final class X11Display {
    private X11Display() { }

    static boolean isVirtual(Function<String, String> environment) {
        return isXvfb(environment.apply("DISPLAY"), Path.of("/tmp"), pid -> ProcessHandle.of(pid)
                .flatMap(process -> process.info().command()).orElse(null));
    }

    static boolean isXvfb(String display, Path lockDirectory, LongFunction<String> executable) {
        // High display numbers, software rendering and generic monitor names also occur on real desktops.
        if (display == null || !display.matches(":[0-9]+(\\.[0-9]+)?")) return false;
        String number = display.substring(1).split("\\.")[0];
        Path lock = lockDirectory.resolve(".X" + number + "-lock");
        if (!Files.isRegularFile(lock, LinkOption.NOFOLLOW_LINKS)) return false;
        try (var input = Files.newInputStream(lock, LinkOption.NOFOLLOW_LINKS)) {
            String pid = new String(input.readNBytes(32), java.nio.charset.StandardCharsets.US_ASCII).strip();
            if (!pid.matches("[1-9][0-9]{0,9}")) return false;
            String command = executable.apply(Long.parseLong(pid));
            return command != null && Path.of(command).getFileName().toString().equals("Xvfb");
        } catch (IOException unavailable) {
            // Xwayland, remote servers and restricted desktops may have no readable lock.
            return false;
        }
    }
}
