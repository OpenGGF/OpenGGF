package sonicbros.content;

import java.util.ArrayList;
import java.util.List;
import sonicbros.sim.Arena;
import sonicbros.sim.Motion;

/**
 * Each layout's platforms, bumpers and water in island coordinates (the floor near y = 0,
 * x = 0 the island's middle). The view gives them pictures ({@code view.StageBuilder}); the
 * platforms that stand for zone objects move and bounce as those objects do in Sonic 3 &amp;
 * Knuckles. No ROM is needed here, so the simulation can be tested without one.
 */
public final class StageLayouts {
    /** A layout's solid parts. */
    public record Parts(List<Arena.Platform> platforms, List<Arena.Bumper> bumpers, Arena.Water water) { }

    private StageLayouts() { }

    public static Parts parts(Stages.Layout layout) {
        List<Arena.Platform> p = new ArrayList<>();
        List<Arena.Bumper> b = new ArrayList<>();
        Arena.Water water = null;
        switch (layout) {
            case BATTLEFIELD -> {
                p.add(new Arena.Platform(-92, -32, -54, 0, 0, 0, 0));
                p.add(new Arena.Platform(32, 92, -54, 0, 0, 0, 0));
                p.add(new Arena.Platform(-32, 32, -104, 0, 0, 0, 0));
            }
            case TWIN -> {
                p.add(new Arena.Platform(-98, -34, -62, 0, 0, 0, 0));
                p.add(new Arena.Platform(34, 98, -62, 0, 0, 0, 0));
            }
            case BOBBING -> {
                // Outboard of IceCap's crystal pillar stacks (island x -95..-33 and 35..95), so
                // neither ledge ever overlaps pillar art. Each bobs 8 px over four seconds, half
                // a cycle apart, like a classic floating platform; at its highest (-60) it stays
                // inside every fighter's single full jump from the island.
                p.add(new Arena.Platform(-150, -100, -52, 0, 8, 240, 0));
                p.add(new Arena.Platform(100, 150, -52, 0, 8, 240, Math.PI));
            }
            case TRIPLE -> {
                p.add(new Arena.Platform(-120, -70, -46, 0, 0, 0, 0));
                p.add(new Arena.Platform(-26, 26, -78, 0, 0, 0, 0));
                p.add(new Arena.Platform(70, 120, -46, 0, 0, 0, 0));
            }
            case LIFTS -> {
                p.add(new Arena.Platform(-100, -44, -70, 0, 34, 320, 0));
                p.add(new Arena.Platform(44, 100, -70, 0, 34, 320, Math.PI));
            }
            case NONE -> { }
            case FLOATING -> {
                // Obj_FloatingPlatform (sonic3k.asm), 64 wide ($20 each way). The side pair glide on
                // Oscillating_table+$0A, 64 pixels end to end and mirrored, as Platform_Horizontal64
                // moves; the top one is Platform_Stationary, which dips under a rider.
                p.add(new Arena.Platform(-110, -46, -56, new Motion.Swing(0x0A, 0x20, false, false), null, false));
                p.add(new Arena.Platform(46, 110, -56, new Motion.Swing(0x0A, 0x20, false, true), null, false));
                p.add(new Arena.Platform(-32, 32, -108, new Motion.Still(), null, true));
            }
            case FLOOD -> {
                p.add(new Arena.Platform(-98, -34, -62, 0, 0, 0, 0));
                p.add(new Arena.Platform(34, 98, -62, 0, 0, 0, 0));
                // Calm for fifteen seconds, a geyser's warning two seconds ahead, then the water
                // climbs over the island to 24 pixels above the floor, where only the ledges stay
                // dry, holds for eight seconds and drains.
                water = new Arena.Water(56, -24, 900, 480, 120);
            }
            case WHEEL -> {
                p.add(new Arena.Platform(-120, -70, -46, 0, 0, 0, 0));
                p.add(new Arena.Platform(70, 120, -46, 0, 0, 0, 0));
                // Obj_MGZSwingingPlatform (sonic3k.asm): the platform ($18 wide each way, $C high)
                // turns round its anchor 64 pixels out, one angle step a frame, from the bottom. Its
                // anchor is 88 pixels above the floor, so at the bottom it passes 36 above it.
                p.add(new Arena.Platform(-24, 24, -88 - 12, new Motion.Circle(64, 64, 1), null, false));
            }
            case BUMPERS -> {
                p.add(new Arena.Platform(-100, -44, -70, 0, 34, 320, 0));
                p.add(new Arena.Platform(44, 100, -70, 0, 34, 320, Math.PI));
                // Two still Obj_Bumpers (subtype 0) over the top of the lifts' climb: a rider carried
                // up into one is thrown off.
                b.add(new Arena.Bumper(-72, -140, 0, 0, 1));
                b.add(new Arena.Bumper(72, -140, 0, 0, 1));
            }
            case SHUTTLE -> {
                // Obj_LBZMovingPlatform ($20 wide each way, 8 high); subtype 2's loc_258DC swings it on
                // Oscillating_table+$1E, 64 pixels either side of the middle.
                p.add(new Arena.Platform(-32, 32, -72, new Motion.Swing(0x1E, 0x40, false, false), null, false));
            }
            case CAPS -> {
                // Obj_MHZMushroomCap: SolidObjectTop $18 wide each way; low, as springboards.
                p.add(new Arena.Platform(-108, -60, -34, new Motion.Still(), Arena.Bounce.mushroomCap(), false));
                p.add(new Arena.Platform(60, 108, -34, new Motion.Still(), Arena.Bounce.mushroomCap(), false));
                p.add(new Arena.Platform(-32, 32, -104, 0, 0, 0, 0));
            }
            case CLOUDS -> {
                // Obj_SSZBouncyCloud, $20 wide each way.
                p.add(new Arena.Platform(-98, -34, -58, new Motion.Still(), Arena.Bounce.cloud(), false));
                p.add(new Arena.Platform(34, 98, -58, new Motion.Still(), Arena.Bounce.cloud(), false));
            }
            case PODS -> {
                // Obj_DEZFloatingPlatform, $20 wide each way; subtype 4's loc_258FA moves it up and
                // down on Oscillating_table+$0A, 32 pixels either way, the pair mirrored.
                p.add(new Arena.Platform(-116, -52, -66, new Motion.Swing(0x0A, 0x20, true, false), null, false));
                p.add(new Arena.Platform(52, 116, -66, new Motion.Swing(0x0A, 0x20, true, true), null, false));
            }
        }
        return new Parts(p, b, water);
    }
}
