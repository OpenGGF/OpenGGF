package com.openggf.tools.modsdk;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TestGgfModCliCommands {
    @TempDir Path temp;

    @Test void initDispatchesWithPinnedFlags() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        Path output = temp.resolve("starter");
        assertEquals(0, GgfModCli.run(new String[]{"init", output.toString(),
                "--id", "starter-mod", "--package", "example.starter"}, new PrintStream(bytes)));
        assertTrue(output.resolve("pom.xml").toFile().isFile());
    }

    @Test void runCommandUsesDedicatedAuthorEntryAndCurrentClasspath() {
        var command = GgfModCli.engineCommand(temp);
        assertTrue(command.contains("--enable-native-access=ALL-UNNAMED"));
        assertTrue(command.stream().noneMatch(s -> s.startsWith("-Dggfmod.dev.modDir=")));
        assertTrue(command.contains(System.getProperty("java.class.path")));
        assertEquals("com.openggf.desktop.DesktopHost$AuthorRun", command.get(command.size()-2));
        assertEquals(temp.toAbsolutePath().normalize().toString(), command.getLast());
    }

    @Test void malformedCommandsFailWithoutThrowing() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(1, GgfModCli.run(new String[]{"convert", "art", "--image"}, new PrintStream(bytes)));
        assertTrue(bytes.toString().contains("ERROR"));
    }

    @Test void malformedMusicFlagFailsWithExactlyOneColonMessage() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int exit = GgfModCli.run(new String[]{"convert", "level", "--from-tmx", "map.tmx",
                "--palette", "palette.gpal", "--music", "no-colon-here",
                "--out", temp.resolve("music-malformed").toString()}, new PrintStream(bytes));
        assertEquals(1, exit);
        assertTrue(bytes.toString().contains("ERROR COMMAND_FAILED Mod key must contain exactly one colon"),
                bytes.toString());
    }

    @Test void artKeyDiscoveryDistinguishesTheSelectedStockGame() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(0, GgfModCli.run(new String[]{"art-keys", "--game", "s2"}, new PrintStream(bytes)));
        assertTrue(bytes.toString().lines().anyMatch("signpost"::equals));
        assertFalse(bytes.toString().lines().anyMatch("EndSign"::equals));
        bytes.reset();
        assertEquals(0, GgfModCli.run(new String[]{"art-keys", "--game", "s3k"}, new PrintStream(bytes)));
        assertTrue(bytes.toString().lines().anyMatch("EndSign"::equals));
        assertEquals(1, GgfModCli.run(new String[]{"art-keys", "--game", "bogus"}, new PrintStream(bytes)));
    }

    @Test void artKeysListsSonicCdCatalogueEntries() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertEquals(0, GgfModCli.run(new String[]{"art-keys", "--game", "scd"}, new PrintStream(bytes)));
        var keys = bytes.toString().lines().toList();
        assertTrue(keys.contains("cd.ring"), keys.toString());
        assertTrue(keys.stream().allMatch(key -> key.startsWith("cd.")), keys.toString());
    }

    @Test void engineExitCodesAreNormalizedToCliSuccessOrFailure() {
        assertEquals(0,GgfModCli.normalizeProcessExit(0));
        assertEquals(1,GgfModCli.normalizeProcessExit(2));
        assertEquals(1,GgfModCli.normalizeProcessExit(-1));
    }

    @Test void developmentLauncherRequestsMacFirstThreadWithoutAddingThatFlagOnOtherHosts() {
        assertTrue(GgfModCli.engineCommand(temp, "Mac OS X").contains("-XstartOnFirstThread"));
        assertFalse(GgfModCli.engineCommand(temp, "Linux").contains("-XstartOnFirstThread"));
        assertFalse(GgfModCli.engineCommand(temp, "Windows 11").contains("-XstartOnFirstThread"));
    }
}
