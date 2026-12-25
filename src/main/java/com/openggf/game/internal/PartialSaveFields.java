package com.openggf.game.internal;

import com.openggf.game.save.SaveReason;

import java.util.Set;

/** Engine-owned fields a partial write updates in the preceding record. An empty set requests a full save. */
public interface PartialSaveFields {
    Set<String> partialFields(SaveReason reason);
}
