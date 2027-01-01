package com.openggf.game.specialstage.look.modern;

import java.util.Arrays;

/** A growing list of floats for one draw call's vertices or instances. */
public final class Floats {
    float[] data = new float[1024];
    int count;

    public boolean empty() { return count == 0; }

    public Floats clear() {
        count = 0;
        return this;
    }

    public Floats add(double... values) {
        if (count + values.length > data.length) data = Arrays.copyOf(data, Math.max(data.length * 2, count + values.length));
        for (double value : values) data[count++] = (float) value;
        return this;
    }

    public float[] trimmed() {
        return Arrays.copyOf(data, count);
    }
}
