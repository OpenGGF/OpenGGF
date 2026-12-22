package sonicbros.view;

import com.openggf.mods.scene.*;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import sonicbros.content.Roster;
import sonicbros.content.SelectPose;
import sonicbros.sim.*;

/** ROM-backed draw checks; invoked by {@link StageArtTest} with the S3K ROM. */
public final class FacingChecks {
    private record Draw(SceneSprite sprite, float x, float y, SceneDraw style) { }
    private static final List<Draw> draws = new ArrayList<>();
    private static final SceneCanvas canvas = (SceneCanvas) Proxy.newProxyInstance(
            SceneCanvas.class.getClassLoader(), new Class<?>[] { SceneCanvas.class }, (proxy, method, args) -> {
                if (method.getName().equals("draw") && args[0] instanceof SceneSprite sprite) {
                    draws.add(new Draw(sprite, (float) args[1], (float) args[2], (SceneDraw) args[3]));
                }
                if (method.getName().equals("height")) return 224;
                return null;
            });

    public static void check(SceneRomArt rom) {
        Art art = new Art(rom);
        FighterArt painter = new FighterArt(art);
        Roster roster = new Roster();
        for (int phase = 0; phase < 3; phase++) {
            SceneSprite flame = art.prop("flame" + phase);
            require(flame.width() == 18 && flame.height() == 10 && flame.originX() == 0,
                    "horizontal flame pivots at its base");
            require((flame.image().pixel(0, 5) >>> 24) == 255
                    && (flame.image().pixel(17, 5) >>> 24) < 255, "flame fades toward rightward tip");
        }
        for (FighterDef def : roster.all()) for (int side : new int[] {-1, 1}) {
            Rules rules = new Rules();
            rules.itemFrequency = 0;
            Match match = new Match(rules, Arena.flat(288, false), List.of(
                    new Match.Entrant(def, 0, 0, 0), new Match.Entrant(roster.byId("sonic"), 0, 1, 0)), 1);
            match.countdown = 0;
            Fighter fighter = match.fighters.get(0);
            fighter.state = Fighter.State.AIR;
            fighter.ground = -1;
            fighter.x = match.arena.ledgeX(side) + side * (fighter.halfWidth() + 2);
            fighter.y = match.arena.ledgeY(side) + 15;
            fighter.vy = 1;
            fighter.facing = side;
            match.step(new Pad[] {Pad.none(), Pad.none()});
            require(fighter.state == Fighter.State.LEDGE && fighter.facing == -side,
                    def.id + " faces inward on first catch at side " + side);
        }
        for (int facing : new int[] {-1, 1}) {
            // Raw-ROM directions were checked in the decoded mappings, independently of renderer defaults.
            for (boolean superForm : new boolean[] {false, true}) {
                painter.superForm = superForm;
                checkPose(painter, "sonic", roster.byId("sonic").poses.ledge()[0], facing, facing > 0);
            }
            painter.superForm = false;
            checkPose(painter, "knuckles", roster.byId("knuckles").poses.ledge()[0], facing, facing > 0);
            for (int frame : new int[] {0, 1, 8, 9, 16, 18, 20, 21}) {
                checkPose(painter, "mecha", frame, facing, facing > 0);
            }
            for (int frame : new int[] {0, 1, 3}) {
                checkPose(painter, "rhinobot", frame, facing, frame == 3 ? facing < 0 : facing > 0);
            }
            for (var slot : new FighterDef.Slot[] {FighterDef.Slot.JAB, FighterDef.Slot.FTILT,
                    FighterDef.Slot.FSMASH, FighterDef.Slot.FAIR, FighterDef.Slot.NSPEC, FighterDef.Slot.BAIR}) {
                for (int pose : roster.byId("knuckles").move(slot).pose) {
                    if ((pose & 0xFFFF) == 0xDE) checkPose(painter, "knuckles", pose, facing,
                            slot == FighterDef.Slot.BAIR ? facing > 0 : facing < 0);
                }
            }
            for (var slot : new FighterDef.Slot[] {FighterDef.Slot.DTILT, FighterDef.Slot.BAIR, FighterDef.Slot.DSPEC}) {
                for (int pose : roster.byId("rhinobot").move(slot).pose) {
                    checkPose(painter, "rhinobot", pose, facing, facing > 0);
                }
            }
            for (String id : new String[] {"sonic", "tails", "knuckles", "mecha", "rhinobot"}) {
                int pose = roster.byId(id).poses.skid()[0];
                checkPose(painter, id, pose, facing, id.equals("mecha") || id.equals("rhinobot") ? facing < 0 : facing > 0);
            }
            for (String id : new String[] {"sonic", "tails"}) {
                checkPose(painter, id, roster.byId(id).poses.lying()[0], facing, facing > 0);
            }
            // Arm, body and legs must all share the final mirror, including translated origins.
            for (int pose : new int[] {Roster.ROBO_AIM, Roster.ROBO_PUNCH, Roster.ROBO_KICK, Roster.ROBO_SPIN}) {
                for (int flag : new int[] {0, Roster.FLIP}) for (long tick : new long[] {0, 3}) {
                    draw(painter, "eggrobo", pose | flag, facing, tick);
                    boolean flip = (facing > 0) ^ (flag != 0) ^ (pose == Roster.ROBO_SPIN && tick == 0);
                    double sign = flip ? -1 : 1;
                    require(draws.size() == 3, "Egg Robo pieces");
                    for (Draw d : draws) require(d.style.flipX() == flip, "Egg Robo piece flip");
                    double gun = pose == Roster.ROBO_AIM ? -38 : pose == Roster.ROBO_PUNCH ? -44 : -28;
                    require(draws.get(2).x == 100 + gun * sign, "Egg Robo arm origin");
                    require(draws.get(0).x == 100 + (-12 + (pose == Roster.ROBO_KICK ? -10 : 0)) * sign,
                            "Egg Robo leg origin");
                }
            }
        }
        // A spinning pose must retain its turn, even if a static use of that mapping is corrected.
        require((roster.byId("sonic").move(FighterDef.Slot.DSMASH).pose[17] & Roster.FLIP) == 0,
                "Sonic full rotation is not globally normalised");
        tailsTails(art, painter, roster);
        selectPoses(art, painter, roster);
    }

    /**
     * Tails' tails follow Obj_Tails_Tail_AniSelection (sonic3k.asm:30116-30155): balance, its dummy neighbour and
     * HaulAss frames draw none, and the ball's directional tails trail his velocity (loc_15A3C,
     * sonic3k.asm:29603-29646). No Tails pose uses $A7/$A8, which the game only shows upside down without tails.
     */
    private static void tailsTails(Art art, FighterArt painter, Roster roster) {
        FighterDef tails = roster.byId("tails");
        java.util.List<int[]> poses = new ArrayList<>(List.of(tails.poses.fall(), tails.poses.jump()));
        for (Move move : tails.moves.values()) poses.add(move.pose);
        poses.add(new int[] {tails.forwardThrow.pose(), tails.backThrow.pose(), tails.upThrow.pose(), tails.downThrow.pose()});
        for (int[] set : poses) for (int pose : set) {
            require((pose & 0xFFFF) != 0xA7 && (pose & 0xFFFF) != 0xA8, "Tails never uses $A7/$A8");
        }
        for (int pose : new int[] {0x9A, 0x9B, 0xA4, 0xC3, 0xC4}) {
            draw(painter, "tails", pose, 1, 0);
            require(draws.size() == 1, "no tails behind Tails' frame " + Integer.toHexString(pose));
        }
        // {velocity x, y, facing, tails frame at tick 0, mirrored x, mirrored y}
        int[][] cases = {{0, 3, 1, 0xD, 1, 1}, {0, 3, -1, 0xD, 0, 1}, {3, 0, 1, 5, 0, 0}, {-3, 0, -1, 5, 1, 0}};
        for (int[] k : cases) {
            painter.motionX = k[0];
            painter.motionY = k[1];
            draw(painter, "tails", tails.poses.fall()[0], k[2], 0);
            painter.motionX = 0;
            painter.motionY = 0;
            require(draws.size() == 2, "falling Tails draws his tails");
            Draw tail = draws.get(0);
            require(same(tail.sprite, art.costumed("tails_tails", k[3], "tails", 0))
                    && tail.style.flipX() == (k[4] == 1) && tail.style.flipY() == (k[5] == 1),
                    "directional tails for velocity (" + k[0] + ", " + k[1] + ") facing " + k[2]);
        }
    }

    /** The character select confirm poses draw real ROM frames, with their pieces where the ROM puts them. */
    private static void selectPoses(Art art, FighterArt painter, Roster roster) {
        for (FighterDef def : roster.all()) {
            SelectPose pose = SelectPose.of(def.id);
            int idle = def.id.equals("eggrobo") ? Roster.ROBO_IDLE : def.poses.idle()[0];
            int end = pose == null ? 30 : pose.length() + 60;
            for (long since = -1; since < end; since++) {
                select(painter, def.id, idle, since, 1000 + since);
                require(!draws.isEmpty(), def.id + " draws at " + since);
                for (Draw d : draws) require(d.sprite.width() > 1, def.id + " real ROM art at " + since);
            }
        }
        // Sonic wags with his raised finger: AniSonic13's $B1 eight frames into the wag.
        select(painter, "sonic", 0xBA, 56, 0);
        require(same(draws.get(0).sprite, art.costumed("sonic", 0xB1, "sonic", 0)), "Sonic's wag frame");
        // Knuckles boxes, then is back on his stand.
        select(painter, "knuckles", 0x56, 0, 0);
        require(same(draws.get(0).sprite, art.costumed("knuckles", 0xD7, "knuckles", 0)), "Knuckles' guard");
        select(painter, "knuckles", 0x56, SelectPose.knuckles().length(), 0);
        require(same(draws.get(0).sprite, art.costumed("knuckles", 0x56, "knuckles", 0)), "Knuckles back to idle");
        // Robotnik's head laughs 1, 0, 1 over the Egg Mobile.
        select(painter, "robotnik", Roster.EGG_IDLE, 0, 0);
        require(same(draws.get(0).sprite, art.costumed("ship", 1, "robotnik", 0)), "Robotnik's laugh head 1");
        select(painter, "robotnik", Roster.EGG_IDLE, 6, 0);
        require(same(draws.get(0).sprite, art.costumed("ship", 0, "robotnik", 0)), "Robotnik's laugh head 0");
        // Rhinobot's dust kicks up behind him, mirrored with him, and is gone after 24 ticks.
        select(painter, "rhinobot", 0, 0, 0);
        require(draws.size() == 2, "Rhinobot and his dust");
        Draw body = draws.get(0);
        Draw dust = draws.get(1);
        require(same(dust.sprite, art.frame("rhinobot", 4)), "dust frame 4 first");
        require(dust.style.flipX() == body.style.flipX(), "dust mirrors with the body");
        require(dust.x == body.x + (body.style.flipX() ? -0x10 : 0x10) && dust.y == body.y + 8, "dust at ($10, 8)");
        select(painter, "rhinobot", 0, 24, 0);
        require(draws.size() == 1, "the dust is deleted after its second 4-7");
        // Egg Robo's laser blinks on odd ticks ahead of his arm, fires, and is not drawn past the clip.
        select(painter, "eggrobo", Roster.ROBO_IDLE, 0, 1);
        require(draws.size() == 4, "the charging laser shows on an odd tick");
        Draw gun = draws.get(2);
        Draw laser = draws.get(3);
        double sign = gun.style.flipX() ? -1 : 1;
        require(same(laser.sprite, art.costumed("eggrobo", 7, "eggrobo", 0)), "laser frame 7");
        require(laser.x == gun.x + 0xB * sign && laser.y == gun.y - 4, "laser at ($B, -4) from the arm");
        select(painter, "eggrobo", Roster.ROBO_IDLE, 0, 2);
        require(draws.size() == 3, "the charging laser is hidden on an even tick");
        select(painter, "eggrobo", Roster.ROBO_IDLE, SelectPose.LASER_BLINK + 2, 2);
        require(draws.size() == 4 && draws.get(3).x == laser.x - 2 * SelectPose.LASER_SPEED * sign, "the laser flies");
        select(painter, "eggrobo", Roster.ROBO_IDLE, SelectPose.LASER_BLINK + 40, 2);
        require(draws.size() == 3, "the laser has left the panel");
    }

    private static void select(FighterArt painter, String id, int idle, long since, long tick) {
        draws.clear();
        painter.drawSelect(canvas, id, idle, since, 100, 100, 80, 1, 1, 0, 54, 92, tick);
    }

    private static boolean same(SceneSprite a, SceneSprite b) {
        return a.width() == b.width() && a.height() == b.height() && a.originX() == b.originX()
                && a.originY() == b.originY() && java.util.Arrays.equals(a.image().pixels(), b.image().pixels());
    }

    private static void checkPose(FighterArt painter, String id, int pose, int facing, boolean flip) {
        draw(painter, id, pose, facing, 0);
        require(!draws.isEmpty(), id + " draws");
        for (Draw d : draws) {
            require(d.sprite.width() > 1, id + " real ROM art");
            require(d.style.flipX() == flip, id + " pose " + Integer.toHexString(pose) + " facing " + facing);
        }
    }
    private static void draw(FighterArt painter, String id, int pose, int facing, long tick) {
        draws.clear();
        painter.draw(canvas, id, pose, 100, 100, 80, true, facing, 1, 0, 0, 1, tick);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
