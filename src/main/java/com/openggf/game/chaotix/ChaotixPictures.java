package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;
import com.openggf.data.RomFingerprint;
import com.openggf.game.chaotix.ChaotixSprites.Actor;
import com.openggf.game.chaotix.ChaotixSprites.Scene;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;

import static com.openggf.game.chaotix.ChaotixInspector.word;

/** Standalone comparison with observed drawables. No gameplay state or replay input. */
final class ChaotixPictures {
    private static final int[] NO_EXTRA = {};
    private final ChaotixSprites sprites;
    private int stages, samples, submitted;
    private int tick = -1;
    private int draw = -1;

    ChaotixPictures(RomByteReader rom) {
        sprites = new ChaotixSprites(rom);
    }

    String compare(BufferedReader rows) throws IOException {
        String line;
        while ((line = rows.readLine()) != null) {
            String[] fields = line.split(" ", -1);
            try {
                switch (fields[0]) {
                    case "stage" -> start(fields);
                    case "end" -> {
                        if (fields.length != 3 || draw < 0 || samples != word(fields[1])
                                || submitted != word(fields[2]) || rows.readLine() != null) {
                            throw new IOException("Invalid sprite observation totals");
                        }
                        int held = samples - submitted;
                        return "Matched %d indexed pictures in %d %s, %d %s without a new draw%n"
                                .formatted(submitted, stages, stages == 1 ? "stage" : "stages",
                                        held, held == 1 ? "poll" : "polls");
                    }
                    default -> check(fields);
                }
            } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
                throw new IOException("Invalid sprite observations after sample " + samples, e);
            }
        }
        throw new IOException("Truncated sprite observations");
    }

    private void start(String[] fields) throws IOException {
        if (fields.length != 5 || (stages != 0 && draw < 0)) throw new IOException("Invalid sprite stage");
        int height = word(fields[4]);
        if (height != 224 && height != 240) throw new IOException("Invalid sprite height");
        sprites.begin(new ChaotixMap.Stage(word(fields[1]), word(fields[2]), word(fields[3])), height);
        stages++;
        tick = draw = -1;
    }

    private void check(String[] fields) throws IOException {
        if (stages == 0 || fields.length < 14) throw new IOException("Expected sprite stage and drawables");
        int turn = word(fields[1]), input = word(fields[2]), poll = word(fields[3]);
        boolean held = fields[0].equals("held");
        if (tick >= 0 && poll != ((tick + 1) & 0xFFFF)) throw new IOException("Missing poll after " + tick);
        if (held ? turn != draw : draw >= 0 && turn != ((draw + 1) & 0xFFFF)) {
            throw new IOException("Invalid draw sequence at input " + input);
        }
        Scene scene = scene(fields);
        if (!held) {
            String actual = RomFingerprint.of(sprites.draw(scene, turn)).sha1Hex();
            if (!fields[0].equals(actual)) {
                throw new IOException("Input %d, poll %d, draw %d expected %s, calculated %s"
                        .formatted(input, poll, turn, fields[0], actual));
            }
            submitted++;
        }
        tick = poll;
        draw = turn;
        samples++;
    }

    static Scene scene(String[] fields) {
        int count = word(fields[13]);
        if (count > 512) throw new IllegalArgumentException("Too many drawables");
        var actors = new ArrayList<Actor>(count);
        int cursor = 14;
        for (int i = 0; i < count; i++) {
            int layer = octet(fields[cursor++]);
            int x = word(fields[cursor++]), y = word(fields[cursor++]);
            int sprite = Integer.parseInt(fields[cursor++]);
            int animation = word(fields[cursor++]);
            int sx = word(fields[cursor++]), sy = word(fields[cursor++]);
            int length = switch (sprite >>> 8) {
                case 2 -> 2;
                case 3 -> (animation & 7) * 2;
                case 4 -> 3;
                default -> 0;
            };
            if ((sprite & 0xFF0000) == 0xFF0000) {
                do {
                    if (length >= 32) throw new IllegalArgumentException("Unterminated generated mapping");
                    length += 2;
                } while ((word(fields[cursor + length - 1]) & 128) == 0);
            }
            int[] extra = length == 0 ? NO_EXTRA : new int[length];
            for (int n = 0; n < length; n++) extra[n] = word(fields[cursor + n]);
            actors.add(new Actor(layer, x, y, sprite, animation, sx, sy, extra));
            cursor += length;
        }
        if (cursor != fields.length) throw new IllegalArgumentException("Trailing sprite data");
        int first = word(fields[6]), second = word(fields[7]);
        if (((first | second) & ~28) != 0) throw new IllegalArgumentException("Invalid character index");
        int score = Integer.parseInt(fields[8]);
        if (score < 0) throw new IllegalArgumentException("Invalid score");
        var hud = new ChaotixHud(score, word(fields[9]), word(fields[10]),
                word(fields[11]), octet(fields[12]));
        return new Scene(word(fields[4]), word(fields[5]), first / 4, second / 4, hud, actors);
    }

    private static int octet(String field) {
        int value = word(field);
        if (value > 255) throw new IllegalArgumentException("Invalid sprite byte");
        return value;
    }
}
