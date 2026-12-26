package com.openggf.android;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModPackagePickerTest {
    @Test void lateDismissalCannotFinishTheNextImport() {
        var picker = new ModPackagePicker();
        var first = picker.begin();
        assertTrue(first.result().cancel(false));
        var next = picker.begin();

        picker.finish(first.code(), null, null);
        assertFalse(next.result().isDone());

        picker.finish(next.code(), null, null);
        assertTrue(next.result().isDone());
        assertNull(next.result().join());
        assertTrue(first.result().isCancelled());
    }
}
