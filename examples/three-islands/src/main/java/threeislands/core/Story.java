package threeislands.core;

import com.openggf.mods.ModMessages;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The story script, read from {@code text/story.txt}. A line {@code @name} starts a scene;
 * {@code Speaker: words} is dialogue and {@code > words} is narration. Each line also carries its
 * catalog message ID ({@code story.<scene>.<index>}) so {@link ModMessages} translates it live.
 */
public final class Story {
    /** One line of a scene; {@code speaker} is the stable speaker key (null for narration). */
    public record Line(String speaker, String text, TextRef ref) {
        public Line(String speaker, String text) {
            this(speaker, text, null);
        }

        public Line(String speaker, TextRef ref) {
            this(speaker, ref.fallback(), ref);
        }

        public String resolve(ModMessages messages) {
            return ref != null ? ref.format(messages) : text;
        }

        public String speakerDisplay(ModMessages messages) {
            if (speaker == null) return null;
            if ("Sister".equals(speaker) && messages != null) return messages.text("speaker.sister");
            return speaker;
        }
    }

    private final Map<String, List<Line>> scenes = new LinkedHashMap<>();

    public Story(byte[] script) {
        String current = null;
        int number = 0;
        for (String raw : new String(script, StandardCharsets.UTF_8).split("\n")) {
            number++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith("@")) {
                current = line.substring(1).strip();
                if (!current.matches("[a-z0-9_-]{1,40}") || scenes.containsKey(current)) {
                    throw new IllegalArgumentException("Bad or duplicate scene name on line " + number);
                }
                scenes.put(current, new ArrayList<>());
            } else if (current == null) {
                throw new IllegalArgumentException("Story text before any @scene on line " + number);
            } else if (line.startsWith(">")) {
                List<Line> list = scenes.get(current);
                String text = line.substring(1).strip();
                String id = "story." + current.replace('-', '_') + "." + list.size();
                list.add(new Line(null, text, TextRef.of(id, text)));
            } else {
                int colon = line.indexOf(':');
                if (colon <= 0 || colon > 16) throw new IllegalArgumentException("Expected 'Speaker: text' on line " + number);
                List<Line> list = scenes.get(current);
                String speaker = line.substring(0, colon).strip();
                String text = line.substring(colon + 1).strip();
                String id = "story." + current.replace('-', '_') + "." + list.size();
                list.add(new Line(speaker, text, TextRef.of(id, text)));
            }
        }
    }

    public boolean has(String scene) {
        return scenes.containsKey(scene) && !scenes.get(scene).isEmpty();
    }

    public List<Line> scene(String scene) {
        List<Line> lines = scenes.get(scene);
        return lines == null ? List.of() : List.copyOf(lines);
    }

    public List<String> names() {
        return List.copyOf(scenes.keySet());
    }
}
