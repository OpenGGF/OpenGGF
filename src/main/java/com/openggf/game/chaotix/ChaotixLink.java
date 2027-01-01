package com.openggf.game.chaotix;

import java.util.function.IntUnaryOperator;

/** Raw tension of the linked pair, before either character's response. */
record ChaotixLink(int start, int cap, IntUnaryOperator force) {
    record Result(int distance, int marker) {}

    int tension(Result result) {
        return result.marker == 0 ? 0 : force.applyAsInt(result.distance);
    }

    // loc_891370 sums the segments. sub_891BDA writes back the capped distance and a
    // sentinel. Below the cap, the marker holds the magnitude before the final left shift.
    Result resolve(int first, int middle, int last) {
        int distance = (first + middle + last) & 0xFFFF;
        if ((short) (distance - start) < 0) {
            return new Result(distance, 0);
        }
        if (distance >= cap) {
            return new Result(cap, 0xFFFF);
        }
        return new Result(distance, force.applyAsInt(distance) >> 3);
    }
}
