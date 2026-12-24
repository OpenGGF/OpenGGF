package com.openggf.editor;

import com.openggf.level.objects.ObjectRegistry;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.ObjectSpawn;

import java.util.Objects;

/** Logical stock-object palette shared by keyboard and gamepad input. */
public final class EditorStockObjectPalette {
    public enum Navigation { NEXT_OBJECT, PREVIOUS_OBJECT, INCREMENT_SUBTYPE, DECREMENT_SUBTYPE }

    private final ObjectRegistry registry;
    private final java.util.List<Entry> entries;
    private String creationId;
    public String creationId() { return creationId; }
    public void selectCreation(String id) {
        setObjectKey("openggf:creation");
        creationId = id;
    }
    private int cursor;
    private int subtype;
    private int renderFlags;
    private boolean respawnTracked=true;
    public int renderFlags(){return renderFlags;}
    public boolean respawnTracked(){return respawnTracked;}
    public void toggleRenderFlag(int mask){renderFlags^=mask&3;}
    public void toggleRespawnTracked(){respawnTracked=!respawnTracked;}

    public EditorStockObjectPalette(ObjectRegistry registry) {
        this(registry, registry::getPrimaryName);
    }

    public EditorStockObjectPalette(ObjectRegistry registry, java.util.function.IntFunction<String> names) {
        this.registry = Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(names, "names");
        java.util.ArrayList<Entry> built = new java.util.ArrayList<>(256 + registry.browsableObjectKeys().size());
        for (int id = 0; id <= 0xFF; id++) built.add(Entry.stock(id, sharedName(names.apply(id), registry.getAliases(id)),
                registry.editorPreviewArtKey(id).orElse(null)));
        registry.browsableObjectKeys().forEach(key -> built.add(Entry.keyed(key,
                registry.editorPreviewArtKey(key).orElse(null))));
        entries = java.util.List.copyOf(built);
    }

    private static final java.util.regex.Pattern ZONE_PREFIX = java.util.regex.Pattern.compile("^[A-Z]{2}Z(?=[A-Z][a-z])");

    /** An object the registry names once per zone belongs to none of them: ARZPlatform, also EHZPlatform, is a Platform. */
    private static String sharedName(String name, java.util.List<String> aliases) {
        var own = ZONE_PREFIX.matcher(name);
        if (!own.find()) return name;
        for (String alias : aliases) {
            var other = ZONE_PREFIX.matcher(alias);
            if (other.find() && !other.group().equals(own.group())) return name.substring(own.end());
        }
        return name;
    }

    public void navigate(Navigation navigation) {
        switch (Objects.requireNonNull(navigation, "navigation")) {
            case NEXT_OBJECT -> nextObject();
            case PREVIOUS_OBJECT -> previousObject();
            case INCREMENT_SUBTYPE -> subtype = (subtype + 1) & 0xFF;
            case DECREMENT_SUBTYPE -> subtype = (subtype - 1) & 0xFF;
        }
    }

    public void nextObject() { cursor = Math.floorMod(cursor + 1, entries.size()); }
    public void previousObject() { cursor = Math.floorMod(cursor - 1, entries.size()); }
    public int selectedObjectId() { return entries.get(cursor).stockObjectId() == null ? 0 : entries.get(cursor).stockObjectId(); }
    /** Place of the brush in {@link #entries()}. */
    public int selectedIndex() { return cursor; }
    public String selectedObjectKey() { return entries.get(cursor).objectKey(); }
    public boolean selectedIsKeyed() { return selectedObjectKey() != null; }
    public void setObjectId(int objectId) {
        if (objectId < 0 || objectId > 0xFF) throw new IllegalArgumentException("objectId must be 0..255");
        this.cursor = objectId;
    }
    public void setObjectKey(String objectKey) {
        String key = com.openggf.game.ModKeySyntax.requireDisplayKey(objectKey);
        for (int i = 0; i < entries.size(); i++) if (key.equals(entries.get(i).objectKey())) { cursor=i; return; }
        throw new IllegalArgumentException("Object key is not enabled: " + key);
    }
    public int selectedSubtype() { return subtype; }
    public void setSubtype(int subtype) {
        if (subtype < 0 || subtype > 0xFF) throw new IllegalArgumentException("subtype must be 0..255");
        this.subtype = subtype;
    }
    public String selectedLabel() { return entries.get(cursor).label(); }
    public java.util.List<Entry> entries() { return entries; }
    public void eyedrop(ObjectSpawn spawn) {
        if (spawn.objectKey() == null) setObjectId(spawn.objectId()); else setObjectKey(spawn.objectKey());
        if (spawn.authoredProperties() instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.Creation p) creationId = p.creationId();
        subtype = spawn.subtype();
        renderFlags=spawn.renderFlags();respawnTracked=spawn.respawnTracked();
    }
    /** Whether the game's own registry declares this object a badnik or a boss in {@code zone}. */
    public boolean isEnemy(Entry entry, int zone) {
        if (entry.stockObjectId() == null) return false;
        var role = com.openggf.level.objects.ObjectRegistryCatalog.entry(registry,
                new com.openggf.level.objects.ObjectRegistryCatalog.Context(zone, 0), entry.stockObjectId()).semantics().role();
        return role == com.openggf.level.objects.ObjectRegistryCatalog.Role.BADNIK || role == com.openggf.level.objects.ObjectRegistryCatalog.Role.BOSS;
    }
    /** Query-only: previews never execute registry factories or gameplay initialization. */
    public com.openggf.level.metadata.ObjectPreview preview(ObjectSpawn spawn) {
        if (registry instanceof com.openggf.level.metadata.ObjectPreviewProvider provider) return provider.objectPreview(spawn);
        var key = spawn.objectKey() == null ? registry.editorPreviewArtKey(spawn.objectId()) : registry.editorPreviewArtKey(spawn.objectKey());
        return key.map(value -> com.openggf.level.metadata.ObjectPreview.frame(value, 0))
                .orElseGet(com.openggf.level.metadata.ObjectPreview::empty);
    }
    /** Registry/ROM identifiers retain their historical name normalization; translated UI labels do not pass here. */
    public static String displayName(String value) {
        // Names are drawn beside every object on screen, each frame; a level only has a few dozen of them.
        String known = NAMES.get(value);
        if (known != null) return known;
        String name = readable(value);
        if (name.isEmpty()) return UiMessages.text("editor.object.unnamed");
        if (NAMES.size() >= NAME_LIMIT) NAMES.clear();
        NAMES.put(value, name);
        return name;
    }
    private static final int NAME_LIMIT = 2048;
    private static final java.util.Map<String, String> NAMES = new java.util.concurrent.ConcurrentHashMap<>();

    private static String readable(String value) {
        if (value.startsWith("openggf:")) value = value.substring(8);
        value = value.replaceAll("^[0-9A-Fa-f]{2}: ", "").replace('_', ' ').replace('-', ' ')
                .replaceAll("([a-z])([A-Z])", "$1 $2").replaceAll("([A-Z0-9])([A-Z][a-z])", "$1 $2")
                // The registries keep the disassemblies' shortened words.
                .replaceAll("\\bPform(s?)\\b", "Platform$1").replaceAll("\\bCollaps\\b", "Collapsing")
                .replaceAll("\\bRot\\b", "Rotating");
        return value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }
    public ObjectSpawn previewSpawn(Entry entry, int subtype, int flags) {
        return new ObjectSpawn(0, 0, entry.stockObjectId() == null ? 0 : entry.stockObjectId(), subtype, flags,
                false, 0, -1, entry.objectKey() == null ? null : entry.objectKey().split(":", 2)[0], entry.objectKey());
    }
    public ObjectSpawn brushPreview(int x, int y) {
        var spawn = previewSpawn(entries.get(cursor), subtype, renderFlags);
        return new ObjectSpawn(x, y, spawn.objectId(), subtype, renderFlags, false, y, -1, spawn.ownerModId(), spawn.objectKey());
    }
    public record Entry(Integer stockObjectId, String objectKey, String label, String previewArtKey) {
        /** Stable name for lists that outlive the palette: the object's key, or its number after a "#". */
        public String id() { return objectKey != null ? objectKey : "#%02X".formatted(stockObjectId); }
        static Entry stock(int id, String name,String preview) { return new Entry(id, null, "%02X: %s".formatted(id, displayName(name)),preview); }
        static Entry keyed(String key,String preview) { return new Entry(null, key, displayName(key),preview); }
    }
}
