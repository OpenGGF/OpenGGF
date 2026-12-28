package com.openggf.game.internal;

import com.openggf.game.save.RuntimeSaveContext;
import com.openggf.game.save.SaveReason;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Engine-owned fields a partial write updates in the preceding record. An empty set requests a full save. */
public interface PartialSaveFields {
    Set<String> partialFields(SaveReason reason);

    /** Freeze the decision inputs on the gameplay thread. The writer supplies the last valid slot. */
    default Update updateFor(SaveReason reason, RuntimeSaveContext context) {
        return Update.only(partialFields(reason));
    }

    record Update(Set<String> fields, Predicate<Map<String, Object>> usePartial) {
        public Update {
            fields = Set.copyOf(fields);
        }

        public static Update only(Set<String> fields) {
            return new Update(fields, previous -> true);
        }
    }
}
