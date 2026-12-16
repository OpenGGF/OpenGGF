package com.openggf.game.rewind;

import com.openggf.platform.Records;

import com.openggf.game.rewind.snapshot.GenericObjectSnapshot;
import com.openggf.game.rewind.snapshot.LevelSnapshot;
import com.openggf.game.rewind.snapshot.ObjectManagerSnapshot;
import com.openggf.game.rewind.schema.RewindObjectStateBlob;
import com.openggf.level.Pattern;
import com.openggf.level.Palette;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Reusable per-key diff helper for {@link CompositeSnapshot} comparisons.
 *
 * <p>Walks records, primitive arrays, object arrays, lists, and maps recursively
 * and emits path-based diff strings ("oscillation.lastFrame: A=1140 B=1200") for
 * each differing leaf. Capped at 20 diff lines per key to keep output bounded.
 *
 * <p>Custom comparators for {@code level} and {@code object-manager} keys
 * skip restore-side cosmetic divergence (epoch counter, peak slot count, dirty
 * flags) that is independent of replay correctness. Originally extracted from
 * the test-scope {@code RewindBenchmark} helpers so torture tests can reuse them.
 */
public final class RewindSnapshotDiff {

    private RewindSnapshotDiff() {}

    /**
     * Returns a list of human-readable mismatch strings for a single key, or
     * an empty list if the values agree under the key's content-equality rule.
     */
    public static List<String> diffKey(String key, Object av, Object bv) {
        List<String> diffs = new ArrayList<>();
        if (av == null && bv == null) return diffs;
        if (av == null || bv == null) {
            diffs.add(key + ": A=" + av + " B=" + bv);
            return diffs;
        }
        if (keyEquals(key, av, bv)) return diffs;
        if ("object-manager".equals(key)) {
            collectObjectManagerDiffs(key, av, bv, diffs);
        } else {
            collectDiffs(key, av, bv, diffs);
        }
        if (diffs.isEmpty()) {
            throw new IllegalStateException("Snapshot mismatch had no inspectable difference: " + key);
        }
        return diffs;
    }

    /**
     * Object-manager diff: compares slots / childSpawns / dynamicObjects by
     * captured identity rather than list position. The {@code activeObjects}
     * IdentityHashMap that backs {@code slots()} has unspecified iteration
     * order, so two captures of the same logical state may produce slot lists
     * in different order. Active entries use slots; dynamics use stable object ids.
     */
    private static void collectObjectManagerDiffs(String path, Object av, Object bv,
                                                    List<String> diffs) {
        if (!(av instanceof ObjectManagerSnapshot oa)
                || !(bv instanceof ObjectManagerSnapshot ob)) {
            collectDiffs(path, av, bv, diffs);
            return;
        }
        if (!Arrays.equals(oa.overflowUsedSlotsBits(), ob.overflowUsedSlotsBits())) {
            collectUsedSlotBitDiffs(path + ".overflowUsedSlotsBits",
                    oa.overflowUsedSlotsBits(), ob.overflowUsedSlotsBits(), diffs);
        }
        if (!oa.pendingAnimationSteps().equals(ob.pendingAnimationSteps())) {
            diffs.add(path + ".pendingAnimationSteps: A=" + oa.pendingAnimationSteps()
                    + " B=" + ob.pendingAnimationSteps());
        }
        if (!Arrays.equals(oa.usedSlotsBits(), ob.usedSlotsBits())) {
            diffs.add(path + ".usedSlotsBits differs");
            collectUsedSlotBitDiffs(path + ".usedSlotsBits", oa.usedSlotsBits(), ob.usedSlotsBits(), diffs);
        }
        if (oa.frameCounter() != ob.frameCounter()) {
            diffs.add(path + ".frameCounter: A=" + oa.frameCounter() + " B=" + ob.frameCounter());
        }
        if (oa.vblaCounter() != ob.vblaCounter()) {
            diffs.add(path + ".vblaCounter: A=" + oa.vblaCounter() + " B=" + ob.vblaCounter());
        }
        Map<Integer, ObjectManagerSnapshot.PerSlotEntry> aBySlot = new HashMap<>();
        for (var e : oa.slots()) aBySlot.put(e.slotIndex(), e);
        Map<Integer, ObjectManagerSnapshot.PerSlotEntry> bBySlot = new HashMap<>();
        for (var e : ob.slots()) bBySlot.put(e.slotIndex(), e);
        if (aBySlot.size() != oa.slots().size() || bBySlot.size() != ob.slots().size()) {
            diffs.add(path + ".slots: duplicate slotIndex detected");
        }
        java.util.Set<Integer> allSlots = new java.util.TreeSet<>();
        allSlots.addAll(aBySlot.keySet());
        allSlots.addAll(bBySlot.keySet());
        for (int slotIdx : allSlots) {
            if (diffs.size() >= 20) break;
            var ea = aBySlot.get(slotIdx);
            var eb = bBySlot.get(slotIdx);
            if (ea == null) {
                diffs.add(path + ".slot[" + slotIdx + "] missing in A (B="
                        + (eb.spawn() == null ? "<null>" : eb.spawn()) + ")");
                continue;
            }
            if (eb == null) {
                diffs.add(path + ".slot[" + slotIdx + "] missing in B (A="
                        + (ea.spawn() == null ? "<null>" : ea.spawn()) + ")");
                continue;
            }
            if (ea.spawn() != eb.spawn()) {
                diffs.add(path + ".slot[" + slotIdx + "].spawn ref differs");
            }
            if (!fieldContentEqual(ea.state(), eb.state())) {
                collectDiffs(path + ".slot[" + slotIdx + "].state",
                        ea.state(), eb.state(), diffs);
            }
        }
        // Compare childSpawns by parentSpawn identity (IdentityHashMap-backed)
        Map<com.openggf.level.objects.ObjectSpawn, int[]> aChild = new java.util.IdentityHashMap<>();
        for (var ce : oa.childSpawns()) aChild.put(ce.parentSpawn(), ce.reservedSlots());
        Map<com.openggf.level.objects.ObjectSpawn, int[]> bChild = new java.util.IdentityHashMap<>();
        for (var ce : ob.childSpawns()) bChild.put(ce.parentSpawn(), ce.reservedSlots());
        if (aChild.size() != bChild.size()) {
            diffs.add(path + ".childSpawns count: A=" + aChild.size() + " B=" + bChild.size());
        }
        for (var p : aChild.keySet()) {
            int[] av2 = aChild.get(p);
            int[] bv2 = bChild.get(p);
            if (bv2 == null) {
                diffs.add(path + ".childSpawns[" + p + "] missing in B");
                continue;
            }
            if (!Arrays.equals(av2, bv2)) {
                diffs.add(path + ".childSpawns[" + p + "].reservedSlots differs");
            }
        }
        // Multiple persistent visuals can share a fixed SST slot (for example,
        // the dormant insta-shield and active elemental shield). Restore defers
        // player-bound visuals, so their insertion order can change. Pair every
        // captured identity, retaining slot and all other fields as compared state.
        Map<Object, ObjectManagerSnapshot.DynamicObjectEntry> aDyn = indexDynamicObjects(oa);
        Map<Object, ObjectManagerSnapshot.DynamicObjectEntry> bDyn = indexDynamicObjects(ob);
        if (aDyn.size() != oa.dynamicObjects().size()
                || bDyn.size() != ob.dynamicObjects().size()) {
            diffs.add(path + ".dynamicObjects: duplicate object identity detected");
        }
        java.util.Set<Object> allDynamicIds = new java.util.LinkedHashSet<>(aDyn.keySet());
        allDynamicIds.addAll(bDyn.keySet());
        for (Object id : allDynamicIds) {
            if (diffs.size() >= 20) break;
            var ea = aDyn.get(id);
            var eb = bDyn.get(id);
            int slot = ea != null ? ea.slotIndex() : eb.slotIndex();
            String entryPath = path + ".dynamic[" + slot + "][" + id + "]";
            if (ea == null) {
                diffs.add(entryPath + " missing in A (B=" + eb + ")");
            } else if (eb == null) {
                diffs.add(entryPath + " missing in B (A=" + ea + ")");
            } else if (!fieldContentEqual(ea, eb)) {
                collectDiffs(entryPath, ea, eb, diffs);
            }
        }
        if (!fieldContentEqual(oa.placement(), ob.placement())) {
            collectDiffs(path + ".placement", oa.placement(), ob.placement(), diffs);
        }
        if (!fieldContentEqual(oa.solidContactRiding(), ob.solidContactRiding())) {
            collectDiffs(path + ".solidContactRiding", oa.solidContactRiding(),
                    ob.solidContactRiding(), diffs);
        }
        if (oa.currentExecSlot() != ob.currentExecSlot()) {
            collectDiffs(path + ".currentExecSlot", oa.currentExecSlot(), ob.currentExecSlot(), diffs);
        }
        if (oa.dynamicObjectIdCounter() != ob.dynamicObjectIdCounter()) {
            collectDiffs(path + ".dynamicObjectIdCounter", oa.dynamicObjectIdCounter(), ob.dynamicObjectIdCounter(), diffs);
        }
        if (!fieldContentEqual(oa.solidContactState(), ob.solidContactState()))
            collectDiffs(path + ".solidContactState", oa.solidContactState(), ob.solidContactState(), diffs);
        if (!fieldContentEqual(oa.planeSwitchers(), ob.planeSwitchers()))
            collectDiffs(path + ".planeSwitchers", oa.planeSwitchers(), ob.planeSwitchers(), diffs);
        if (!fieldContentEqual(oa.touchResponseOverlap(), ob.touchResponseOverlap()))
            collectDiffs(path + ".touchResponseOverlap", oa.touchResponseOverlap(), ob.touchResponseOverlap(), diffs);
        if (!fieldContentEqual(oa.collisionResponseState(), ob.collisionResponseState()))
            collectDiffs(path + ".collisionResponseState", oa.collisionResponseState(), ob.collisionResponseState(), diffs);
    }

    /**
     * Per-key equality. Custom comparators for keys whose snapshot records
     * contain non-content-equal references; default uses a record-aware deep
     * equality that handles array fields via Arrays.equals (Java records
     * auto-generate .equals() with array reference equality, which makes
     * naive .equals() report false negatives for any record with array fields).
     */
    public static boolean keyEquals(String key, Object a, Object b) {
        return switch (key) {
            case "level" -> compareLevel(a, b);
            case "object-manager" -> compareObjectManager(a, b);
            default -> fieldContentEqual(a, b);
        };
    }

    /**
     * Walks two values recursively and collects path-based diff strings for
     * each differing leaf. Caps at 20 diffs to keep output bounded.
     */
    static void collectDiffs(String path, Object av, Object bv, List<String> diffs) {
        if (diffs.size() >= 20) return;
        if (av == bv) return;
        if (av == null || bv == null) {
            diffs.add(path + ": A=" + av + " B=" + bv);
            return;
        }
        if (av.getClass() != bv.getClass()) {
            diffs.add(path + ": class A=" + av.getClass().getSimpleName()
                    + " B=" + bv.getClass().getSimpleName());
            return;
        }
        Class<?> cls = av.getClass();
        if (av instanceof Pattern pa && bv instanceof Pattern pb) {
            collectDiffs(path + ".pixels", patternPixels(pa), patternPixels(pb), diffs);
            return;
        }
        if (cls == Palette.class) {
            collectPaletteDiffs(path, (Palette) av, (Palette) bv, diffs);
            return;
        }
        if (av instanceof GenericObjectSnapshot ga && bv instanceof GenericObjectSnapshot gb) {
            collectGenericObjectSnapshotDiffs(path, ga, gb, diffs);
            return;
        }
        if (av instanceof RewindObjectStateBlob ba && bv instanceof RewindObjectStateBlob bb) {
            collectRewindObjectStateBlobDiffs(path, ba, bb, diffs);
            return;
        }
        if (Records.isRecord(cls)) {
            for (var c : Records.components(cls)) {
                try {
                    var accessor = c.accessor();
                    accessor.setAccessible(true);
                    Object aV = accessor.invoke(av);
                    Object bV = accessor.invoke(bv);
                    if (!fieldContentEqual(aV, bV)) {
                        collectDiffs(path + "." + c.name(), aV, bV, diffs);
                    }
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    throw new IllegalStateException("Cannot inspect snapshot component "
                            + path + "." + c.name(), failure);
                }
            }
            return;
        }
        if (cls.isArray()) {
            int len = java.lang.reflect.Array.getLength(av);
            int blen = java.lang.reflect.Array.getLength(bv);
            if (len != blen) {
                diffs.add(path + ": length A=" + len + " B=" + blen);
                return;
            }
            for (int i = 0; i < len; i++) {
                Object ai = java.lang.reflect.Array.get(av, i);
                Object bi = java.lang.reflect.Array.get(bv, i);
                if (!fieldContentEqual(ai, bi)) {
                    collectDiffs(path + "[" + i + "]", ai, bi, diffs);
                }
            }
            return;
        }
        if (av instanceof List<?> al && bv instanceof List<?> bl) {
            if (al.size() != bl.size()) {
                diffs.add(path + ": list-length A=" + al.size() + " B=" + bl.size());
                return;
            }
            for (int i = 0; i < al.size(); i++) {
                Object ai = al.get(i);
                Object bi = bl.get(i);
                if (!fieldContentEqual(ai, bi)) {
                    collectDiffs(path + "[" + i + "]", ai, bi, diffs);
                }
            }
            return;
        }
        if (av instanceof java.util.Map<?, ?> am && bv instanceof java.util.Map<?, ?> bm) {
            if (!am.keySet().equals(bm.keySet())) {
                diffs.add(path + ": map-keys A=" + am.keySet() + " B=" + bm.keySet());
                return;
            }
            for (Object key : am.keySet()) {
                Object ai = am.get(key);
                Object bi = bm.get(key);
                if (!fieldContentEqual(ai, bi)) {
                    collectDiffs(path + "." + key, ai, bi, diffs);
                }
            }
            return;
        }
        // Leaf scalar / other
        diffs.add(path + ": A=" + av + " B=" + bv);
    }

    /**
     * Diffs two {@link GenericObjectSnapshot} instances by reporting each
     * differing field via its declared {@code FieldKey} (class name + field
     * name) instead of a bare {@code values[i]} index. Keeps the framework
     * diff output usefully diagnostic so the next investigation step can
     * land on the actual field rather than an opaque array slot.
     */
    private static void collectGenericObjectSnapshotDiffs(String path,
                                                            GenericObjectSnapshot av,
                                                            GenericObjectSnapshot bv,
                                                            List<String> diffs) {
        if (!av.type().equals(bv.type())) {
            diffs.add(path + ".type: A=" + av.type().getName()
                    + " B=" + bv.type().getName());
            return;
        }
        if (!av.keys().equals(bv.keys())) {
            diffs.add(path + ".keys differ: A=" + av.keys() + " B=" + bv.keys());
            return;
        }
        Object[] avs = av.values();
        Object[] bvs = bv.values();
        for (int i = 0; i < avs.length && diffs.size() < 20; i++) {
            if (!fieldContentEqual(avs[i], bvs[i])) {
                String key = av.keys().get(i).toString();
                collectDiffs(path + "{" + av.type().getSimpleName() + "}." + key,
                        avs[i], bvs[i], diffs);
            }
        }
    }

    private static void collectUsedSlotBitDiffs(String path, long[] av, long[] bv, List<String> diffs) {
        java.util.BitSet aBits = java.util.BitSet.valueOf(av);
        java.util.BitSet bBits = java.util.BitSet.valueOf(bv);
        java.util.BitSet onlyA = (java.util.BitSet) aBits.clone();
        onlyA.andNot(bBits);
        java.util.BitSet onlyB = (java.util.BitSet) bBits.clone();
        onlyB.andNot(aBits);
        appendBitSetDiff(path + ".onlyA", onlyA, diffs);
        appendBitSetDiff(path + ".onlyB", onlyB, diffs);
    }

    private static void appendBitSetDiff(String path, java.util.BitSet bits, List<String> diffs) {
        if (bits.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder(path).append(": ");
        int emitted = 0;
        for (int bit = bits.nextSetBit(0); bit >= 0 && emitted < 12; bit = bits.nextSetBit(bit + 1)) {
            if (emitted > 0) {
                sb.append(", ");
            }
            sb.append(bit);
            emitted++;
        }
        if (bits.cardinality() > emitted) {
            sb.append(", ... (").append(bits.cardinality()).append(" total)");
        }
        diffs.add(sb.toString());
    }

    private static void collectRewindObjectStateBlobDiffs(String path,
                                                            RewindObjectStateBlob av,
                                                            RewindObjectStateBlob bv,
                                                            List<String> diffs) {
        if (av.schemaId() != bv.schemaId()) {
            diffs.add(path + ".schemaId: A=" + av.schemaId() + " B=" + bv.schemaId());
            return;
        }
        if (av.type() != bv.type()) {
            diffs.add(path + ".type: A=" + av.type().getName() + " B=" + bv.type().getName());
            return;
        }
        byte[] scalarA = av.scalarData();
        byte[] scalarB = bv.scalarData();
        if (!Arrays.equals(scalarA, scalarB)) {
            diffs.add(path + ".type: " + av.type().getName());
            if (scalarA.length != scalarB.length) {
                diffs.add(path + ".scalarData.length: A=" + scalarA.length + " B=" + scalarB.length);
                return;
            }
            for (int i = 0; i < scalarA.length && diffs.size() < 20; i++) {
                if (scalarA[i] != scalarB[i]) {
                    diffs.add(path + ".scalarData[" + i + "]: A="
                            + unsignedHex(scalarA[i]) + " B=" + unsignedHex(scalarB[i]));
                }
            }
        }
        Object[] opaqueA = av.opaqueValues();
        Object[] opaqueB = bv.opaqueValues();
        if (!fieldContentEqual(opaqueA, opaqueB)) {
            collectDiffs(path + ".opaqueValues", opaqueA, opaqueB, diffs);
        }
    }

    private static void collectPaletteDiffs(String path, Palette a, Palette b, List<String> diffs) {
        // Palette owns exactly sixteen RGB triples. Report raw bytes without
        // quantizing them back to Genesis color words or comparing copy identity.
        for (int i = 0; i < Palette.PALETTE_SIZE && diffs.size() < 20; i++) {
            var ac = a.colors[i];
            var bc = b.colors[i];
            String color = path + ".colors[" + i + "]";
            if (ac.r != bc.r) collectDiffs(color + ".r", ac.r, bc.r, diffs);
            if (ac.g != bc.g) collectDiffs(color + ".g", ac.g, bc.g, diffs);
            if (ac.b != bc.b) collectDiffs(color + ".b", ac.b, bc.b, diffs);
        }
    }

    private static String unsignedHex(byte value) {
        return String.format("0x%02X", value & 0xFF);
    }

    /**
     * Deep content-equality for arbitrary records, with proper handling for
     * primitive arrays, object arrays (deep-equals), and nested records.
     */
    private static boolean recordsContentEqual(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.getClass() != b.getClass()) return false;
        Class<?> cls = a.getClass();
        if (!Records.isRecord(cls)) return Objects.equals(a, b);
        for (var component : Records.components(cls)) {
            try {
                var accessor = component.accessor();
                accessor.setAccessible(true);
                Object av = accessor.invoke(a);
                Object bv = accessor.invoke(b);
                if (!fieldContentEqual(av, bv)) return false;
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(
                        "Failed to read record component " + component.name(), e);
            }
        }
        return true;
    }

    private static boolean fieldContentEqual(Object av, Object bv) {
        if (av == bv) return true;
        if (av == null || bv == null) return false;
        // ROM art decoded again during replay has fresh Pattern instances. Compare
        // the complete tile, not Java identity; do not exempt any presentation key.
        if (av instanceof Pattern pa && bv instanceof Pattern pb) {
            return Arrays.equals(patternPixels(pa), patternPixels(pb));
        }
        if (av instanceof RewindObjectStateBlob a && bv instanceof RewindObjectStateBlob b) {
            // Blob.equals preserves opaque Java identity. Verification instead
            // compares every captured channel, matching the diagnostic walker.
            return a.schemaId() == b.schemaId() && a.type() == b.type()
                    && Arrays.equals(a.scalarData(), b.scalarData())
                    && fieldContentEqual(a.opaqueValues(), b.opaqueValues());
        }
        // The concrete Palette snapshot leaf has no state beyond its RGB
        // array. Subclasses are not admitted here: additional state must retain
        // its own equality contract rather than inheriting this narrow leaf.
        if (av.getClass() == Palette.class && bv.getClass() == Palette.class) {
            return ((Palette) av).dataEquals((Palette) bv);
        }
        Class<?> cls = av.getClass();
        if (cls.isArray()) {
            if (cls != bv.getClass()) return false;
            Class<?> elem = cls.getComponentType();
            if (elem == byte.class)    return Arrays.equals((byte[]) av,    (byte[]) bv);
            if (elem == short.class)   return Arrays.equals((short[]) av,   (short[]) bv);
            if (elem == int.class)     return Arrays.equals((int[]) av,     (int[]) bv);
            if (elem == long.class)    return Arrays.equals((long[]) av,    (long[]) bv);
            if (elem == float.class)   return Arrays.equals((float[]) av,   (float[]) bv);
            if (elem == double.class)  return Arrays.equals((double[]) av,  (double[]) bv);
            if (elem == char.class)    return Arrays.equals((char[]) av,    (char[]) bv);
            if (elem == boolean.class) return Arrays.equals((boolean[]) av, (boolean[]) bv);
            Object[] aa = (Object[]) av;
            Object[] ba = (Object[]) bv;
            if (aa.length != ba.length) return false;
            for (int i = 0; i < aa.length; i++) {
                if (!fieldContentEqual(aa[i], ba[i])) return false;
            }
            return true;
        }
        if (Records.isRecord(cls)) return recordsContentEqual(av, bv);
        if (av instanceof List<?> al && bv instanceof List<?> bl) {
            if (al.size() != bl.size()) return false;
            for (int i = 0; i < al.size(); i++) {
                if (!fieldContentEqual(al.get(i), bl.get(i))) return false;
            }
            return true;
        }
        if (av instanceof java.util.Map<?, ?> am && bv instanceof java.util.Map<?, ?> bm) {
            if (!am.keySet().equals(bm.keySet())) return false;
            for (Object key : am.keySet()) {
                if (!fieldContentEqual(am.get(key), bm.get(key))) return false;
            }
            return true;
        }
        return Objects.equals(av, bv);
    }

    private static byte[] patternPixels(Pattern pattern) {
        byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        pattern.copyInto(pixels, 0);
        return pixels;
    }

    private static boolean compareLevel(Object a, Object b) {
        if (!(a instanceof LevelSnapshot la) || !(b instanceof LevelSnapshot lb)) {
            // Callers may pass canonicalised content (maps/lists) under this key.
            // Without the typed record no exclusion applies: compare everything,
            // exactly as the diagnostic walker does, so equality and diffs agree.
            return fieldContentEqual(a, b);
        }
        // Epoch is a restore-side copy-on-write generation counter. Multiple
        // seeks can legitimately advance it beyond the original forward run
        // while the level content remains identical.
        return equalTerrain(la.blocks(), lb.blocks())
            && equalTerrain(la.chunks(), lb.chunks())
            && Arrays.equals(la.mapData(), lb.mapData())
            && la.frameCounter() == lb.frameCounter()
            && la.hasLevelHudState() == lb.hasLevelHudState()
            && la.levelRings() == lb.levelRings()
            && la.levelRingExtraLifeFlags() == lb.levelRingExtraLifeFlags()
            && la.levelTimerFrames() == lb.levelTimerFrames()
            && la.levelTimerPaused() == lb.levelTimerPaused()
            && la.respawnRequested() == lb.respawnRequested()
            && Objects.equals(la.checkpointState(), lb.checkpointState())
            && la.transitionRingInitializationPending() == lb.transitionRingInitializationPending()
            && la.pendingInitialProcessSpritesLifecycle() == lb.pendingInitialProcessSpritesLifecycle();
    }

    private static boolean equalTerrain(Object[] a, Object[] b) {
        if (a == b) return true;
        if (a == null || b == null || a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i] == b[i]) continue;
            // Mutation replay replaces descriptor objects under copy-on-write. Identity
            // differs legitimately; every ROM descriptor and collision index must agree.
            if (a[i] instanceof com.openggf.level.Chunk ca && b[i] instanceof com.openggf.level.Chunk cb) {
                if (!Arrays.equals(ca.saveState(), cb.saveState())) return false;
            } else if (a[i] instanceof com.openggf.level.Block ba && b[i] instanceof com.openggf.level.Block bb) {
                if (!Arrays.equals(ba.saveState(), bb.saveState())) return false;
            } else return false;
        }
        return true;
    }

    /**
     * Compare ObjectManager snapshots ignoring slot list ORDER. The
     * {@code activeObjects} map backing the slots list is an IdentityHashMap
     * with unspecified iteration order, so two captures of the same logical
     * state can produce slot lists in different order. We index slots,
     * childSpawns, and dynamicObjects by their identity keys before content
     * comparison.
     */
    private static boolean compareObjectManager(Object a, Object b) {
        if (!(a instanceof ObjectManagerSnapshot oa)
                || !(b instanceof ObjectManagerSnapshot ob)) {
            // Per-object state or canonicalised content: no slot-order exclusion
            // applies, and collectObjectManagerDiffs walks it with the same rule.
            return fieldContentEqual(a, b);
        }
        if (!Arrays.equals(oa.usedSlotsBits(), ob.usedSlotsBits())) return false;
        if (!Arrays.equals(oa.overflowUsedSlotsBits(), ob.overflowUsedSlotsBits())) return false;
        if (!oa.pendingAnimationSteps().equals(ob.pendingAnimationSteps())) return false;
        if (oa.frameCounter() != ob.frameCounter()) return false;
        if (oa.vblaCounter() != ob.vblaCounter()) return false;
        // Restore invalidates render buckets intentionally; allocator peak is
        // telemetry. Every captured gameplay cursor/contact/identity channel
        // remains required by ObjectManager capture and restore.
        if (oa.currentExecSlot() != ob.currentExecSlot()) return false;
        if (oa.dynamicObjectIdCounter() != ob.dynamicObjectIdCounter()) return false;
        Map<Integer, ObjectManagerSnapshot.PerSlotEntry> aBySlot = new HashMap<>();
        for (var e : oa.slots()) aBySlot.put(e.slotIndex(), e);
        Map<Integer, ObjectManagerSnapshot.PerSlotEntry> bBySlot = new HashMap<>();
        for (var e : ob.slots()) bBySlot.put(e.slotIndex(), e);
        if (!aBySlot.keySet().equals(bBySlot.keySet())) return false;
        for (int slot : aBySlot.keySet()) {
            var ea = aBySlot.get(slot);
            var eb = bBySlot.get(slot);
            if (ea.spawn() != eb.spawn()) return false;
            if (!fieldContentEqual(ea.state(), eb.state())) return false;
        }
        // ChildSpawns: identity-map by parentSpawn.
        Map<com.openggf.level.objects.ObjectSpawn, int[]> aChild = new java.util.IdentityHashMap<>();
        for (var ce : oa.childSpawns()) aChild.put(ce.parentSpawn(), ce.reservedSlots());
        Map<com.openggf.level.objects.ObjectSpawn, int[]> bChild = new java.util.IdentityHashMap<>();
        for (var ce : ob.childSpawns()) bChild.put(ce.parentSpawn(), ce.reservedSlots());
        if (aChild.size() != bChild.size()) return false;
        for (var p : aChild.keySet()) {
            int[] av = aChild.get(p);
            int[] bv = bChild.get(p);
            if (!Arrays.equals(av, bv)) return false;
        }
        Map<Object, ObjectManagerSnapshot.DynamicObjectEntry> aDyn = indexDynamicObjects(oa);
        Map<Object, ObjectManagerSnapshot.DynamicObjectEntry> bDyn = indexDynamicObjects(ob);
        if (aDyn.size() != oa.dynamicObjects().size()
                || bDyn.size() != ob.dynamicObjects().size()) return false;
        if (!fieldContentEqual(aDyn, bDyn)) return false;
        return fieldContentEqual(oa.placement(), ob.placement())
                && fieldContentEqual(oa.solidContactRiding(), ob.solidContactRiding())
                && fieldContentEqual(oa.solidContactState(), ob.solidContactState())
                && fieldContentEqual(oa.planeSwitchers(), ob.planeSwitchers())
                && fieldContentEqual(oa.touchResponseOverlap(), ob.touchResponseOverlap())
                && fieldContentEqual(oa.collisionResponseState(), ob.collisionResponseState());
    }

    private static Map<Object, ObjectManagerSnapshot.DynamicObjectEntry> indexDynamicObjects(
            ObjectManagerSnapshot snapshot) {
        Map<Object, ObjectManagerSnapshot.DynamicObjectEntry> indexed = new java.util.LinkedHashMap<>();
        for (var entry : snapshot.dynamicObjects()) {
            // Older snapshots lack stable identities and retain the unique-slot
            // contract. Ambiguous legacy duplicates are rejected by the size check.
            Object key = entry.objectId() != null ? entry.objectId() : entry.slotIndex();
            indexed.put(key, entry);
        }
        return indexed;
    }
}
