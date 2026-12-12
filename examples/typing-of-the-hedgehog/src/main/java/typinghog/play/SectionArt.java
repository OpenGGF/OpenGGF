package typinghog.play;

import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.mods.world.DetachedSectionArtBank;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The selected section's detached ROM sprite sheets. Delegates ROM decoding and owned GPU
 * art-bank management to {@link DetachedSectionArtBank} without submitting PLCs or changing
 * native VRAM.
 */
public final class SectionArt implements AutoCloseable {
    /** One actual table/effect frame; shared by preparation and the ROM-backed art gate. */
    public record Use(String source, String artKey, int frame) { }

    private final Map<String, ObjectSpriteSheet> sheets;
    private final List<Use> uses;
    private final DetachedSectionArtBank bank;

    private SectionArt(Map<String, ObjectSpriteSheet> sheets, List<Use> uses) {
        this.sheets = Map.copyOf(sheets);
        this.uses = List.copyOf(uses);
        this.bank = DetachedSectionArtBank.open(this.sheets);
    }

    /** Decodes and checks every frame this section can draw, before presenting its first fight. */
    public static SectionArt prepare(ObjectServices services, String game, int zone, int act,
                                     Cast cast, Props props) {
        ObjectRenderManager render = services.renderManager();
        List<Use> uses = uses(cast, props, zone, act, render);
        Set<String> wanted = new LinkedHashSet<>();
        for (Use use : uses) wanted.add(use.artKey());
        Map<String, ObjectSpriteSheet> sources = DetachedSectionArtBank.resolveSheets(services, game, zone, act, wanted);
        List<String> problems = new ArrayList<>();
        for (Use use : uses) {
            String issue = problem(sources.get(use.artKey()), use.frame());
            if (issue != null) problems.add(use.source() + " " + use.artKey() + "[" + use.frame() + "]: " + issue);
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Section " + game + ":" + zone + ":" + act
                    + " cannot draw its ROM art:\n" + String.join("\n", problems));
        }
        Map<String, ObjectSpriteSheet> copies = new LinkedHashMap<>();
        for (String key : wanted) copies.put(key, copy(sources.get(key)));
        return new SectionArt(copies, uses);
    }

    private static List<Use> uses(Cast cast, Props props, int zone, int act, ObjectRenderManager render) {
        Set<Use> uses = new LinkedHashSet<>();
        for (Species species : cast.zone(zone, act)) {
            for (int frame : species.frames()) uses.add(new Use("cast " + species.name(), species.artKey(), frame));
        }
        BossRig boss = cast.boss(zone, act);
        if (boss == null || boss.parts().isEmpty()) throw new IllegalArgumentException("Section has no boss rig");
        for (BossRig.Part part : boss.parts()) {
            for (BossRig.Mood mood : BossRig.Mood.values()) {
                BossRig.Anim anim = part.anim(mood);
                if (anim != null) {
                    for (int frame : anim.frames()) uses.add(new Use("boss " + part.name(), part.artKey(), frame));
                }
            }
            if (part.links() != null) {
                uses.add(new Use("boss " + part.name() + " links", part.links().artKey(), part.links().frame()));
            }
        }
        for (String name : List.of("monitor_eggman", "monitor_life", "monitor_shoes", "monitor_shield",
                "monitor_invincible", "monitor_rings")) {
            Props.Art prop = props.get(name);
            if (prop != null) uses.add(new Use("prop " + name, prop.artKey(), prop.frame()));
        }
        for (int frame = 0; frame < Effects.EXPLOSION_FRAMES; frame++) uses.add(new Use("effect", "explosion", frame));
        for (int frame = 0; frame < 4; frame++) uses.add(new Use("effect", "points", frame));
        for (int variant = 0; variant < 2; variant++) {
            int mapping = render.getAnimalMappingOrdinal(variant);
            for (int pose = 0; pose < 3; pose++) {
                uses.add(new Use("effect animal", "animal", (mapping * 2 + variant) * 3 + pose));
            }
        }
        return List.copyOf(uses);
    }

    /** Null only when the requested frame has valid mappings and visible ROM pixels. */
    public static String problem(ObjectSpriteSheet sheet, int frame) {
        if (sheet == null) return "missing sheet";
        if (frame < 0 || frame >= sheet.getFrameCount()) return "frame outside " + sheet.getFrameCount();
        if (sheet.getFrame(frame).pieces().isEmpty()) return "empty mapping";
        if (sheet.getFrame(frame).pieces().size() > 80) return "mapping exceeds renderer piece budget";
        Pattern[] patterns = sheet.getPatterns();
        boolean visible = false;
        int tiles = 0;
        for (var piece : sheet.getFrame(frame).pieces()) {
            int count = piece.widthTiles() * piece.heightTiles();
            tiles += count;
            if (tiles > 512) return "mapping exceeds renderer tile budget";
            if (piece.widthTiles() < 1 || piece.widthTiles() > 4 || piece.heightTiles() < 1
                    || piece.heightTiles() > 4 || piece.tileIndex() < 0
                    || (long) piece.tileIndex() + count > patterns.length) return "mapping outside pattern bank";
            for (int tile = piece.tileIndex(); tile < piece.tileIndex() + count; tile++) {
                Pattern pattern = patterns[tile];
                if (pattern == null) return "missing mapped pattern " + tile;
                for (int y = 0; y < 8 && !visible; y++) {
                    for (int x = 0; x < 8; x++) if (pattern.getPixel(x, y) != 0) { visible = true; break; }
                }
            }
        }
        return visible ? null : "transparent mapped pixels";
    }

    private static ObjectSpriteSheet copy(ObjectSpriteSheet source) {
        Pattern[] patterns = new Pattern[source.getPatterns().length];
        for (int i = 0; i < patterns.length; i++) {
            patterns[i] = new Pattern();
            patterns[i].copyFrom(source.getPatterns()[i]);
        }
        List<SpriteMappingFrame> frames = new ArrayList<>();
        for (int i = 0; i < source.getFrameCount(); i++) {
            frames.add(new SpriteMappingFrame(List.copyOf(source.getFrame(i).pieces())));
        }
        return new ObjectSpriteSheet(patterns, List.copyOf(frames), source.getPaletteIndex(), source.getFrameDelay());
    }

    public Map<String, ObjectSpriteSheet> sheets() { return sheets; }
    public List<Use> uses() { return uses; }

    /** Draws through the ordinary native sprite path, preserving per-piece plane occlusion. */
    boolean draw(String key, int frame, int x, int y, boolean flipX, boolean flipY, int palette,
                 boolean ownerHigh, boolean priorityClass, GraphicsManager host) {
        PatternSpriteRenderer renderer = renderer(key, host);
        if (renderer == null) return false;
        draw(renderer, frame, x, y, flipX, flipY, palette, ownerHigh, priorityClass, host);
        return true;
    }

    /** The visual/part owns bit 15; a shared sheet supplies mapping-piece bits independently. */
    static void draw(PatternSpriteRenderer renderer, int frame, int x, int y, boolean flipX, boolean flipY,
                     int palette, boolean ownerHigh, boolean priorityClass, GraphicsManager host) {
        if (ownerHigh && !priorityClass) return;
        boolean previousHigh = host.getCurrentSpriteHighPriority();
        int previousMask = host.getCurrentSpriteTileOcclusionPaletteMask();
        try {
            host.setCurrentSpriteHighPriority(ownerHigh);
            mask(host, priorityClass ? 0 : 0xF);
            if (ownerHigh) {
                renderer.drawFrameIndex(frame, x, y, flipX, flipY, palette);
            } else {
                renderer.drawFrameIndexFilteredByPriority(frame, x, y, flipX, flipY, palette, priorityClass);
            }
        } finally {
            host.setCurrentSpriteHighPriority(previousHigh);
            mask(host, previousMask);
        }
    }

    private static void mask(GraphicsManager host, int mask) {
        if (host.getCurrentSpriteTileOcclusionPaletteMask() == mask) return;
        host.flushPatternBatch();
        host.setCurrentSpriteTileOcclusionPaletteMask(mask);
        host.beginPatternBatch();
    }

    PatternSpriteRenderer renderer(String key, GraphicsManager host) {
        return bank.renderer(key, host);
    }

    @Override public void close() {
        bank.close();
    }
}
