package com.openggf.mods.catalogue;

import com.openggf.mods.SemanticVersion;
import com.openggf.mods.catalogue.ModCatalogue.Official;
import com.openggf.mods.catalogue.ModCatalogue.Release;
import com.openggf.version.AppVersion;
import com.openggf.version.BuildIdentity;

import java.util.Locale;
import java.util.regex.Pattern;

/** The OpenGGF build and platform which decide whether an official mod can run here. */
record CatalogueDevice(SemanticVersion engine, String platform) {
    private static final Pattern DEVELOPMENT = Pattern.compile("([0-9]+)\\.([0-9]+)\\.prerelease");
    /** A second release on one day, such as 0.8.20261227.1, runs what the first one does. */
    private static final Pattern SAME_DAY = Pattern.compile("([0-9]+\\.[0-9]+\\.[0-9]{8})\\.[0-9]+");

    CatalogueDevice {
        if (!Official.PLATFORMS.contains(platform)) throw new IllegalArgumentException("Unknown platform " + platform);
    }

    static CatalogueDevice current() {
        return new CatalogueDevice(engine(AppVersion.engineBuild().baseVersion()), platform(
                System.getProperty("java.vm.name", ""), System.getProperty("org.graalvm.nativeimage.imagecode") != null,
                System.getProperty("os.name", "")));
    }

    /** A development build counts as newer than every release of its line. An unknown one runs no official mods. */
    static SemanticVersion engine(String version) {
        if (version.endsWith(BuildIdentity.MARKET_TEST))
            version = version.substring(0, version.length() - BuildIdentity.MARKET_TEST.length());
        var development = DEVELOPMENT.matcher(version);
        if (development.matches()) return new SemanticVersion(Integer.parseInt(development.group(1)),
                Integer.parseInt(development.group(2)), Integer.MAX_VALUE);
        try {
            var sameDay = SAME_DAY.matcher(version);
            return SemanticVersion.parse(sameDay.matches() ? sameDay.group(1) : version);
        } catch (IllegalArgumentException unknown) {
            return new SemanticVersion(0, 0, 0);
        }
    }

    static String platform(String vm, boolean nativeImage, String system) {
        if (vm.equals("Dalvik")) return "android";
        if (!nativeImage) return "java";
        String name = system.toLowerCase(Locale.ROOT);
        return name.startsWith("windows") ? "windows" : name.startsWith("mac") ? "macos" : "linux";
    }

    boolean newEnough(Official official) {
        return engine.compareTo(SemanticVersion.parse(official.minimumEngine())) >= 0;
    }

    boolean runs(ModCatalogue list, Release release) {
        Official official = list.official(release);
        return CatalogueClient.compatible(release)
                && (official == null || newEnough(official) && !official.unavailable().containsKey(platform));
    }
}
