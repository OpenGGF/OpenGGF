package com.openggf.game.internal;

import com.openggf.game.InitStep;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;

/** Selected real operations and native queue waits, retained without any open execution scope. */
public record NativeLevelLoadPlan(List<Section> sections, Supplier<Section> nextOperation,
                                  List<Section> tail, Runnable titlelessTerrainWaitServiced) {
    public NativeLevelLoadPlan {
        sections = List.copyOf(sections);
        Objects.requireNonNull(nextOperation, "nextOperation");
        tail = List.copyOf(tail);
    }

    public NativeLevelLoadPlan(List<Section> sections, Supplier<Section> nextOperation, List<Section> tail) {
        this(sections, nextOperation, tail, null);
    }

    public NativeLevelLoadPlan(List<Section> sections, Runnable titlelessTerrainWaitServiced) {
        this(sections, () -> null, List.of(), titlelessTerrainWaitServiced);
    }

    /** A live object walk can discover its next callback only after the previous one commits. */
    public Iterator<Section> operations() {
        return new Iterator<>() {
            private final Iterator<Section> headIt = sections.iterator();
            private final Iterator<Section> tailIt = tail.iterator();
            private boolean dynamicDone;
            private Section nextDynamic;

            @Override
            public boolean hasNext() {
                if (headIt.hasNext()) return true;
                if (!dynamicDone) {
                    if (nextDynamic == null) {
                        nextDynamic = nextOperation.get();
                        if (nextDynamic == null) dynamicDone = true;
                    }
                    if (!dynamicDone) return true;
                }
                return tailIt.hasNext();
            }

            @Override
            public Section next() {
                if (!hasNext()) throw new java.util.NoSuchElementException();
                if (headIt.hasNext()) return headIt.next();
                if (!dynamicDone) {
                    Section result = nextDynamic;
                    nextDynamic = null;
                    return result;
                }
                return tailIt.next();
            }
        };
    }

    public NativeLevelLoadPlan(List<Section> sections) {
        this(sections, () -> null, List.of(), null);
    }

    public record Section(NativeLevelLoadPhaseAdmission.Phase phase,
                          Supplier<NativeLevelLoadInputs> inputs,
                          BooleanSupplier ready, List<InitStep> prepare, List<InitStep> commit) {
        public Section {
            Objects.requireNonNull(ready, "ready");
            prepare = List.copyOf(prepare); commit = List.copyOf(commit);
            if (phase != null) Objects.requireNonNull(inputs, "inputs");
        }
        public static Section steps(List<InitStep> steps) {
            return new Section(null, null, () -> true, List.of(), steps);
        }
        public static Section waitFor(BooleanSupplier ready) {
            return new Section(null, null, ready, List.of(), List.of());
        }
    }
}
