package com.openggf.game.chaotix;

import com.openggf.data.RomByteReader;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashSet;
import java.util.function.IntUnaryOperator;

/** Checks for the verified retail cartridges supplied to CrackersProbe (#1741). */
public final class ChaotixInspector {
    private final ChaotixLink link;

    public ChaotixInspector(int start, int cap, IntUnaryOperator force) {
        this.link = new ChaotixLink(start, cap, force);
    }

    public static String describe(RomByteReader rom) throws IOException {
        int selections = 0;
        var foregrounds = new HashSet<String>();
        for (int attraction = 0; attraction < 5; attraction++) {
            for (int level = 1; level <= 5; level++) {
                for (int time = 0; time <= 6; time += 2) {
                    var stage = new ChaotixMap.Stage(attraction, level, time);
                    foregrounds.add(ChaotixMap.read(rom, stage).fingerprint());
                    selections++;
                }
            }
        }
        return "Attraction collision maps: %d selections, %d distinct foregrounds including shape banks%n"
                .formatted(selections, foregrounds.size());
    }

    private record Comparison(int samples, int segmented, int capped) {}

    public String check(RomByteReader rom, BufferedReader rows, String sha1) throws IOException {
        String header = rows.readLine();
        if (("chaotix-play-v1 " + sha1).equals(header)) {
            return new ChaotixReplay(new ChaotixIsland(rom, link)).compare(rows);
        }
        if (("chaotix-contacts-v1 " + sha1).equals(header)) {
            return new ChaotixContacts(rom, link).compare(rows);
        }
        if (("chaotix-sprites-v1 " + sha1).equals(header)) {
            return new ChaotixPictures(rom).compare(rows);
        }
        var result = compare(rows, sha1, header);
        return "Matched %d link samples, %d segmented, %d capped%n"
                .formatted(result.samples(), result.segmented(), result.capped());
    }

    private Comparison compare(BufferedReader rows, String sha1, String header) throws IOException {
        if (!("segments distance marker " + sha1).equals(header)) {
            throw new IOException("Expected ChaotixLinkProbe observations for this revision");
        }
        int samples = 0;
        int segmented = 0;
        int capped = 0;
        String line;
        while ((line = rows.readLine()) != null) {
            samples++;
            String[] fields = line.split(" ", -1);
            if (fields.length != 5) {
                throw new IOException("Expected five fields for link sample " + samples);
            }
            try {
                int first = word(fields[0]);
                int middle = word(fields[1]);
                int last = word(fields[2]);
                var actual = link.resolve(first, middle, last);
                var expected = new ChaotixLink.Result(word(fields[3]), word(fields[4]));
                if (!actual.equals(expected)) {
                    throw new IOException("Link sample %d expected %s, calculated %s"
                            .formatted(samples, expected, actual));
                }
                if (middle != 0 || last != 0) {
                    segmented++;
                }
                if (actual.marker() == 0xFFFF) {
                    capped++;
                }
            } catch (NumberFormatException e) {
                throw new IOException("Invalid input for link sample " + samples, e);
            }
        }
        if (samples == 0) {
            throw new IOException("No link samples recorded");
        }
        return new Comparison(samples, segmented, capped);
    }

    static int word(String value) {
        int number = Integer.parseInt(value);
        if (number < 0 || number > 0xFFFF) {
            throw new NumberFormatException("Expected unsigned word");
        }
        return number;
    }
}
