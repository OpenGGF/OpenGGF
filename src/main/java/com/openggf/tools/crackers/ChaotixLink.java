package com.openggf.tools.crackers;

import java.io.BufferedReader;
import java.io.IOException;

/** Compare ChaotixLinkProbe's end-of-input observations with the selected 32X image (#1741). */
record ChaotixLink(LinkedCartridge.PullTable pull) {
    record Result(int distance, int marker) {}
    record Comparison(int samples, int segmented, int capped) {}

    // loc_891370 sums the segments. sub_891BDA writes back the capped distance and a
    // sentinel. Below the cap, the marker holds the magnitude before the final left shift.
    Result resolve(int first, int middle, int last) {
        int distance = (first + middle + last) & 0xFFFF;
        if ((short) (distance - pull.start()) < 0) {
            return new Result(distance, 0);
        }
        if (distance >= pull.cap()) {
            return new Result(pull.cap(), 0xFFFF);
        }
        return new Result(distance, pull.at(distance) >> 3);
    }

    Comparison compare(BufferedReader rows, String sha1) throws IOException {
        if (!("segments distance marker " + sha1).equals(rows.readLine())) {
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
                var actual = resolve(first, middle, last);
                var expected = new Result(word(fields[3]), word(fields[4]));
                if (!actual.equals(expected)) {
                    throw new IOException("Link sample %d expected %s, calculated %s"
                            .formatted(samples, expected, actual));
                }
                if (middle != 0 || last != 0) {
                    segmented++;
                }
                if (actual.marker == 0xFFFF) {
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

    private static int word(String value) {
        int number = Integer.parseInt(value);
        if (number < 0 || number > 0xFFFF) {
            throw new NumberFormatException("Expected unsigned word");
        }
        return number;
    }
}
