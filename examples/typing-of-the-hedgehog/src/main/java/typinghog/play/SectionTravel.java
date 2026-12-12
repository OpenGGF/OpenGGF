package typinghog.play;

import com.openggf.camera.Camera;
import com.openggf.game.GameModule;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.stageplay.runtime.TerrainRehearsal;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.Collections;
import java.util.List;
import typinghog.rails.SectionPlan;

/**
 * Directed travel over a short, real strip of the loaded act. Delegates corridor discovery,
 * isolated native puppet physics, and route steering to {@link TerrainRehearsal}.
 */
public final class SectionTravel implements AutoCloseable {
    public static final int WIDTH = 400, HEIGHT = 224, FEET_ROW = 196;
    public static final int FIGHTS = 4;
    private static final int DESTINATIONS = FIGHTS + 1;

    public record Site(int x, int y, int floorY) { }
    public record View(List<Site> sites, int arrived, int nativeTicks, double x, double y,
                       int xSpeed, int groundSpeed, boolean grounded, int settled, boolean closed) { }

    private final TerrainRehearsal rehearsal;
    private final List<Site> sites;

    private SectionTravel(TerrainRehearsal rehearsal) {
        this.rehearsal = rehearsal;
        this.sites = rehearsal.sites().stream().map(s -> new Site(s.x(), s.y(), s.floorY())).toList();
    }

    /** A private route checkpoint must be restored together with the native course checkpoint. */
    public static final class Snapshot {
        private final SectionTravel owner;
        private final TerrainRehearsal.Snapshot rehearsal;
        private Snapshot(SectionTravel owner) {
            this.owner = owner;
            this.rehearsal = owner.rehearsal.capture();
        }
    }

    /** Uses the actual player's ROM animation identity, including its real mapping-frame count. */
    static SpriteArtSet animationArt(AbstractPlayableSprite player) {
        int count = player.getAnimationFrameCount();
        if (count <= 0 || count > 4096 || player.getAnimationProfile() == null || player.getAnimationSet() == null)
            throw new IllegalStateException("native Sonic animation art is not ready");
        return new SpriteArtSet(new Pattern[0], Collections.nCopies(count, new SpriteMappingFrame(List.of())),
                List.of(), 0, 0, 0, 0, player.getAnimationProfile(), player.getAnimationSet());
    }

    static SectionTravel prepare(ObjectServices services, SectionPlan plan, AbstractPlayableSprite player) {
        if (plan.mode() != SectionPlan.Mode.GROUND) throw new IllegalArgumentException("Ground section required");
        return prepare(services.currentLevel(), services.gameModule(), plan.zone(), plan.act(),
                animationArt(player), player.getCentreX(), player.getCentreY());
    }

    /** Explicit terrain/module inputs also let ROM qualification exercise the production selector. */
    public static SectionTravel prepare(Level terrain, GameModule module, int zone, int act, SpriteArtSet art,
            int nearX, int nearY) {
        return new SectionTravel(TerrainRehearsal.prepare(
                terrain, module, zone, act, art, nearX, nearY, DESTINATIONS, WIDTH, HEIGHT, FEET_ROW));
    }

    /** Advances exactly one private native row; holds, pauses and typing never call this. */
    public boolean advance() { return rehearsal.advance(); }

    public Snapshot capture() { return new Snapshot(this); }

    public void restore(Snapshot snapshot) {
        if (snapshot == null || snapshot.owner != this)
            throw new IllegalArgumentException("Section checkpoint belongs to another route");
        rehearsal.restore(snapshot.rehearsal);
    }

    public View view() {
        var sample = rehearsal.sample();
        return new View(sites, rehearsal.arrived(), rehearsal.nativeTicks(), sample.x(), sample.y(),
                sample.xSpeed(), sample.groundSpeed(), sample.grounded(), rehearsal.settled(), rehearsal.isClosed());
    }

    /** Applies sampled native movement/pose to the actual stock player, with a 400x224 view. */
    void present(AbstractPlayableSprite player, Camera camera) {
        rehearsal.present(player, camera);
    }

    @Override public void close() { rehearsal.close(); }
}
