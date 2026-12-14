package com.openggf.game.sonic3k.objects;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.runtime.AizZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ZeroScalarArgsRewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * AIZ2 parallax background tree displayed during the post-bombing transition.
 *
 * <p>ROM: Obj_AIZ2BGTree (sonic3k.asm).
 * A tall tree sprite that scrolls at 3/4 parallax speed, providing visual
 * depth between the bombing area and the boss arena.
 *
 * <p>Each tree is spawned by {@link AizBgTreeSpawnerInstance} with a baseline
 * smooth-scroll X value. Each frame the tree computes:
 * {@code screenX = viewportRightEdge - (scrollDelta * 3/4)}
 * where scrollDelta is the current smooth scroll X minus the baseline at spawn.
 *
 * <p>The tree is fixed at screen Y = $69 (VDP $E9 - $80 = 105 pixels from
 * camera top) and deletes itself when the camera passes $4880.
 */
@com.openggf.level.objects.CameraRelativeDraw(com.openggf.level.objects.CameraRelativeDraw.Use.SCREEN_POSITION)
public class AizBgTreeInstance extends AbstractObjectInstance
        implements ZeroScalarArgsRewindRecreatable {

    /** Native screen-relative X offset. ROM VDP X $1C0 → screen $1C0-$80 = $140. */
    private static final int NATIVE_INITIAL_X_OFFSET = 0x1C0 - 0x80;

    /** Fixed screen Y position. ROM: VDP Y $E9 -> screen $E9 - $80 = $69. */
    private static final int SCREEN_Y = 0xE9 - 0x80; // 105 pixels from top

    /** Camera X threshold to delete tree. ROM: cmpi.w #$4880,(Camera_X_pos).w. */
    private static final int DELETE_CAMERA_X = 0x4880;

    /** First AIZMakeTreeScript priority word, used by the legacy/probe constructors. */
    private static final int FIRST_SCRIPT_PRIORITY = 0x280;

    /** Smooth scroll X value at spawn time (baseline for parallax delta).
     *  Non-final so the generic rewind field capturer reapplies it after a
     *  generic rewind recreate supplies a placeholder. */
    private int spawnSmoothScrollX;

    /** Current screen-relative X position, updated each frame. */
    private int screenX;
    /** Prevents a deferred dynamic slot from drawing before its first update. */
    private boolean positionInitialized;
    /**
     * ROM priority(a0), written by Obj_AIZ2MakeTree's {@code move.w (a2)+,8(a1)}
     * (sonic3k.asm:105625) from the AIZMakeTreeScript entry ($280 or $380).
     * Non-final so the generic rewind field capturer reapplies it.
     */
    private int priorityWord;

    /**
     * @param spawnSmoothScrollX the battleship smooth scroll X at the moment
     *                           this tree was spawned (baseline for parallax)
     */
    public AizBgTreeInstance(int spawnSmoothScrollX) {
        this(spawnSmoothScrollX, FIRST_SCRIPT_PRIORITY);
    }

    /**
     * @param spawnSmoothScrollX the battleship smooth scroll X when the tree was allocated
     * @param priorityWord       the AIZMakeTreeScript priority word ($280 or $380)
     */
    public AizBgTreeInstance(int spawnSmoothScrollX, int priorityWord) {
        super(new ObjectSpawn(0, 0, 0, 0, 0, false, 0), "AIZ2BGTree");
        this.spawnSmoothScrollX = spawnSmoothScrollX;
        this.priorityWord = priorityWord;
        this.screenX = NATIVE_INITIAL_X_OFFSET;
        this.positionInitialized = false;
    }

    AizBgTreeInstance(ObjectSpawn spawn) {
        this(0);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (isDestroyed()) return;

        // ROM: Obj_AIZ2BGTreeMove — delete only when camera passes the boss area.
        // Trees persist after auto-scroll ends; the AIZ runtime state's
        // battleshipSmoothScrollX continues to accumulate camera deltas, so
        // trees scroll off naturally.
        // Obj_AIZ2BGTreeMove (sonic3k.asm:105599-105602) retires the
        // forest at the same native $4880 word that starts the fight.
        if (NativeViewportFraming.nativeX(services().camera()) >= DELETE_CAMERA_X) {
            setDestroyed(true);
            return;
        }
        AizZoneRuntimeState state = currentAizState();
        int currentSmooth = state != null ? state.getBattleshipSmoothScrollX() : 0;
        int scrollDelta = currentSmooth - spawnSmoothScrollX;

        // 3/4 parallax: scrollDelta - (scrollDelta >> 2)
        int parallaxDelta = scrollDelta - (scrollDelta >> 2);
        screenX = entryScreenX() - parallaxDelta;
        positionInitialized = true;
    }

    /**
     * Returns world X = camera X + screen-relative X.
     */
    @Override
    public int getX() {
        try {
            return services().camera().getX() + screenX;
        } catch (Exception e) {
            return screenX;
        }
    }

    /**
     * Returns world Y = camera Y + fixed screen offset.
     */
    @Override
    public int getY() {
        try {
            return services().camera().getY() + SCREEN_Y;
        } catch (Exception e) {
            return SCREEN_Y;
        }
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) return;
        if (!positionInitialized) return;
        // Tree is off-screen right until it scrolls into view
        if (screenX >= entryScreenX()) return;

        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.AIZ2_BG_TREE);
        if (renderer == null) return;

        renderer.drawFrameIndex(0, getX(), getY(), false, false);
    }

    /**
     * Sprite order comes from the script's priority word: $280 is bucket 5 and
     * $380 is bucket 7, alternating per entry. That is how the small Eggman
     * craft (priority $300, sonic3k.asm:105666) passes between trees.
     */
    @Override
    public int getPriorityBucket() { return RenderPriority.fromS3kWord(priorityWord); }

    /**
     * make_art_tile(ArtTile_AIZBackgroundTree,0,0) (sonic3k.asm:105634): the
     * low-priority art word puts the trees behind high-priority plane tiles,
     * independently of their sprite bucket.
     */
    @Override
    public boolean isHighPriority() { return false; }

    /**
     * ROM Obj_AIZ2BGTree has an explicit camera delete check and otherwise only
     * calls Draw_Sprite. Keep the engine's generic object-window cull from
     * retiring trees before the ROM's Camera_X_pos >= $4880 predicate.
     */
    @Override
    public boolean isPersistent() { return true; }

    private AizZoneRuntimeState currentAizState() {
        return S3kRuntimeStates.currentAiz(services().zoneRuntimeRegistry()).orElse(null);
    }

    private int entryScreenX() {
        return Math.max(NATIVE_INITIAL_X_OFFSET, viewportWidth());
    }
}
