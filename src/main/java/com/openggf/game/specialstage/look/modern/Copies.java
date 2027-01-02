package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookKit;

import java.nio.FloatBuffer;
import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;

/**
 * A shape that is drawn many times over, every copy with its own few numbers.
 *
 * <p>The same amount goes to the graphics card every time, however few copies there are. A driver that is
 * asked for more than ever before may have to stop and find the memory, and that can cost a picture.</p>
 */
public final class Copies implements AutoCloseable {
    private final int array = glGenVertexArrays(), shape, numbers, vertices, each;
    private FloatBuffer upload;
    private int count;

    /**
     * {@code sizes} says how many floats each input of the shader takes for a point of the shape, and {@code eachSizes}
     * how many for a whole copy. A shape without points is four that the shader places itself. More copies than
     * there is {@code room} for are drawn as well; only the first such picture takes longer.
     */
    public Copies(int[] sizes, float[] points, int[] eachSizes, int room) {
        int floats = Arrays.stream(sizes).sum();
        vertices = floats == 0 ? 4 : points.length / floats;
        each = Arrays.stream(eachSizes).sum();
        upload = LookKit.floats(room * each);
        glBindVertexArray(array);
        shape = inputs(sizes, 0, 0);
        if (floats > 0) glBufferData(GL_ARRAY_BUFFER, LookKit.floats(points.length).put(points).flip(), GL_STATIC_DRAW);
        numbers = inputs(eachSizes, sizes.length, 1);
        glBindVertexArray(0);
    }

    private static int inputs(int[] sizes, int first, int divisor) {
        if (sizes.length == 0) return 0;
        int buffer = glGenBuffers(), stride = Arrays.stream(sizes).sum() * 4;
        long offset = 0;
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        for (int i = 0; i < sizes.length; i++) {
            glEnableVertexAttribArray(first + i);
            glVertexAttribPointer(first + i, sizes[i], GL_FLOAT, false, stride, offset);
            glVertexAttribDivisor(first + i, divisor);
            offset += sizes[i] * 4L;
        }
        return buffer;
    }

    /** The numbers of all the copies there are now, one copy after the other. */
    public Copies of(Floats list) {
        count = list.count / each;
        if (count == 0) return this;
        if (list.count > upload.capacity()) upload = LookKit.floats(Math.max(list.count, upload.capacity() * 2));
        upload.clear();
        upload.put(list.data, 0, list.count).rewind();
        glBindBuffer(GL_ARRAY_BUFFER, numbers);
        glBufferData(GL_ARRAY_BUFFER, upload, GL_STREAM_DRAW);
        return this;
    }

    public void draw(int mode) {
        if (count == 0) return;
        glBindVertexArray(array);
        glDrawArraysInstanced(mode, 0, vertices, count);
    }

    /** Draw a single one whose numbers are all 0. */
    public void rehearse(int mode) {
        of(new Floats().add(new double[each])).draw(mode);
    }

    @Override public void close() {
        glDeleteVertexArrays(array);
        if (shape != 0) glDeleteBuffers(shape);
        glDeleteBuffers(numbers);
    }
}
