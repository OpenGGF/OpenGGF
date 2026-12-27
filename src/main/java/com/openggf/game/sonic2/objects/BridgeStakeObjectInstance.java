package com.openggf.game.sonic2.objects;

import com.openggf.game.sonic2.S2SpriteDataLoader;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.render.SpriteMappingFrame;

import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Bridge Stake / Scenery object (0x1C) - Static decorative posts and edges.
 * <p>
 * From disassembly Obj1C_InitData table:
 * <ul>
 *   <li>Subtype 0: Bolt/rope (Obj1C_MapUnc_11552 frame 0, BoltEnd_Rope art)</li>
 *   <li>Subtype 1: Bolt/rope (Obj1C_MapUnc_11552 frame 1, BoltEnd_Rope art)</li>
 *   <li>Subtype 2: EHZ bridge stake (Obj11_MapUnc_FC70 frame 1, EHZ_Bridge art)</li>
 *   <li>Subtype 3: Bolt/rope (Obj1C_MapUnc_11552 frame 2, BoltEnd_Rope art)</li>
 *   <li>Subtype 4: HTZ left stake (Obj16_MapUnc_21F14 frame 3, HtzZipline art)</li>
 *   <li>Subtype 5: HTZ right stake (Obj16_MapUnc_21F14 frame 4, HtzZipline art)</li>
 *   <li>Subtype 6: HTZ connector (Obj16_MapUnc_21F14 frame 1, HtzZipline art) - spawned by lift</li>
 *   <li>Subtype 7: Ground edge left (Obj1C_MapUnc_113D6 frame 0, LevelArt)</li>
 *   <li>Subtype 8: Ground edge right (Obj1C_MapUnc_113D6 frame 1, LevelArt)</li>
 * </ul>
 * No collision/physics (pure scenery).
 */
public class BridgeStakeObjectInstance extends AbstractObjectInstance implements RewindRecreatable, ObjectVisualFacing.NonDirectional {
    private transient SpriteMappingFrame groundEdge;

    // Obj1C is a scenery stake; placement mirroring preserves its native attachment geometry.

    public BridgeStakeObjectInstance(ObjectSpawn spawn, String name) {
        super(spawn, name);
    }

    @Override
    public void setServices(ObjectServices services) {
        super.setServices(services);
        int subtype = spawn.subtype() & 0xFF;
        if ((subtype == 7 || subtype == 8) && services != null) {
            // Obj1C_MapUnc_113D6 (s2.asm:24171) uses the mounted level patterns.
            try {
                var frames = S2SpriteDataLoader.loadStockMappingFrames(services.romReader(), 0x113D6);
                groundEdge = frames.get(subtype - 7);
            } catch (java.io.IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
        }
    }

    @Override
    public BridgeStakeObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new BridgeStakeObjectInstance(ctx.spawn(), getName());
    }

    // Obj1C_Init copies the last objsubdecl byte into priority(a0) (docs/s2disasm/s2.asm:24093);
    // one entry per subtype from Obj1C_InitData (s2.asm:24023-24043).
    private static final int[] PRIORITY_BY_SUBTYPE = {
            6, 6, 1, 6, 4, 4, 1, 1, 1,          // s2.asm:24023-24031
            4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 4, // s2.asm:24032-24043 (waterfall/oilfall rows)
    };

    @Override
    public int getPriorityBucket() {
        int subtype = spawn.subtype() & 0xFF;
        if (subtype >= PRIORITY_BY_SUBTYPE.length) {
            // Past the ROM table (never placed in shipped layouts); keep the engine default.
            return RenderPriority.bucket(0);
        }
        return RenderPriority.bucket(PRIORITY_BY_SUBTYPE[subtype]);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        int subtype = spawn.subtype() & 0xFF;
        if (subtype == 7 || subtype == 8) {
            // Obj1C_InitData (s2.asm:24030-24031) uses palette 2 and resident level art.
            var graphics = services().graphicsManager();
            if (graphics != null && groundEdge != null) {
                Sonic2LevelArtRenderer.draw(graphics, groundEdge, spawn.x(), spawn.y(), 2,
                        (spawn.renderFlags() & 1) != 0, (spawn.renderFlags() & 2) != 0);
            }
            return;
        }

        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }

        PatternSpriteRenderer renderer;
        int frame;

        switch (subtype) {
            case 0, 1, 3 -> {
                renderer = renderManager.getRenderer(Sonic2ObjectArtKeys.MTZ_BOLT_ROPE);
                frame = subtype == 3 ? 2 : subtype;
            }
            case 0xA, 0xB, 0xC, 0xD, 0xE, 0xF, 0x10, 0x11, 0x12, 0x13, 0x14 -> {
                renderer = renderManager.getRenderer(Sonic2ObjectArtKeys.OOZ_OILFALL);
                frame = subtype - 0xA;
            }
            case 4 -> {  // HTZ left stake
                renderer = renderManager.getRenderer(Sonic2ObjectArtKeys.HTZ_LIFT);
                frame = 3;
            }
            case 5 -> {  // HTZ right stake
                renderer = renderManager.getRenderer(Sonic2ObjectArtKeys.HTZ_LIFT);
                frame = 4;
            }
            case 6 -> {  // HTZ connector (spawned by lift)
                renderer = renderManager.getRenderer(Sonic2ObjectArtKeys.HTZ_LIFT);
                frame = 1;
            }
            default -> {  // EHZ bridge stake (subtype 2) and others
                renderer = renderManager.getBridgeRenderer();
                frame = 1;
            }
        }

        if (renderer == null || !renderer.isReady()) {
            return;
        }

        boolean hFlip = (spawn.renderFlags() & 0x1) != 0;
        boolean vFlip = (spawn.renderFlags() & 0x2) != 0;
        renderer.drawFrameIndex(frame, spawn.x(), spawn.y(), hFlip, vFlip, subtype == 3 ? 1 : -1);
    }
}
