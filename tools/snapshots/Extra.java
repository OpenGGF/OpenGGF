package com.openggf.tools;

// Diagnostic intervention. Values originate in this engine only. No trace state.
import java.io.*;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.function.Supplier;
import com.openggf.game.soniccd.objects.common.*;
import com.openggf.game.soniccd.objects.art.*;
import com.openggf.game.soniccd.objects.ppz.ObjSpinningDisc;
import com.openggf.game.sonic3k.objects.InstaShieldObjectInstance;
import com.openggf.debug.playback.Bk2FrameInput;
class Extra {
    static Field field(Object obj, String name) throws Exception {
        var f = obj.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static Object get(Object obj, String name) throws Exception {
        return field(obj, name).get(obj);
    }
    static byte[] capture(com.openggf.game.session.GameplayModeContext world) throws Exception {
        var b = new ByteArrayOutputStream();
        try (var d = new DataOutputStream(b)) {
            for (var obj : world.getObjectManager().getActiveObjects()) {
                if (obj instanceof InstaShieldObjectInstance o) {
                    var a = get(o, "animationLifecycle");
                    boolean loaded = get(a, "animationSet") != null;
                    d.writeByte(1);
                    d.writeInt(o.getSlotIndex());
                    d.writeBoolean(loaded);
                }
                if (obj instanceof ObjSpinningDisc o && get(o, "animator") instanceof CdAnimator a) {
                    d.writeByte(2);
                    d.writeInt(o.getSlotIndex());
                    d.writeInt((int) get(a, "table"));
                    d.writeInt(a.anim);
                    for (int i : a.scriptState()) d.writeInt(i);
                }
            }
            var palette = world.getLevelManager().getAnimatedPaletteManager();
            if (isPpz(palette)) {
                d.writeByte(3);
                for (String name : new String[] {"timers", "steps"}) d.write((byte[]) get(palette, name));
            }
            d.writeByte(0);
        }
        return b.toByteArray();
    }
    static void restore(com.openggf.game.session.GameplayModeContext world, byte[] bytes) throws Exception {
        try (var d = new DataInputStream(new ByteArrayInputStream(bytes))) {
            for (int tag; (tag = d.readUnsignedByte()) != 0;) {
                if (tag == 3) {
                    var palette = world.getLevelManager().getAnimatedPaletteManager();
                    if (!isPpz(palette))
                        throw new IOException("wrong palette owner");
                    for (String name : new String[] {"timers", "steps"})
                        d.readFully((byte[]) get(palette, name));
                    continue;
                }
                int slot = d.readInt();
                boolean found = false;
                for (var obj : world.getObjectManager().getActiveObjects()) {
                    if (tag == 1 && obj instanceof InstaShieldObjectInstance o && o.getSlotIndex() == slot) {
                        boolean loaded = d.readBoolean();
                        var a = get(o, "animationLifecycle");
                        if (loaded) {
                            var load = o.getClass().getDeclaredMethod("loadShieldArt");
                            load.setAccessible(true);
                            var ensure = a.getClass().getDeclaredMethod("ensureArtLoaded", Supplier.class);
                            ensure.setAccessible(true);
                            Object art = load.invoke(o);
                            ensure.invoke(a, (Supplier<Object>) () -> art);
                        }
                        found = true;
                        break;
                    }
                    if (tag == 2 && obj instanceof ObjSpinningDisc o && o.getSlotIndex() == slot) {
                        var art = CdObject.class.getDeclaredMethod("artProvider");
                        art.setAccessible(true);
                        var a = new CdAnimator(
                            ((CdObjectArtProvider) art.invoke(o)).image(), d.readInt(), d.readInt());
                        int[] cursor = new int[5];
                        for (int i = 0; i < 5; i++) cursor[i] = d.readInt();
                        a.restoreScriptState(cursor);
                        field(o, "animator").set(o, a);
                        found = true;
                        break;
                    }
                }
                if (!found)
                    throw new IllegalStateException("missing " + slot);
            }
        }

        // The first live draw can cull against the bounds cached by the boot level.
        var objects = world.getObjectManager();
        var update = objects.getClass().getDeclaredMethod("updateRenderCameraBounds");
        update.setAccessible(true);
        update.invoke(objects);
    }
    static boolean isPpz(Object owner) {
        return owner != null
            && owner.getClass().getName().equals("com.openggf.game.soniccd.zones.ppz.PpzPaletteCycle");
    }
}
