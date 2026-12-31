package com.openggf.game.sonic2.specialstage.look.modern;

import java.util.Arrays;

/** A growing list of floats for one draw call's vertices or instances. */
final class Floats {
    float[] data = new float[1024];
    int count;

    Floats clear() {
        count = 0;
        return this;
    }

    Floats add(double... values) {
        if (count + values.length > data.length) data = Arrays.copyOf(data, Math.max(data.length * 2, count + values.length));
        for (double value : values) data[count++] = (float) value;
        return this;
    }

    float[] trimmed() {
        return Arrays.copyOf(data, count);
    }
}
