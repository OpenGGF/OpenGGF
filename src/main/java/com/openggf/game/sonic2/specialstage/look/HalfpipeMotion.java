package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.SpecialStageViewport;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.EventKind;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.ItemKind;
import com.openggf.game.specialstage.look.LookMotion;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns the stage's uneven updates into motion that advances on every displayed frame.
 *
 * <p>The stage runs at its original pace, about 38 updates a second, but they come in bursts: two
 * at once, then nothing for up to four video frames. This class shows a moment about 30 ms behind
 * the newest update and rolls on at the updates' own average rate. Between two updates it blends
 * them. When the next one is late it carries everything on the way it was going, for at most
 * 2.5 updates, and lets any wrong guess fade. It never runs the stage early, late or
 * faster.</p>
 */
public final class HalfpipeMotion extends LookMotion<HalfpipeTick> {
    public HalfpipeMotion() {
        // At 1.7 updates behind the average, the rings meet the runners within 1 ms on average.
        super(38, 1.7, 2.5);
    }

    /** A wrong guess about a runner fades by two thirds in this time. */
    private static final double SURPRISE_SECONDS = 0.03;
    /** A runner further off than this was put somewhere else, not misjudged. */
    private static final double SURPRISE_LIMIT = 40;
    private static final double EVENT_SECONDS = 3;
    private static final double LEAVE_SECONDS = 1;
    /** A look may draw this many pixels around a sprite. Further off the top or the bottom it is out of sight. */
    private static final int OUTLINE = 8;
    /** What a knocked-out ring's speed gains each update, in pixels (Obj5B_Main, s2.asm:71463-71475). */
    private static final double RING_FALL = (0x38 + 0x80) / 256.0;
    /** An item this close to the camera, in pictures, is passing it, and one this close has passed it. */
    private static final double PASSING = HalfpipeTrack.ITEM_AHEAD + 0.25, PASSED = 0.1;
    private static final int PASSING_UPDATES = 2;
    /** Feet sit this many 224-high pixels from the middle of the body (word_3417A, s2.asm:69999). */
    private static final double FEET = 24;

    /** What the last picture showed, and the newest update it knew about. */
    private double lastShown;
    private long lastNewest = -1;
    private final Map<LookSprite.Role, double[]> surprises = new EnumMap<>(LookSprite.Role.class);
    private final double[] scratchA = new double[3], scratchB = new double[3];

    private record Happening(EventKind kind, long id, long index, double s, double degrees,
                             LookSprite.Role player, boolean onTrack) { }

    /** A sprite in flight that the ROM deleted at the edge of its own screen. */
    private record Leaving(LookSprite sprite, float dx, float dy, long index) { }

    private final List<Happening> happenings = new ArrayList<>();
    private final List<Leaving> messages = new ArrayList<>(), rings = new ArrayList<>();
    private final Map<Long, Long> touchedAt = new HashMap<>();
    private long eventCount;

    private final HalfpipeFrame frame = new HalfpipeFrame();
    private final HalfpipeTrack.Pose pose = new HalfpipeTrack.Pose();
    private final double[] scratch = new double[3], ray = new double[3];

    /** Forget the past, for a new stage or a rewind. */
    @Override public void reset() {
        super.reset();
        happenings.clear();
        messages.clear();
        rings.clear();
        touchedAt.clear();
        surprises.clear();
        lastNewest = -1;
    }

    /** The stage has run an update. {@code now} is in seconds. */
    public void add(HalfpipeTick tick, double now) {
        HalfpipeTick last = newest();
        if (last != null && (tick.update() != last.update() + 1 || tick.track() != last.track())) {
            // A rewind, a new stage, or updates that nobody watched.
            reset();
            last = null;
        }
        if (last != null) {
            notice(last, tick);
            if (previous() != null) {
                letGo(messages, previous().overlay(), last.overlay(), tick.overlay());
                letGo(rings, previous().spilledRings(), last.spilledRings(), tick.spilledRings());
            }
        }
        remember(tick, now);
    }

    /** The picture to show at {@code now}, in seconds on the same clock as {@link #add}. */
    public HalfpipeFrame show(double now) {
        if (newest < 0) throw new IllegalStateException("No update to show yet");
        double seconds = advance(now);
        long index = Math.min(newest, (long) Math.floor(shown));
        double f = shown - index;
        HalfpipeTick earlier = tick(index - 1), before = tick(index);

        frame.stage = before.stage();
        frame.track = before.track();
        frame.s = glide(earlier.s(), before.s(), tick(index + 1).s(), tick(index + 2).s(), index, newest, f);
        frame.speed = (index < newest ? tick(index + 1).s() - before.s() : before.s() - earlier.s()) * rate;
        frame.time = blend(earlier.time(), before.time(), tick(index + 1).time(), index, f);
        frame.camera.follow(frame.track, frame.s);
        frame.playerAhead = frame.track.along(frame.s, HalfpipeTrack.PLAYER_DISTANCE) - frame.s;
        frame.sonicRings = before.sonicRings();
        frame.tailsRings = before.tailsRings();
        frame.rings = before.rings();
        frame.ringsToGo = before.ringsToGo();
        frame.ringsToGoShown = before.ringsToGoShown();
        frame.skyScrollX = (float) blend(earlier.skyScrollX(), before.skyScrollX(), tick(index + 1).skyScrollX(), index, f);
        frame.skyScrollY = (float) blend(earlier.skyScrollY(), before.skyScrollY(), tick(index + 1).skyScrollY(), index, f);
        frame.players = players(index, f, seconds);
        frame.items = items(index, f);
        frame.spilledRings = with(rings, RING_FALL,
                slide(earlier.spilledRings(), before.spilledRings(), tick(index + 1).spilledRings(), index, f));
        frame.overlay = with(messages, 0, slide(earlier.overlay(), before.overlay(), tick(index + 1).overlay(), index, f));
        frame.shadows = slide(earlier.shadows(), before.shadows(), tick(index + 1).shadows(), index, f);
        frame.events = events();
        lastShown = shown;
        lastNewest = newest;
        return frame;
    }

    private List<HalfpipeFrame.Player> players(long index, double f, double seconds) {
        HalfpipeTick before = tick(index), after = tick(index + 1);
        List<HalfpipeFrame.Player> out = new ArrayList<>(before.players().size());
        for (HalfpipeTick.Player a : before.players()) {
            HalfpipeTick.Player b = find(after, a), c = find(tick(index - 1), a);
            HalfpipeFrame.Player p = new HalfpipeFrame.Player();
            p.role = a.role();
            p.visible = a.visible();
            p.body = a.body();
            p.tails = a.tails();
            p.bodyPicture = a.bodyPicture();
            p.nativeX = (float) blend(c.nativeX(), a.nativeX(), b.nativeX(), index, f);
            p.nativeY = (float) blend(c.nativeY(), a.nativeY(), b.nativeY(), index, f);
            p.jumping = a.jumping();
            p.hurt = a.hurt();
            p.invulnerable = a.invulnerable();
            double[] at = where(a, shown, newest, scratchA), off = surprise(a, seconds);
            double z = at[2] + off[2];
            place(p, (at[0] + off[0]) / z, (at[1] + off[1]) / z, z);
            if (a.shadow() != null) {
                LookSprite next = b.shadow() == null ? a.shadow() : b.shadow(), last = c.shadow() == null ? a.shadow() : c.shadow();
                p.shadow = a.shadow().image;
                p.shadowX = p.screenX + (float) (blend(last.x, a.shadow().x, next.x, index, f) - p.nativeX) * LookTarget.H32_PIXEL_ASPECT;
                p.shadowY = p.screenY + (float) blend(last.y, a.shadow().y, next.y, index, f) - p.nativeY;
            }
            out.add(p);
        }
        return out;
    }

    /** A runner's ss_x, ss_y and ss_z at a moment, going by the updates up to {@code known}. */
    private double[] where(HalfpipeTick.Player like, double moment, long known, double[] out) {
        long index = Math.min(known, (long) Math.floor(moment));
        double f = moment - index;
        HalfpipeTick.Player b = find(tick(index), like), a = find(tick(index - 1), b);
        HalfpipeTick.Player c = index < known ? find(tick(index + 1), b) : b, d = index + 1 < known ? find(tick(index + 2), c) : c;
        out[0] = glide(a.x(), b.x(), c.x(), d.x(), index, known, f);
        out[1] = glide(a.y(), b.y(), c.y(), d.y(), index, known, f);
        out[2] = glide(a.z(), b.z(), c.z(), d.z(), index, known, f);
        return out;
    }

    /** How far the last picture's guess about a runner turned out to be off, fading away. */
    private double[] surprise(HalfpipeTick.Player like, double seconds) {
        double[] off = surprises.computeIfAbsent(like.role(), ignored -> new double[3]);
        if (lastNewest >= oldest && newest > lastNewest) {
            double[] guess = where(like, lastShown, lastNewest, scratchB);
            for (int i = 0; i < 3; i++) off[i] += guess[i];
            double[] truth = where(like, lastShown, newest, scratchB);
            for (int i = 0; i < 3; i++) off[i] -= truth[i];
            if (Math.abs(off[0]) + Math.abs(off[1]) + Math.abs(off[2]) > SURPRISE_LIMIT) java.util.Arrays.fill(off, 0);
        }
        double fade = Math.exp(-seconds / SURPRISE_SECONDS);
        for (int i = 0; i < 3; i++) off[i] *= fade;
        return off;
    }

    /** {@code x} and {@code y} (down) are in running circles, {@code z} is the ROM's ss_z: that circle's radius in pixels. */
    private void place(HalfpipeFrame.Player p, double x, double y, double z) {
        HalfpipeCamera camera = frame.camera;
        p.reach = Math.hypot(x, y);
        p.degrees = p.reach < 1e-6 ? 0 : Math.toDegrees(Math.atan2(x, y));
        // Every runner's circle has the same middle on the screen, whatever its size (Obj09, s2.asm:69197).
        frame.track.pose(frame.s + frame.playerAhead, pose).at(0, HalfpipeTrack.ORBIT_LIFT, 0, scratch);
        camera.project(scratch, 0, scratch);
        double middleX = scratch[0], middleY = scratch[1];
        p.screenX = (float) (middleX + x * z);
        p.screenY = (float) (middleY + y * z);
        // Our runners all keep to one circle in the world, so a wider one on the screen is a nearer one.
        p.ahead = ahead(frame.track, frame.s, z);
        camera.toView(frame.track.pose(frame.s + p.ahead, pose).position, scratch);
        double depth = scratch[2];
        camera.ray(p.screenX, p.screenY, 0, ray);
        double along = 0;
        for (int i = 0; i < 3; i++) along += ray[i] * camera.forward[i];
        for (int i = 0; i < 3; i++) p.world[i] = camera.eye[i] + ray[i] * depth / along;

        // The shadow lies straight below the body, not out along its angle, so it stays on the
        // floor when a jump crosses the pipe (loc_33D02 and loc_3416A, s2.asm:69561 and 69976).
        double a = Math.asin(Math.max(-1, Math.min(1, x)));
        camera.ray(middleX + Math.sin(a) * (z + FEET), middleY + Math.cos(a) * (z + FEET), 0, ray);
        if (!hitPipe(p)) {
            p.groundS = frame.s + p.ahead;
            p.groundDegrees = Math.toDegrees(a);
            frame.track.pose(p.groundS, pose).around(p.groundDegrees, 1, p.ground);
        }
    }

    /** How many pictures ahead of the camera at {@code s} a running circle of {@code z} pixels is. */
    private static double ahead(HalfpipeTrack track, double s, double z) {
        return track.along(s, HalfpipeTrack.ORBIT_RADIUS * HalfpipeCamera.FOCAL / z) - s;
    }

    private boolean hitPipe(HalfpipeFrame.Player p) {
        double near = 0.5, far = 8;
        if (across(near) >= 1 || across(far) < 1) return false;
        for (int i = 0; i < 24; i++) {
            double mid = (near + far) / 2;
            if (across(mid) < 1) near = mid; else far = mid;
        }
        across(near);
        if (local[1] > 0) return false; // over the rim: no pipe there
        p.groundS = localS;
        p.groundDegrees = Math.toDegrees(Math.atan2(local[0], -local[1]));
        for (int i = 0; i < 3; i++) p.ground[i] = frame.camera.eye[i] + ray[i] * near;
        return true;
    }

    private final double[] local = new double[2];
    private double localS;
    private final HalfpipeTrack.Pose hitPose = new HalfpipeTrack.Pose();

    /** Distance from the pipe's centre line of the point {@code t} along {@link #ray}. */
    private double across(double t) {
        double[] eye = frame.camera.eye;
        double s = frame.s + t / HalfpipeTrack.UNITS_PER_PICTURE;
        for (int i = 0; i < 4; i++) {
            frame.track.pose(s, hitPose);
            double x = eye[0] + ray[0] * t - hitPose.position[0];
            double y = eye[1] + ray[1] * t - hitPose.position[1];
            double z = eye[2] + ray[2] * t - hitPose.position[2];
            local[0] = x * hitPose.right[0] + y * hitPose.right[1] + z * hitPose.right[2];
            local[1] = x * hitPose.up[0] + y * hitPose.up[1] + z * hitPose.up[2];
            s += (x * hitPose.forward[0] + y * hitPose.forward[1] + z * hitPose.forward[2])
                    / HalfpipeTrack.UNITS_PER_PICTURE;
        }
        localS = s;
        return Math.hypot(local[0], local[1]);
    }

    private List<HalfpipeFrame.Item> items(long index, double f) {
        HalfpipeTick before = tick(index), after = tick(index + 1);
        List<HalfpipeFrame.Item> out = new ArrayList<>(before.items().size());
        for (HalfpipeTick.Item a : before.items()) {
            HalfpipeTick.Item b = find(after, a.id());
            out.add(item(a, b == null ? a : b, index < newest ? f : 0));
        }
        // The stage lets go of a ring or a bomb level with the camera, where a wide screen still shows it.
        for (int back = 1; back <= PASSING_UPDATES; back++) {
            HalfpipeTick then = tick(index - back);
            for (HalfpipeTick.Item a : then.items()) {
                if (a.touched() || a.kind() == ItemKind.EMERALD || a.s() - then.s() > PASSING || a.s() - frame.s < PASSED
                        || find(before, a.id()) != null || find(tick(index - back + 1), a.id()) != null) continue;
                out.add(item(a, a, 0));
            }
        }
        out.sort((a, b) -> Double.compare(b.ahead, a.ahead));
        return out;
    }

    private static HalfpipeTick.Item find(HalfpipeTick tick, long id) {
        for (HalfpipeTick.Item item : tick.items()) if (item.id() == id) return item;
        return null;
    }

    /** An item on its way from {@code a} to {@code b}. It stays put on the track while the next update is late. */
    private HalfpipeFrame.Item item(HalfpipeTick.Item a, HalfpipeTick.Item b, double f) {
        HalfpipeFrame.Item item = new HalfpipeFrame.Item();
        item.id = a.id();
        item.kind = a.kind();
        item.s = mix(a.s(), b.s(), f);
        item.ahead = item.s - frame.s;
        item.degrees = HalfpipeTrack.degrees(a.angle());
        item.touched = a.touched();
        Long since = touchedAt.get(a.id());
        item.age = a.touched() && since != null ? Math.max(0, (shown - since) / rate) : 0;
        item.sprite = a.sprite() == null || b.sprite() == null ? a.sprite() : a.sprite().movedTo(
                (float) mix(a.sprite().x, b.sprite().x, Math.min(1, f)), (float) mix(a.sprite().y, b.sprite().y, Math.min(1, f)));
        item.shadow = a.shadow() == null ? null : a.shadow().image;
        place(item.s, item.degrees, item.kind == ItemKind.EMERALD ? HalfpipeTrack.EMERALD_RADIUS
                : HalfpipeTrack.ITEM_RADIUS, 0, item.world);
        return item;
    }

    private void place(double s, double degrees, double radius, double lift, double[] out) {
        double a = Math.toRadians(degrees);
        frame.track.pose(s, pose).at(Math.sin(a) * radius, lift - Math.cos(a) * radius, 0, out);
    }

    /** The sprites of update {@code index}, on their way to the next one, or carried on when that is late. */
    private List<LookSprite> slide(List<LookSprite> earlier, List<LookSprite> before,
                                       List<LookSprite> after, long index, double f) {
        if (f == 0) return before;
        boolean late = index >= newest;
        List<LookSprite> other = late ? earlier : after;
        if (other == before) return before;
        double way = late ? -f : f;
        List<LookSprite> out = new ArrayList<>(before.size());
        for (LookSprite a : before) {
            LookSprite b = same(other, a);
            // Anything that jumps across the screen was placed there, not moved there.
            boolean moves = b != null && Math.abs(b.x - a.x) < 40 && Math.abs(b.y - a.y) < 40;
            out.add(moves ? a.movedTo((float) mix(a.x, b.x, way), (float) mix(a.y, b.y, way)) : a);
        }
        return out;
    }

    /**
     * On a wide screen a letter must fly on past the ROM's edges, not vanish in the middle of the picture
     * (Obj5A_TextFlyout, s2.asm:72126-72142). What the ROM takes away further in, such as the checkpoint's
     * hand, goes at once.
     */
    private void letGo(List<Leaving> leaving, List<LookSprite> earlier, List<LookSprite> last, List<LookSprite> now) {
        leaving.removeIf(l -> (newest - l.index) / rate > LEAVE_SECONDS + 1);
        for (LookSprite sprite : last) {
            LookSprite from = same(earlier, sprite);
            if (from == null || same(now, sprite) != null) continue;
            float dx = sprite.x - from.x, dy = sprite.y - from.y;
            boolean out = sprite.x + dx < 0 || sprite.x + dx >= SpecialStageViewport.H32_WIDTH || sprite.y + dy < 0;
            if (out) leaving.add(new Leaving(sprite, dx, dy, newest));
        }
    }

    private List<LookSprite> with(List<Leaving> leaving, double fall, List<LookSprite> sprites) {
        List<LookSprite> out = sprites;
        for (Leaving l : leaving) {
            double updates = shown - l.index;
            if (updates < 0 || updates / rate > LEAVE_SECONDS) continue;
            if (out == sprites) out = new ArrayList<>(sprites);
            out.removeIf(sprite -> sprite.id == l.sprite.id && sprite.role == l.sprite.role);
            LookSprite flown = l.sprite.movedTo((float) (l.sprite.x + l.dx * updates),
                    (float) (l.sprite.y + l.dy * updates + fall * updates * (updates + 1) / 2));
            float top = flown.y - flown.image.originY;
            if (top + flown.image.height > -OUTLINE && top < SpecialStageViewport.NATIVE_HEIGHT + OUTLINE) out.add(flown);
        }
        return out;
    }

    private static LookSprite same(List<LookSprite> sprites, LookSprite like) {
        for (LookSprite sprite : sprites) if (sprite.id == like.id && sprite.role == like.role) return sprite;
        return null;
    }

    private void notice(HalfpipeTick before, HalfpipeTick after) {
        long index = newest + 1;
        for (HalfpipeTick.Item b : after.items()) {
            if (!b.touched() || touchedAt.containsKey(b.id())) continue;
            touchedAt.put(b.id(), index);
            double degrees = HalfpipeTrack.degrees(b.angle());
            LookSprite.Role who = null;
            double nearest = Double.MAX_VALUE;
            for (HalfpipeTick.Player p : after.players()) {
                double away = Math.abs(degrees - Math.toDegrees(Math.atan2(p.x(), p.y())));
                away = Math.min(away, 360 - away);
                if (away < nearest) {
                    nearest = away;
                    who = p.role();
                }
            }
            EventKind kind = switch (b.kind()) {
                case RING -> EventKind.RING;
                case BOMB -> EventKind.BOMB;
                case EMERALD -> EventKind.EMERALD;
            };
            happenings.add(new Happening(kind, ++eventCount, index, b.s(), degrees, who, true));
        }
        for (HalfpipeTick.Player b : after.players()) {
            HalfpipeTick.Player a = find(before, b);
            EventKind kind = b.hurt() && !a.hurt() ? EventKind.HURT
                    : b.jumping() && !a.jumping() ? EventKind.JUMP
                    : a.jumping() && !b.jumping() && !b.hurt() ? EventKind.LAND : null;
            if (kind == null) continue;
            happenings.add(new Happening(kind, ++eventCount, index, after.s() + ahead(after.track(), after.s(), b.z()),
                    Math.toDegrees(Math.atan2(b.x(), b.y())), b.role(), true));
        }
        if (hasRainbow(after) && !hasRainbow(before)) {
            happenings.add(new Happening(EventKind.CHECKPOINT, ++eventCount, index, after.s(), 0, null, false));
        }
        happenings.removeIf(h -> (index - h.index) / rate > EVENT_SECONDS + 1);
        if (touchedAt.size() > 256) touchedAt.values().removeIf(at -> index - at > 1000);
    }

    private static boolean hasRainbow(HalfpipeTick tick) {
        for (LookSprite sprite : tick.overlay()) if (sprite.role == LookSprite.Role.RAINBOW) return true;
        return false;
    }

    private List<HalfpipeFrame.Event> events() {
        List<HalfpipeFrame.Event> out = new ArrayList<>(happenings.size());
        for (Happening h : happenings) {
            double age = (shown - h.index) / rate;
            if (age < 0 || age > EVENT_SECONDS) continue;
            HalfpipeFrame.Event event = new HalfpipeFrame.Event();
            event.kind = h.kind;
            event.id = h.id;
            event.age = age;
            event.s = h.s;
            event.degrees = h.degrees;
            event.player = h.player;
            switch (h.kind) {
                case RING, BOMB -> place(h.s, h.degrees, HalfpipeTrack.ITEM_RADIUS, 0, event.world);
                case EMERALD -> place(h.s, h.degrees, HalfpipeTrack.EMERALD_RADIUS, 0, event.world);
                case JUMP, LAND, HURT -> place(h.s, h.degrees, HalfpipeTrack.ORBIT_RADIUS, HalfpipeTrack.ORBIT_LIFT, event.world);
                case CHECKPOINT -> { }
            }
            out.add(event);
        }
        return out;
    }

    private static HalfpipeTick.Player find(HalfpipeTick tick, HalfpipeTick.Player like) {
        for (HalfpipeTick.Player p : tick.players()) if (p.role() == like.role()) return p;
        return like;
    }

    private static double mix(double a, double b, double f) {
        return a + (b - a) * f;
    }

    /** Between b and c, or on from b the way it came from a when c is late. */
    private double blend(double a, double b, double c, long index, double f) {
        return index < newest ? mix(b, c, f) : b + (b - a) * f;
    }

    /**
     * The same along a curve, so speed does not jump at each update: Catmull-Rom through b and c.
     * An update that is not known yet counts as more of the same.
     */
    private static double glide(double a, double b, double c, double d, long index, long known, double f) {
        if (index >= known) return b + (b - a) * f;
        if (index + 1 >= known) d = c + (c - b);
        return b + 0.5 * f * (c - a + f * (2 * a - 5 * b + 4 * c - d + f * (3 * (b - c) + d - a)));
    }
}
