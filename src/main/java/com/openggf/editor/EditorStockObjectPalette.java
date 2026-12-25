package com.openggf.editor;

import com.openggf.level.objects.ObjectRegistry;
import com.openggf.i18n.UiMessages;
import com.openggf.level.objects.ObjectSpawn;

import java.util.Objects;

/** Logical stock-object palette shared by keyboard and gamepad input. */
public final class EditorStockObjectPalette {
    public enum Navigation { NEXT_OBJECT, PREVIOUS_OBJECT, INCREMENT_SUBTYPE, DECREMENT_SUBTYPE }

    private final ObjectRegistry registry;
    private static final String CREATION = "openggf:creation";
    /** Everything the game offers, then the creator's own sprites. A place in here never changes hands. */
    private java.util.List<Entry> entries;
    private final int own;
    private com.openggf.level.objects.creation.CreationLibrary sprites = com.openggf.level.objects.creation.CreationLibrary.EMPTY;
    private String creationId;
    /** The sprite to place, also when it is not in the project's library (any more). */
    public String creationId() { return entries.get(cursor).creationId() != null ? entries.get(cursor).creationId() : creationId; }
    public void selectCreation(String id) {
        setObjectKey(CREATION);
        creationId = id;
        int at = position(id);
        if (at >= 0) cursor = at;
    }

    /** Follows the project's sprites: new ones join at the end, renamed ones keep their place and deleted ones leave it empty. */
    void follow(com.openggf.level.objects.creation.CreationLibrary library) {
        if (library == sprites) return;
        sprites = library;
        var next = new java.util.ArrayList<>(entries);
        for (var sprite : library.creations()) {
            int at = position(sprite.id());
            if (at < 0) next.add(Entry.sprite(sprite));
            else next.set(at, Entry.sprite(sprite));
        }
        entries = java.util.List.copyOf(next);
    }

    private int position(String id) {
        for (int i = own; i < entries.size(); i++) if (entries.get(i).creationId().equals(id)) return i;
        return -1;
    }

    /** Where the creator's own sprites begin in {@link #entries()}. */
    public int ownSprites() { return own; }

    /** The game's objects this level has no pictures for. */
    private final java.util.BitSet unseen = new java.util.BitSet();

    /** Offers only those of the game's objects that can be seen in the level. */
    void offerOnly(java.util.function.Predicate<ObjectSpawn> seen) {
        unseen.clear();
        for (Entry entry : entries) if (entry.stockObjectId() != null && !seen.test(previewSpawn(entry, 0, 0))) unseen.set(entry.stockObjectId());
    }

    /** Whether this can be chosen: not the unnamed record behind every sprite, nor one since deleted, nor what would not show. */
    public boolean offers(Entry entry) {
        if (entry.stockObjectId() != null) return !unseen.get(entry.stockObjectId());
        return entry.creationId() == null ? !CREATION.equals(entry.objectKey()) : sprites.find(entry.creationId()) != null;
    }

    /** Whether levels of this game can hold sprites the creator drew. */
    public boolean takesSprites() {
        for (int i = 256; i < own; i++) if (CREATION.equals(entries.get(i).objectKey())) return true;
        return false;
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
        own = entries.size();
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

    public void nextObject() { step(1); }
    public void previousObject() { step(-1); }
    private void step(int direction) {
        do cursor = Math.floorMod(cursor + direction, entries.size()); while (!offers(entries.get(cursor)));
    }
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
        if (spawn.authoredProperties() instanceof com.openggf.level.objects.authored.AuthoredObjectProperties.Creation p) selectCreation(p.creationId());
        else if (spawn.objectKey() == null) setObjectId(spawn.objectId()); else setObjectKey(spawn.objectKey());
        subtype = spawn.subtype();
        renderFlags=spawn.renderFlags();respawnTracked=spawn.respawnTracked();
    }
    /** Whether the game's own registry declares this object a badnik or a boss in {@code zone}. */
    public boolean isEnemy(Entry entry, int zone) {
        if (entry.creationId() != null) return offers(entry) && sprites.find(entry.creationId()).behaviour() instanceof com.openggf.level.objects.creation.CreationBehaviour.Enemy;
        return entry.stockObjectId() != null && isEnemy(registry, entry.stockObjectId(), zone, 0);
    }
    public static boolean isEnemy(ObjectRegistry registry, int objectId, int zone, int act) {
        var role = com.openggf.level.objects.ObjectRegistryCatalog.entry(registry,
                new com.openggf.level.objects.ObjectRegistryCatalog.Context(zone, act), objectId).semantics().role();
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
        var spawn = new ObjectSpawn(0, 0, entry.stockObjectId() == null ? 0 : entry.stockObjectId(), subtype, flags,
                false, 0, -1, entry.objectKey() == null ? null : entry.objectKey().split(":", 2)[0], entry.objectKey());
        var sprite = entry.creationId() == null ? null : sprites.find(entry.creationId());
        return sprite == null ? spawn : com.openggf.editor.properties.EditorGizmoPlacements.withProperties(spawn,
                new com.openggf.level.objects.authored.AuthoredObjectProperties.Creation(sprite.width(), sprite.height(), sprite.id()));
    }
    public ObjectSpawn brushPreview(int x, int y) {
        var spawn = previewSpawn(entries.get(cursor), subtype, renderFlags);
        return new ObjectSpawn(x, y, spawn.objectId(), subtype, renderFlags, false, y, -1, spawn.ownerModId(), spawn.objectKey());
    }
    /** @param creationId the creator's own sprite this stands for, or null */
    public record Entry(Integer stockObjectId, String objectKey, String label, String previewArtKey, String creationId) {
        /** Stable name for lists that outlive the palette: the object's key, or its number after a "#". */
        public String id() { return creationId != null ? objectKey + "#" + creationId : objectKey != null ? objectKey : "#%02X".formatted(stockObjectId); }
        static Entry stock(int id, String name,String preview) { return new Entry(id, null, "%02X: %s".formatted(id, displayName(name)),preview,null); }
        static Entry keyed(String key,String preview) { return new Entry(null, key, displayName(key),preview,null); }
        static Entry sprite(com.openggf.level.objects.creation.CreationDefinition sprite) { return new Entry(null, CREATION, sprite.name(), null, sprite.id()); }
    }
}
