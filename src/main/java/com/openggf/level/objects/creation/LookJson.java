package com.openggf.level.objects.creation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.util.*;

/** Bounded before decoding. Three bytes per changed pixel, big-endian, no source pixels. */
public final class LookJson {
    private LookJson() { }

    public static ObjectNode write(LookSet looks) {
        var root = JsonNodeFactory.instance.objectNode();
        looks.entries().forEach((key, look) -> {
            var node = root.putObject(key);
            if (look.colors() != null) {
                var colors = node.putArray("colors");
                for (int color : look.colors().colors()) colors.add(color);
            }
            var poses = node.putArray("poses");
            look.poses().forEach((frame, pose) -> {
                byte[] bytes = new byte[pose.changes().size() * 3];
                int i = 0;
                for (int pixel : pose.changes()) {
                    bytes[i++] = (byte)(pixel >> 16);
                    bytes[i++] = (byte)(pixel >> 8);
                    bytes[i++] = (byte)pixel;
                }
                poses.addObject().put("frame", frame).put("x", pose.x()).put("y", pose.y())
                        .put("width", pose.width()).put("height", pose.height()).put("hash", pose.hash())
                        .put("changes", Base64.getEncoder().encodeToString(bytes));
            });
        });
        return root;
    }

    public static LookSet parse(JsonNode root) throws IOException {
        require(root.isObject() && root.size() <= 64);
        var looks = new TreeMap<String, LookSet.Look>();
        int remaining = LookSet.MAX_PIXELS, frames = LookSet.MAX_POSES;
        try {
            for (var entry : root.properties()) {
                var node = entry.getValue();
                require(node.isObject() && node.size() == (node.has("colors") ? 2 : 1));
                CreationPalette palette = null;
                if (node.has("colors")) {
                    var colors = node.get("colors");
                    require(colors.isArray() && colors.size() == 16);
                    int[] values = new int[16];
                    for (int i = 0; i < 16; i++) values[i] = integer(colors.get(i));
                    palette = new CreationPalette("Look", values);
                }
                var list = node.path("poses");
                require(list.isArray() && list.size() <= 256 && (frames -= list.size()) >= 0);
                var poses = new TreeMap<Integer, LookSet.Pose>();
                for (var p : list) {
                    require(p.isObject() && p.size() == 7 && p.path("changes").isTextual() && p.path("hash").isTextual());
                    String encoded = p.get("changes").textValue();
                    require(encoded.length() % 4 == 0 && encoded.length() <= 65536
                            && (remaining -= encoded.length() / 4) >= 0);
                    byte[] bytes = Base64.getDecoder().decode(encoded);
                    require(bytes.length % 3 == 0);
                    var changes = new ArrayList<Integer>(bytes.length / 3);
                    for (int i = 0; i < bytes.length; i += 3)
                        changes.add((bytes[i] & 255) << 16 | (bytes[i+1] & 255) << 8 | bytes[i+2] & 255);
                    var pose = new LookSet.Pose(integer(p.path("x")), integer(p.path("y")), integer(p.path("width")),
                            integer(p.path("height")), p.get("hash").textValue(), changes);
                    require(poses.put(integer(p.path("frame")), pose) == null);
                }
                looks.put(entry.getKey(), new LookSet.Look(poses, palette));
            }
            return new LookSet(looks);
        } catch (IllegalArgumentException bad) {
            throw new IOException("Invalid sprite look", bad);
        }
    }

    private static int integer(JsonNode node) throws IOException {
        require(node.isIntegralNumber() && node.canConvertToInt());
        return node.intValue();
    }
    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid sprite look");
    }
}
