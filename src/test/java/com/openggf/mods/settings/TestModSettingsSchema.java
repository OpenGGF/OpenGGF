package com.openggf.mods.settings;

import com.openggf.io.DirectoryAccess;
import com.openggf.io.ModAssetRoot;
import com.openggf.io.ModInputLimits;
import com.openggf.mods.scene.host.ModStorageFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TestModSettingsSchema {
    @TempDir Path root;

    private static final String SCHEMA = """
            {"formatVersion":1, "files":[{"name":"settings-demo.txt", "groups":[
              {"label":"Options","rows":[
                {"key":"mood","type":"choice","label":"Mood","options":["blue","green"],"default":"blue"},
                {"key":"light","type":"toggle","label":"Lights","default":false},
                {"key":"bars","type":"slider","label":"Bars","min":1,"max":8,"step":2,"default":3}
              ]}
            ]}]}
            """;

    private GroupedSettingsSchema read(String json) throws IOException {
        Path dir = root.resolve("project");
        Path file = dir.resolve(GroupedSettingsSchema.PATH);
        Files.createDirectories(file.getParent());
        Files.writeString(file, json);
        ModInputLimits limits = ModInputLimits.production();
        try (var assets = ModAssetRoot.snapshotDirectory(root, dir, limits, DirectoryAccess.TEST)) {
            return GroupedSettingsSchema.read(assets, limits);
        }
    }

    @Test void metadataCannotClaimAnOwnerEscapeItsFileOrIntroduceAmbiguousValues() throws Exception {
        assertEquals(1, read(SCHEMA).files().size());
        for (String invalid : new String[]{
                SCHEMA.replace("\"files\"", "\"owner\":\"another-mod\",\"files\""),
                SCHEMA.replace("settings-demo.txt", "../settings.txt"),
                SCHEMA.replace("settings-demo.txt", "progress.txt"),
                SCHEMA.replace("light\"", "mood\""),
                SCHEMA.replace("\"green\"", "\"blue\""),
                SCHEMA.replace("\"step\":2", "\"step\":0"),
                SCHEMA.replace("\"default\":false", "\"default\":0"),
                SCHEMA.replace("\"type\":\"toggle\"", "\"type\":\"button\""),
                SCHEMA.replace("\"label\":\"Lights\"", "\"label\":\"Lights\",\"label\":\"Other\""),
                SCHEMA + "{}"
        }) {
            assertThrows(IOException.class, () -> read(invalid), invalid);
        }
    }

    @Test void bindingsRequireIndependentKeysAndAdmitOnlyControlsTheHostCanCapture() throws Exception {
        String bound = SCHEMA.replace("\"type\":\"toggle\",\"label\":\"Lights\",\"default\":false",
                "\"type\":\"binding\",\"label\":\"Lights\",\"default\":\"K,-1,65,1\","
                        + "\"padKey\":\"button\",\"padDefault\":\"A,0,4,1\"");
        assertInstanceOf(GroupedSettingsSchema.Binding.class,
                read(bound).files().getFirst().groups().getFirst().rows().get(1).control());
        for (int key : new int[]{GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_LAST})
            read(bound.replace("K,-1,65,1", "K,-1," + key + ",1"));
        for (int key : new int[]{GLFW.GLFW_KEY_SPACE - 1, GLFW.GLFW_KEY_LAST + 1})
            assertThrows(IOException.class, () -> read(bound.replace("K,-1,65,1", "K,-1," + key + ",1")));
        for (String invalid : new String[]{"K,-1,65,1", "B,0,15,1", "A,0,6,1", "A,0,4,-1"})
            assertThrows(IOException.class, () -> read(bound.replace("A,0,4,1", invalid)), invalid);
        assertThrows(IOException.class, () -> read(bound.replace("\"button\"", "\"light\"")));
        assertThrows(IOException.class, () -> read(bound.replace("K,-1,65,1", "B,0,0,1")));
    }

    @Test void editsAreScopedPreserveUnknownKeysAndRejectCompetingSaves() throws Exception {
        var file = read(SCHEMA).files().getFirst();
        var rows = file.groups().getFirst().rows();
        var storage = ModStorageFactory.forOwner(root, "my-mod");
        var other = ModStorageFactory.forOwner(root, "other-mod");
        assertTrue(storage.write(file.name(), "formatVersion=1\nextra=a=b\n"));
        var draft = new GroupedSettingsDraft(storage, file);
        var stale = new GroupedSettingsDraft(storage, file);
        assertFalse(draft.dirty());
        draft.step(rows.get(0), -1);
        draft.step(rows.get(1), 1);
        draft.slide(rows.get(2), 1);
        assertTrue(draft.dirty());
        assertTrue(draft.save());
        assertFalse(draft.dirty());
        assertTrue(other.list().isEmpty());
        stale.step(rows.get(2), -1);
        assertFalse(stale.save());
        assertTrue(stale.dirty());
        assertEquals("formatVersion=1\nextra=a=b\nmood=green\nlight=true\nbars=8\n",
                storage.read(file.name()).orElseThrow());
        draft.reset(file.groups().getFirst());
        assertTrue(draft.save());
        assertEquals("blue", new GroupedSettingsDraft(storage, file).value(rows.getFirst()));
    }

    @Test void failedWriteLeavesTheDraftEditableForRetry() throws Exception {
        var file = read(SCHEMA).files().getFirst();
        var storage = ModStorageFactory.forOwner(root, "my-mod");
        var draft = new GroupedSettingsDraft(storage, file);
        draft.step(file.groups().getFirst().rows().getFirst(), 1);
        // A directory where the file should go prevents the atomic rename on every platform.
        Path blocked = Files.createDirectories(root.resolve("mods/my-mod").resolve(file.name()));
        assertFalse(draft.save());
        assertTrue(draft.dirty());
        Files.delete(blocked);
        assertTrue(draft.save());
        assertTrue(storage.read(file.name()).orElseThrow().contains("mood=green"));
    }

    @Test void badAndFutureSavesStayIntact() throws Exception {
        var file = read(SCHEMA).files().getFirst();
        var storage = ModStorageFactory.forOwner(root, "my-mod");
        for (String bad : new String[]{"formatVersion=2", "formatVersion=1\nmood=red",
                "formatVersion=1\nlight=0", "formatVersion=1\nbars=16",
                "formatVersion=1\nlight=false\nlight=true", "formatVersion=1\nunknown=" + "a".repeat(512)}) {
            assertTrue(storage.write(file.name(), bad));
            assertThrows(IllegalArgumentException.class, () -> new GroupedSettingsDraft(storage, file));
            assertEquals(bad, storage.read(file.name()).orElseThrow());
        }
        assertTrue(storage.writeBytes(file.name(), new byte[]{(byte) 0xff}));
        assertThrows(IllegalArgumentException.class, () -> new GroupedSettingsDraft(storage, file));
        assertArrayEquals(new byte[]{(byte) 0xff}, storage.readBytes(file.name()).orElseThrow());
    }
}
