package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.SpecialStageViewport;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.EventKind;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.ItemKind;
import com.openggf.game.specialstage.look.LookImage;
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
 * at once, then nothing for up to four video frames. This class rolls on at the updates' own average
 * rate, and is as close to the player's hands as the original. Between two updates it blends them.
 * Until the next one arrives it carries everything on the way it was going, for at most 2.5 updates,
 * and lets any wrong guess fade. It never runs the stage early, late or faster.</p>
 *
 * <p>Only movement is smoothed. A jump, a landing, a touch, a runner's picture and the counters show
 * in the first picture after the stage knows of them.</p>
 */
public final class HalfpipeMotion extends LookMotion<HalfpipeTick> {
    public HalfpipeMotion() {
        super(38, 2.5);
    }

    /** A wrong guess about a runner fades by two thirds in this time. */
    private static final double SURPRISE_SECONDS = 0.03;
    /** A runner further off than this was put somewhere else, not misjudged. */
    private static final double SURPRISE_LIMIT = 40;
    /**
     * Messages and the stars behind it all follow this many updates later, so that they always move between two that
     * are known. Nobody can foresee where they stop, and nobody waits for them.
     */
    private static final double UNHURRIED = 1;
    private static final double EVENT_SECONDS = 3;
    private static final double LEAVE_SECONDS = 1;
    /** A look may draw this many pixels around a sprite. Further off the top or the bottom it is out of sight. */
    private static final int OUTLINE = 8;
    /** What a knocked-out ring's speed gains each update, in pixels (Obj5B_Main, s2.asm:71463-71475). */
    private static final double RING_FALL = (0x38 + 0x80) / 256.0;
    /** An item this close to the camera, in pictures, is passing it, and one this close has passed it. */
    private static final double PASSING = HalfpipeTrack.ITEM_AHEAD + 0.25, PASSED = 0.1;
    private static final int PASSING_UPDATES = 2;
    private static final long UPDATES_PER_PICTURE = 5;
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

    /** Nobody has seen a guess that could turn out to be wrong. */
    @Override public void follow(double now) {
        super.follow(now);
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
        // Also for a display that is chosen, or a rewind that ends, while the rings are on their way.
        if (tick.archStep() >= 0 && (last == null || last.archStep() < 0)) checkpoint(tick);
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
        HalfpipeTick earlier = tick(index - 1), before = tick(index), latest = newest();

        frame.stage = before.stage();
        frame.track = before.track();
        frame.s = glide(earlier.s(), before.s(), tick(index + 1).s(), tick(index + 2).s(), index, newest, f);
        frame.speed = (index < newest ? tick(index + 1).s() - before.s() : before.s() - earlier.s()) * rate;
        frame.time = blend(earlier.time(), before.time(), tick(index + 1).time(), index, f);
        frame.camera.follow(frame.track, frame.s);
        frame.playerAhead = frame.track.along(frame.s, HalfpipeTrack.PLAYER_DISTANCE) - frame.s;
        frame.sonicRings = latest.sonicRings();
        frame.tailsRings = latest.tailsRings();
        frame.rings = latest.rings();
        frame.ringsToGo = latest.ringsToGo();
        frame.ringsToGoShown = latest.ringsToGoShown();
        frame.players = players(index, f, seconds);
        frame.items = items(index, f);
        frame.spilledRings = with(rings, RING_FALL, shown, index < newest
                ? slide(before.spilledRings(), tick(index + 1).spilledRings(), f)
                : slide(before.spilledRings(), earlier.spilledRings(), -f));
        frame.events = events();
        LookImage ring = rainbow(before);
        if (ring != null) frame.archRing = ring;
        skyAndMessages(Math.clamp(shown - UNHURRIED, oldest, newest));
        frame.overlay.addAll(latest.counters());
        lastShown = shown;
        lastNewest = newest;
        return frame;
    }

    private void skyAndMessages(double moment) {
        long index = (long) moment;
        double f = moment - index;
        HalfpipeTick before = tick(index), after = tick(index + 1);
        frame.skyScrollX = (float) mix(before.skyScrollX(), after.skyScrollX(), f);
        frame.skyScrollY = (float) mix(before.skyScrollY(), after.skyScrollY(), f);
        frame.overlay = new ArrayList<>(with(messages, 0, moment, slide(before.overlay(), after.overlay(), f)));
    }

    private List<HalfpipeFrame.Player> players(long index, double f, double seconds) {
        List<HalfpipeFrame.Player> out = new ArrayList<>(2);
        for (HalfpipeTick.Player now : newest().players()) {
            HalfpipeTick.Player a = find(tick(index), now), b = find(tick(index + 1), a), c = find(tick(index - 1), a);
            HalfpipeFrame.Player p = new HalfpipeFrame.Player();
            p.role = now.role();
            p.visible = now.visible();
            p.body = now.body();
            p.tails = now.tails();
            p.bodyPicture = now.bodyPicture();
            p.nativeX = (float) blend(c.nativeX(), a.nativeX(), b.nativeX(), index, f);
            p.nativeY = (float) blend(c.nativeY(), a.nativeY(), b.nativeY(), index, f);
            p.jumping = now.jumping();
            p.hurt = now.hurt();
            p.invulnerable = now.invulnerable();
            double[] at = where(now, shown, newest, scratchA), off = surprise(now, seconds);
            double z = at[2] + off[2];
            place(p, (at[0] + off[0]) / z, (at[1] + off[1]) / z, z);
            if (now.shadow() != null) {
                LookSprite shadow = or(a.shadow(), now.shadow()), next = or(b.shadow(), shadow), last = or(c.shadow(), shadow);
                p.shadow = now.shadow().image;
                p.shadowX = p.screenX + (float) (blend(last.x, shadow.x, next.x, index, f) - p.nativeX) * LookTarget.H32_PIXEL_ASPECT;
                p.shadowY = p.screenY + (float) blend(last.y, shadow.y, next.y, index, f) - p.nativeY;
            }
            out.add(p);
        }
        return out;
    }

    private static LookSprite or(LookSprite sprite, LookSprite other) {
        return sprite == null ? other : sprite;
    }

    /** A runner's ss_x, ss_y and ss_z at a moment, going by the updates up to {@code known}. */
    private double[] where(HalfpipeTick.Player like, double moment, long known, double[] out) {
        long index = Math.min(known, (long) Math.floor(moment));
        double f = moment - index;
        HalfpipeTick.Player b = find(tick(index), like), a = find(tick(index - 1), b);
        HalfpipeTick.Player c = index < known ? find(tick(index + 1), b) : b, d = index + 1 < known ? find(tick(index + 2), c) : c;
        out[2] = glide(a.z(), b.z(), c.z(), d.z(), index, known, f);
        if (index >= known) {
            out[0] = mix(b.x(), b.nextX(), f);
            out[1] = mix(b.y(), b.nextY(), f);
            // Nobody falls through the pipe (SSPlayer_DoLevelCollision, s2.asm:69600-69622), and who runs on it stays on it.
            double reach = Math.hypot(out[0], out[1]) / out[2];
            if (!b.jumping() || out[1] > 0 && reach > 1) {
                out[0] /= reach;
                out[1] /= reach;
            }
            return out;
        }
        boolean last = index + 1 >= known;
        out[0] = curve(a.x(), b.x(), c.x(), last ? c.nextX() : d.x(), f);
        out[1] = curve(a.y(), b.y(), c.y(), last ? c.nextY() : d.y(), f);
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
        HalfpipeTick before = tick(index);
        boolean late = index >= newest;
        List<HalfpipeFrame.Item> out = new ArrayList<>(before.items().size());
        for (HalfpipeTick.Item a : before.items()) {
            HalfpipeTick.Item b = find(tick(late ? index - 1 : index + 1), a.id()), now = find(newest(), a.id());
            // A touch shows at once.
            if (now != null && now.touched() && !a.touched()) out.add(item(now, now, 0));
            else out.add(item(a, b == null ? a : b, late ? -f : f));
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

    /** An item on its way from {@code a} to {@code b}. Only the emerald moves along the track, always just ahead of the camera. */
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
        item.sprite = a.sprite();
        item.shadow = a.shadow() == null ? null : a.shadow().image;
        place(item.s, item.degrees, item.kind == ItemKind.EMERALD ? HalfpipeTrack.EMERALD_RADIUS
                : HalfpipeTrack.ITEM_RADIUS, 0, item.world);
        return item;
    }

    private void place(double s, double degrees, double radius, double lift, double[] out) {
        double a = Math.toRadians(degrees);
        frame.track.pose(s, pose).at(Math.sin(a) * radius, lift - Math.cos(a) * radius, 0, out);
    }

    /** The sprites of one update on their way to those of another, or with a negative {@code f} further away from them. */
    private static List<LookSprite> slide(List<LookSprite> sprites, List<LookSprite> others, double f) {
        if (f == 0 || others == sprites) return sprites;
        List<LookSprite> out = new ArrayList<>(sprites.size());
        for (LookSprite a : sprites) {
            LookSprite b = same(others, a);
            // Anything that jumps across the screen was placed there, not moved there.
            boolean moves = b != null && Math.abs(b.x - a.x) < 40 && Math.abs(b.y - a.y) < 40;
            out.add(moves ? a.movedTo((float) mix(a.x, b.x, f), (float) mix(a.y, b.y, f)) : a);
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

    private List<LookSprite> with(List<Leaving> leaving, double fall, double moment, List<LookSprite> sprites) {
        List<LookSprite> out = sprites;
        for (Leaving l : leaving) {
            double updates = moment - l.index;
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
        happenings.removeIf(h -> (index - h.index) / rate > EVENT_SECONDS + 1);
        if (touchedAt.size() > 256) touchedAt.values().removeIf(at -> index - at > 1000);
    }

    private void checkpoint(HalfpipeTick tick) {
        double arch = tick.track().hoopNear(tick.s() + HalfpipeTrack.RINGED - tick.archStep());
        happenings.add(new Happening(EventKind.CHECKPOINT, ++eventCount, newest + 1 - tick.archStep() * UPDATES_PER_PICTURE, arch, 0, null, false));
    }

    /** The picture that all of a checkpoint's rings have. */
    private static LookImage rainbow(HalfpipeTick tick) {
        for (LookSprite sprite : tick.overlay()) if (sprite.role == LookSprite.Role.RAINBOW) return sprite.image;
        return null;
    }

    private List<HalfpipeFrame.Event> events() {
        List<HalfpipeFrame.Event> out = new ArrayList<>(happenings.size());
        for (Happening h : happenings) {
            double age = Math.max(0, (shown - h.index) / rate);
            if (age > EVENT_SECONDS) continue;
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
        return curve(a, b, c, index + 1 >= known ? c + (c - b) : d, f);
    }

    private static double curve(double a, double b, double c, double d, double f) {
        return b + 0.5 * f * (c - a + f * (2 * a - 5 * b + 4 * c - d + f * (3 * (b - c) + d - a)));
    }
}
