package com.openggf.tools;

// Trusted lab only. Type tags require a separately compiled local catalogue. Never import files.
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import com.openggf.game.rewind.*;
import com.openggf.game.rewind.snapshot.*;
import com.openggf.game.rewind.schema.*;
import com.openggf.game.GameServices;
import com.openggf.platform.Records;

class Wire {
    static RetainedArt art;
    static final com.openggf.level.objects.DestructionEffects
        .PointsFactory S2 = com.openggf.game.sonic2.objects.PointsObjectInstance::new,
                       S3 = com.openggf.game.sonic3k.objects.Sonic3kPointsObjectInstance::new;
    static final Map<String, Class<?>> allowed = new HashMap<>();
    static final Set<String> types = new TreeSet<>(), anchorsUsed = new TreeSet<>();
    static final Map<Class<?>, Field[]> cache = new HashMap<>();

    static final List<Object> anchors = new ArrayList<>();
    static final IdentityHashMap<Object, Integer> index = new IdentityHashMap<>();
    static void bind(Object o) {
        if (o != null) {
            index.put(o, anchors.size());
            anchors.add(o);
        }
    }
    static void setup(CompositeSnapshot base) throws Exception {
        anchors.clear();
        index.clear();
        for (String s : Catalog.TYPES) allowed.put(s, Class.forName(s, false, Wire.class.getClassLoader()));
        LevelSnapshot l = (LevelSnapshot) base.get("level");
        bind(l.blocks());
        bind(l.chunks());
        bind(GameServices.sprites().getMainPlayable());
        GameServices.sprites().getSidekicks().forEach(Wire::bind);
        for (var spawn : GameServices.level().getCurrentLevel().getObjects()) bind(spawn);
        bind(GameServices.level().getCurrentLevel());
        ((PaletteColorSnapshot) base.get("palette-colors")).donors().forEach(d -> bind(d.lifetime()));
        ((AdvancedRenderModeSnapshot) base.get("advanced-render-mode")).modes().forEach(Wire::bind);
        ((SpecialRenderEffectSnapshot) base.get("special-render"))
            .effectsByStage()
            .values()
            .forEach(list -> list.forEach(Wire::bind));
        var water = base.get("s3k-nemesis-water-schedule");
        if (water != null)
            for (Field f : fields(water.getClass()))
                if (!f.getName().equals("decision"))
                    bind(f.get(water));
        var display = base.get("s3k-physical-display-world");
        if (display != null)
            for (Field f : fields(display.getClass()))
                if (f.getName().equals("owner"))
                    bind(f.get(display));
        var stage = base.get("special-stage-runtime");
        if (stage != null)
            for (Field f : fields(stage.getClass()))
                if (f.getName().equals("owner"))
                    bind(f.get(stage));
    }
    static Field[] fields(Class<?> c) {
        return cache.computeIfAbsent(c, k -> {
            List<Field> fs = new ArrayList<>();
            for (Class<?> parent = k; parent != null; parent = parent.getSuperclass())
                for (Field f : parent.getDeclaredFields())
                    if (!Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        fs.add(f);
                    }
            if (Records.isRecord(k)) {
                var names = Records.components(k).stream().map(Records.Component::name).toList();
                fs.sort(Comparator.comparingInt(f -> names.indexOf(f.getName())));
            } else
                fs.sort(Comparator.comparing(Field::getName));
            return fs.toArray(Field[] ::new);
        });
    }
    static Class<?> check(String name) {
        Class<?> c = allowed.get(name);
        if (c == null)
            throw new IllegalStateException("No trusted type " + name);
        return c;
    }
    static void checkActor(String name) throws IOException {
        if (name != null && !com.openggf.level.objects.ObjectInstance.class.isAssignableFrom(check(name)))
            throw new IOException("actor type rejected");
    }
    static void tag(DataOutputStream out, Class<?> c) throws Exception {
        if (c.isHidden() || c.isSynthetic())
            throw new IllegalStateException("closure " + c);
        String name = c.getName();
        types.add(name);
        out.writeUTF(name);
    }
    static byte[] pack(Object o) throws Exception {
        var b = new ByteArrayOutputStream();
        var w = new Wire();
        w.write(new DataOutputStream(b), o);
        return b.toByteArray();
    }
    static Object unpack(byte[] b) throws Exception {
        var in = new DataInputStream(new ByteArrayInputStream(b));
        Object v = new Wire().read(in);
        if (in.read() != -1)
            throw new IOException("trailing data");
        return v;
    }
    int remaining = 1000000, depth;
    int length(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > remaining || n > in.available())
            throw new IOException("invalid length");
        remaining -= n;
        return n;
    }
    IdentityHashMap<Object, Integer> ids = new IdentityHashMap<>();
    ArrayList<Object> values = new ArrayList<>();
    void write(DataOutputStream d, Object o) throws Exception {
        if (o == null) {
            d.writeByte(0);
            return;
        }
        if (o instanceof ObjectManagerSnapshot.DynamicObjectEntry e && e.className() != null)
            types.add(e.className());
        if (o instanceof ObjectManagerSnapshot.PerSlotEntry e && e.className() != null)
            types.add(e.className());
        if (o instanceof Integer v) {
            d.writeByte(1);
            d.writeInt(v);
            return;
        }
        if (o instanceof Boolean v) {
            d.writeByte(v ? 2 : 3);
            return;
        }
        if (o instanceof String v) {
            d.writeByte(4);
            d.writeUTF(v);
            return;
        }
        if (o instanceof Long v) {
            d.writeByte(5);
            d.writeLong(v);
            return;
        }
        if (o instanceof Short v) {
            d.writeByte(6);
            d.writeShort(v);
            return;
        }
        if (o instanceof Byte v) {
            d.writeByte(7);
            d.writeByte(v);
            return;
        }
        if (o instanceof Float v) {
            d.writeByte(8);
            d.writeFloat(v);
            return;
        }
        if (o instanceof Double v) {
            d.writeByte(9);
            d.writeDouble(v);
            return;
        }
        if (o instanceof Enum<?> v) {
            d.writeByte(10);
            tag(d, v.getDeclaringClass());
            d.writeUTF(v.name());
            return;
        }
        if (o instanceof Class<?> v) {
            d.writeByte(11);
            tag(d, v);
            return;
        }
        if (index.containsKey(o)) {
            d.writeByte(12);
            d.writeInt(index.get(o));
            anchorsUsed.add(o.getClass().getName());
            return;
        }
        if (ids.containsKey(o)) {
            d.writeByte(13);
            d.writeInt(ids.get(o));
            return;
        }
        if (o == S2 || o == S3) {
            d.writeByte(o == S2 ? 23 : 22);
            return;
        }
        if (o.getClass().getName().contains("Sonic3kBadnikConfig$$Lambda")
            && o instanceof com.openggf.level.objects.DestructionEffects.AnimalFactory) {
            d.writeByte(25);
            return;
        }
        if (o.getClass().getName().contains("Sonic2BadnikConfig$$Lambda")) {
            d.writeByte(o instanceof com.openggf.level.objects.DestructionEffects.PointsFactory ? 23 : 24);
            return;
        }
        if (o instanceof com.openggf.level.objects.DestructionEffects.PointsFactory
            && o.getClass().getName().contains("Sonic3kBadnikConfig")) {
            d.writeByte(22);
            return;
        }
        ids.put(o, ids.size());
        Class<?> c = o.getClass();
        if (o instanceof byte[] a) {
            d.writeByte(14);
            d.writeInt(a.length);
            d.write(a);
        } else if (c.isArray()) {
            d.writeByte(15);
            tag(d, c);
            d.writeInt(Array.getLength(o));
            for (int i = 0; i < Array.getLength(o); i++) write(d, Array.get(o, i));}
  else if(o instanceof Map<?,?> m){
            d.writeByte(16);
            d.writeInt(m.size());
            for (var e : m.entrySet()) {
                write(d, e.getKey());
                write(d, e.getValue());
            }
        } else if (o instanceof Collection<?> a) {
            d.writeByte(o instanceof Set ? 17 : 18);
            d.writeInt(a.size());
            for (var v : a) write(d, v);
        } else if (o instanceof BitSet b) {
            d.writeByte(19);
            write(d, b.toLongArray());
        } else if (o instanceof Optional<?> p) {
            d.writeByte(20);
            write(d, p.orElse(null));
        } else {
            if (!c.getName().startsWith("com.openggf.")
                || o instanceof com.openggf.level.objects.ObjectInstance)
                throw new IllegalStateException("unsupported " + c);
            if (o instanceof com.openggf.graphics.SpritePresentation.Frame frame)
                o = RetainedArt.freeze(frame);
            d.writeByte(21);
            tag(d, c);
            for (Field f : fields(c)) try {
                    write(d,
                        o instanceof RewindObjectStateBlob && f.getName().equals("schemaId") ? 0 : f.get(o));
                } catch (Exception ex) {
                    throw new Exception(c.getSimpleName() + "." + f.getName(), ex);
                }
        }
    }
    @SuppressWarnings({"rawtypes", "unchecked"})
    Object read(DataInputStream d) throws Exception {
        if (++depth > 96 || values.size() > 100000)
            throw new IOException("graph limit");
        try {
            return value(d);
        } finally {
            depth--;
        }
    }
    Object value(DataInputStream d) throws Exception {
        int k = d.readUnsignedByte();
        switch (k) {
            case 0:
                return null;
            case 1:
                return d.readInt();
            case 2:
                return true;
            case 3:
                return false;
            case 4:
                return d.readUTF();
            case 5:
                return d.readLong();
            case 6:
                return d.readShort();
            case 7:
                return d.readByte();
            case 8:
                return d.readFloat();
            case 9:
                return d.readDouble();
            case 10:
                return Enum.valueOf((Class) check(d.readUTF()), d.readUTF());
            case 11:
                return check(d.readUTF());
            case 25:
                return com.openggf.game.sonic3k.objects.badniks.Sonic3kBadnikConfig.destruction()
                    .animalFactory();
            case 23:
                return S2;
            case 24:
                return com.openggf.game.sonic2.objects.badniks.Sonic2BadnikConfig.DESTRUCTION.animalFactory();
            case 22:
                return S3;
            case 12:
                return anchors.get(d.readInt());
            case 13:
                return Objects.requireNonNull(values.get(d.readInt()), "cycle");
        }
        int id = values.size();
        values.add(null);
        Object v;
        switch (k) {
            case 14:
                v = d.readNBytes(length(d));
                break;
            case 15: {
                var c = check(d.readUTF());
                int n = length(d);
                v = Array.newInstance(c.componentType(), n);
                for (int i = 0; i < n; i++) Array.set(v, i, read(d));
                break;
            }
            case 16: {
                int n = length(d);
                var m = new LinkedHashMap<>();
                for (int i = 0; i < n; i++) m.put(read(d), read(d));
                v = m;
                break;
            }
            case 17:
            case 18: {
                int n = length(d);
                Collection<Object> a = k == 17 ? new LinkedHashSet<>() : new ArrayList<>();
                for (int i = 0; i < n; i++) a.add(read(d));
                v = a;
                break;
            }
            case 19:
                v = BitSet.valueOf((long[]) read(d));
                break;
            case 20:
                v = Optional.ofNullable(read(d));
                break;
            case 21: {
                Class<?> c = check(d.readUTF());
                Field[] fs = fields(c);
                Object[] args = new Object[fs.length];
                for (int i = 0; i < fs.length; i++) args[i] = read(d);
                if (Records.isRecord(c)) {
                    var ctor = Records.shape(c).canonicalConstructor();
                    ctor.setAccessible(true);
                    v = ctor.newInstance(args);
                } else {
                    v = construct(c, fs, args);
                }
                if (v instanceof com.openggf.graphics.SpritePresentation.Frame frame)
                    v = art.rebind(frame);
                if (v instanceof ObjectManagerSnapshot.DynamicObjectEntry e) {
                    if (e.ownerModId() != null)
                        throw new IOException("nonstock");
                    checkActor(e.className());
                }
                if (v instanceof ObjectManagerSnapshot.PerSlotEntry e)
                    checkActor(e.className());
                if (v instanceof RewindObjectStateBlob blob) {
                    Class<?> target = blob.type();
                    var schema = RewindSchemaRegistry.schemaFor(target);
                    if (com.openggf.level.objects.AbstractObjectInstance.class.isAssignableFrom(target)) {
                        var method = RewindSchemaRegistry.class.getDeclaredMethod(
                            "defaultObjectSubclassSchemaFor", Class.class);
                        method.setAccessible(true);
                        schema = (RewindClassSchema) method.invoke(null, target);
                    }
                    v = new RewindObjectStateBlob(
                        schema.schemaId(), target, blob.scalarData(), blob.opaqueValues());
                }
                break;
            }
            default:
                throw new IOException("bad tag");
        }
        values.set(id, v);
        return v;
    }

    // Private immutable rewind holders have ordered constructors but are not Java records.
    // Name their fields explicitly so DEX and JVM reflection order cannot change the layout.
    static Object construct(Class<?> c, Field[] fs, Object[] args) throws Exception {
        String names = switch (c.getName()) {
            case "com.openggf.game.rewind.schema.RewindObjectStateBlob" ->
                "schemaId type scalarData opaqueValues";
            case "com.openggf.game.sonic2.titlecard.Obj34$PlaneImage" -> "foreground1 foreground2";
            case "com.openggf.game.sonic3k.render.S3kPhysicalDisplayQueue$Snapshot" ->
                "input region entryOffset walking visitOpen";
            case "com.openggf.game.sonic3k.render.S3kPhysicalDisplayWorld$State" -> "owner bank queue";
            case "com.openggf.game.sonic3k.render.S3kPhysicalDisplayWorld$BankState",
                "com.openggf.game.sonic3k.render.S3kPhysicalDisplayWorld$QueueState" ->
                "owner value";
            case "com.openggf.game.sonic3k.render.S3kPhysicalSstHeaderBank$Snapshot" ->
                "bytes known provenance";
            case "com.openggf.graphics.SpritePresentation$Frame" ->
                "tiles styles subjects primitives patternIds patternWords motion";
            case "com.openggf.level.LevelScrollPresentation" ->
                "registers horizontal backgroundLines backgroundColumns foregroundColumns overrideColumns "
                    + "phase columnPhaseX tilemapMode columnProjection columnsRemap spritePositions "
                    + "backgroundBuild";
            case "com.openggf.game.soniccd.audio.CdPcmDriver$Track", "com.openggf.level.Pattern",
                "com.openggf.sprites.animation.SpriteAnimationSet" ->
                "";
            default -> throw new IOException("No value constructor for " + c);
        };
        if (names.isEmpty()) {
            var ctor = c.getDeclaredConstructor();
            ctor.setAccessible(true);
            Object value = ctor.newInstance();
            for (int i = 0; i < fs.length; i++) fs[i].set(value, args[i]);
            return value;
        }
        var order = names.split(" ");
        Object[] values = new Object[order.length];
        Class<?>[] sig = new Class<?>[order.length];
        var fields = Arrays.stream(fs).map(Field::getName).toList();
        for (int i = 0; i < order.length; i++) {
            int at = fields.indexOf(order[i]);
            sig[i] = fs[at].getType();
            values[i] = args[at];
        }
        var ctor = c.getDeclaredConstructor(sig);
        ctor.setAccessible(true);
        return ctor.newInstance(values);
    }
}
