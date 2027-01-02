package com.openggf.desktop.update;

import com.openggf.desktop.DesktopProcess;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Resolve the code that actually started this process. The working directory may hold someone else's game. */
enum DesktopPackage {
    WINDOWS("OpenGGF-windows.zip", "OpenGGF.exe"),
    LINUX("OpenGGF-linux.tar.gz", "OpenGGF"),
    ARM("OpenGGF-linux-arm64.zip", "OpenGGF"),
    MAC("OpenGGF-macos.zip", "OpenGGF.app/Contents/MacOS/OpenGGF.bin"),
    JAR("OpenGGF-universal.jar", "OpenGGF-universal.jar");

    final String asset;
    final String program;

    DesktopPackage(String asset, String program) {
        this.asset = asset;
        this.program = program;
    }

    record Installation(DesktopPackage kind, Path root) {
        Path program() { return root.resolve(kind.program); }
    }

    static Installation running() throws IOException {
        boolean nativeImage = System.getProperty("org.graalvm.nativeimage.imagecode") != null;
        Path code;
        if (nativeImage) {
            code = Path.of(DesktopProcess.command());
        } else {
            var source = DesktopPackage.class.getProtectionDomain().getCodeSource();
            if (source == null || source.getLocation() == null) return null;
            try {
                code = Path.of(source.getLocation().toURI());
            } catch (URISyntaxException | IllegalArgumentException unavailable) {
                return null;
            }
        }
        if (!code.isAbsolute() || !Files.isRegularFile(code, NOFOLLOW_LINKS)) return null;
        return locate(code.toRealPath(), nativeImage, System.getProperty("os.name"), System.getProperty("os.arch"));
    }

    static Installation locate(Path code, boolean nativeImage, String os, String arch) {
        String system = os.toLowerCase(Locale.ROOT);
        boolean arm = arch.equals("aarch64") || arch.equals("arm64");
        boolean x64 = arch.equals("amd64") || arch.equals("x86_64");
        DesktopPackage kind;
        if (!nativeImage) kind = JAR;
        else if (system.startsWith("windows") && x64) kind = WINDOWS;
        else if (system.startsWith("linux") && (x64 || arm)) kind = arm ? ARM : LINUX;
        else if (system.startsWith("mac") && arm) kind = MAC;
        else return null;
        if (!code.endsWith(kind.program)) return null;
        Path root = code;
        for (int i = 0; i < Path.of(kind.program).getNameCount(); i++) root = root.getParent();
        return root == null || root.getParent() == null ? null : new Installation(kind, root);
    }
}
