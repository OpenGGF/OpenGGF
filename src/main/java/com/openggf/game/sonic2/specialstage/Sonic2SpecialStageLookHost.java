package com.openggf.game.sonic2.specialstage;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.sonic2.specialstage.look.HalfpipeArt;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.sonic2.specialstage.look.HalfpipeImage;
import com.openggf.game.sonic2.specialstage.look.HalfpipeLook;
import com.openggf.game.sonic2.specialstage.look.HalfpipeMotion;
import com.openggf.game.sonic2.specialstage.look.HalfpipeSprite;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTarget;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTick;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.game.sonic2.specialstage.look.LookKit;
import com.openggf.game.sonic2.specialstage.look.LookPace;
import com.openggf.game.sonic2.specialstage.look.PlainLook;
import com.openggf.game.sonic2.specialstage.look.modern.ModernLook;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.PatternAtlasInternalAccess;
import com.openggf.graphics.PatternRenderCommand;
import com.openggf.level.Palette;
import com.openggf.platform.gl.GL;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.ArtRole;
import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.Handle;
import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.Kind;
import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.RenderState;
import static com.openggf.platform.gl.GL.*;

/**
 * Draws the stage the way the player has chosen ({@link SonicConfiguration#S2_SPECIAL_STAGE_DISPLAY}).
 * The original is the ROM's own picture, carried on past both edges of its 256 columns to fill a wider
 * screen. The 3D displays hand the whole picture to a {@link HalfpipeLook}.
 *
 * <p>For those it copies each finished update out of the stage and lets {@link HalfpipeMotion} smooth
 * between them. It never writes to the stage, so replays, rewinds and scores cannot differ from the
 * original's, and the choice may change for any picture.</p>
 *
 * <p>A player who has only seen the original pays for nothing else. What draws another display is made ready a little
 * with each picture when the player first chooses it, and the display before stays on the screen until then. From there
 * on this keeps following the stage even while the original is on the screen, and all that the player has used draw in
 * turn behind the white screen that a stage loads behind. Every later switch then costs one ordinary picture and
 * carries straight on.</p>
 */
final class Sonic2SpecialStageLookHost {
    /** Obj5A_MapUnc_35E1E's pictures. 10 and 11 are half letters that the ROM never shows alone. */
    private static final String MESSAGE_LETTERS = "GETRINSCOL\0\0PAYMW!";
    private static final double SECONDS_PER_UPDATE = 1 / 39.0;
    /** When the stage is told to stop, the camera rolls to rest over this much of its last step each update. */
    private static final double ROLL_OUT = 0.8;
    private static final int LOCAL_LINES = HalfpipeFrame.PALETTE_COLOURS / 16;
    /** In the middle of a stage no picture starts another step of the opening after this many nanoseconds. */
    private static final long PATIENCE = 5_000_000;

    private final Sonic2SpecialStageManager stage;
    private final HalfpipeMotion motion = new HalfpipeMotion();
    private final Sonic2SpecialStageFlights flights = new Sonic2SpecialStageFlights();
    private final Map<ImageKey, HalfpipeImage> images = new HashMap<>();
    private final byte[] tile = new byte[64];
    private final int[] paletteLines = new int[LOCAL_LINES];
    private int paletteLineCount = 4;
    /** Never starts over, because looks keep what they have made of a picture under its number. */
    private int imageCount;
    private Object imageAtlas;

    private HalfpipeTrack track;
    private byte[] trackLayout;
    private HalfpipeArt art;
    private Map<Integer, Character> digits;
    private float[] timeAt = new float[4096];

    private LongSupplier clock = System::nanoTime;
    /** Kept from one stage to the next, so that a slow device only has to find out once. */
    private final LookPace pace = new LookPace();
    private final Painter plain = new Painter(PlainLook::new), modern = new Painter(() -> new ModernLook(pace));
    private final List<Painter> painters = List.of(plain, modern);
    /** What there is besides the original, by the setting's values. The ROM drew the track with 112 lines. */
    private final Map<String, Display> displays = Map.of("3D_LOW", new Display(plain, 112),
            "3D_MEDIUM", new Display(plain, 224), "3D_HIGH", new Display(plain, 0), "MODERN", new Display(modern, 0));
    private Object lookContext;
    /** What the latest picture showed, or null for the original. */
    private Display shown;
    private int hiddenPictures;
    private boolean wide;

    /** @param trackLines how many lines high the track is drawn, or 0 for one to each real pixel */
    private record Display(Painter painter, int trackLines) { }

    /** A look and how far it is on its way to the screen. */
    private static final class Painter {
        final Supplier<HalfpipeLook> maker;
        HalfpipeLook look;
        /** What is left to do before {@link #look} can draw. */
        final ArrayDeque<HalfpipeLook.Step> steps = new ArrayDeque<>();
        /** It has yet to draw. Its first picture takes longer than the rest, so it has one to itself that nobody sees. */
        boolean rehearse;
        /** It has drawn a picture for the player in this stage. */
        boolean seen;
        /** The latest of its displays that the player has chosen, or null before the first. */
        Display latest;

        Painter(Supplier<HalfpipeLook> maker) {
            this.maker = maker;
        }

        void forget() {
            look = null;
            steps.clear();
        }
    }

    private record ImageKey(int[] pieces) {
        @Override public boolean equals(Object other) {
            return other instanceof ImageKey key && Arrays.equals(pieces, key.pieces);
        }

        @Override public int hashCode() {
            return Arrays.hashCode(pieces);
        }
    }

    Sonic2SpecialStageLookHost(Sonic2SpecialStageManager stage) {
        this.stage = stage;
        Arrays.fill(timeAt, Float.NaN);
        for (int i = 0; i < 4; i++) paletteLines[i] = i;
    }

    /** Nanoseconds that pace the smoothing. */
    void setClock(LongSupplier nanoseconds) {
        clock = nanoseconds;
    }

    /** Whether the player has chosen anything but the original. */
    boolean smooth() {
        return chosen() != null;
    }

    private Display chosen() {
        return displays.get(stage.lookSetting(SonicConfiguration.S2_SPECIAL_STAGE_DISPLAY));
    }

    private static boolean canDraw(GraphicsManager graphics) {
        return graphics != null && !graphics.isHeadlessMode() && graphics.isGlInitialized();
    }

    /** The stage has finished an update. */
    void afterUpdate(GraphicsManager graphics) {
        if (!canDraw(graphics)) return;
        if (plain.latest != null || modern.latest != null) capture(graphics);
        else if (wideScreen()) flights.follow(stage.getNativeRenderStates(), stage.lookUpdate());
    }

    private boolean wideScreen() {
        return stage.getSpecialStageViewport().logicalWidth() > SpecialStageViewport.NATIVE_WIDTH;
    }

    /**
     * The display to draw now, or null for the original: the player's choice, or behind the white screen whichever has its
     * turn of those that the player has used.
     */
    private Display next() {
        Display chosen = chosen();
        if (chosen != null) chosen.painter.latest = chosen;
        if (stage.isEntryPresentationReady()) return chosen;
        List<Display> turns = new ArrayList<>();
        for (Painter painter : painters) if (painter.latest != null) turns.add(painter.latest);
        turns.add(null);
        return turns.get(hiddenPictures++ % turns.size());
    }

    /** Draws the stage and returns true, or returns false when the original should. */
    boolean draw(GraphicsManager graphics) {
        wide = false;
        if (!canDraw(graphics)) return false;
        if (lookContext != GL.getCapabilities()) {
            painters.forEach(Painter::forget);
            shown = null;
        }
        lookContext = GL.getCapabilities();
        Display next = next(), unseen = null;
        // Until the next one can draw, the one before stays.
        if (next == null || ready(graphics, next.painter)) {
            if (next != null && next.painter.rehearse) unseen = next;
            else shown = next;
        }
        wide = shown == null && wideScreen();
        if (shown == null && unseen == null) return false;
        HalfpipeTick newest = motion.newest();
        if (newest == null || newest.update() != stage.lookUpdate()) capture(graphics);
        HalfpipeFrame frame = motion.show(clock.getAsLong() / 1e9);
        frame.sonicName = stage.lookLeaderName();
        frame.tailsName = stage.lookFollowerName();
        graphics.flushPatternBatch();
        if (unseen != null) {
            unseen.painter.rehearse = false;
            render(graphics, unseen, frame, true);
        }
        if (shown == null) return false;
        shown.painter.seen = true;
        if (shown.painter == modern && stage.isEntryPresentationReady()) pace.picture(frame.time);
        render(graphics, shown, frame, false);
        return true;
    }

    /**
     * Gets a look ready to draw, and says whether it is. Behind the white screen that is done all at once. In the
     * middle of a stage every picture does a little of it.
     */
    private boolean ready(GraphicsManager graphics, Painter painter) {
        if (painter.look != null && painter.steps.isEmpty()) return true;
        boolean begun = painter.look != null, atOnce = painter.seen || !stage.isEntryPresentationReady();
        guarded(graphics, () -> {
            if (!begun) {
                if (art == null) art = new HalfpipeArt(sky(graphics));
                painter.look = painter.maker.get();
                painter.look.open(art, painter.steps);
            }
            step(painter, atOnce ? Long.MAX_VALUE : clock.getAsLong() + PATIENCE);
        });
        painter.rehearse = begun && !atOnce;
        return painter.steps.isEmpty() && !painter.rehearse;
    }

    private void step(Painter painter, long until) {
        try {
            do {
                painter.steps.remove().run();
                // Some drivers put work off to a thread of their own. Wait for that, so that the clock sees all of it.
                glFlush();
                glCheckFramebufferStatus(GL_FRAMEBUFFER);
            } while (!painter.steps.isEmpty() && clock.getAsLong() < until);
        } catch (IOException e) {
            painter.forget();
            throw new UncheckedIOException("Cannot open the special stage display", e);
        }
    }

    /** Whether the original should fill the whole screen, after {@link #draw} has left the picture to it. */
    boolean wide() {
        return wide;
    }

    /** The sprites that only a wide screen shows, because the ROM deletes or hides them at its own edges. */
    List<RenderState> beyondTheEdges() {
        if (!wide) return List.of();
        List<RenderState> states = flights.now();
        states.addAll(stage.lookPassing());
        return states;
    }

    /** @param unseen draws it aside, where it leaves nothing on the screen */
    private void render(GraphicsManager graphics, Display display, HalfpipeFrame frame, boolean unseen) {
        // A look draws the ROM's pixels as wide as a TV did, on a screen this wide. The original's are square here,
        // and a switch should move nothing, so give it more columns to fit in.
        float logicalWidth = stage.getSpecialStageViewport().logicalWidth() * HalfpipeTarget.H32_PIXEL_ASPECT;
        graphics.registerCommand((x, y, width, height) -> {
            colours(graphics, frame);
            int[] viewport = new int[4];
            glGetIntegerv(GL_VIEWPORT, viewport);
            int framebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            HalfpipeLook look = display.painter.look;
            guarded(graphics, () -> {
                if (!unseen) {
                    look.draw(frame, new HalfpipeTarget(framebuffer, viewport[0], viewport[1], viewport[2], viewport[3], logicalWidth, display.trackLines));
                    return;
                }
                try (LookKit.Canvas aside = new LookKit.Canvas(1).begin(viewport[2], viewport[3])) {
                    look.draw(frame, new HalfpipeTarget(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), 0, 0, viewport[2], viewport[3], logicalWidth, display.trackLines));
                }
            });
        });
    }

    /** Runs GL calls from a clean slate and puts back everything they changed. */
    static void guarded(GraphicsManager graphics, Runnable work) {
        var before = Sonic2SpecialStageTerrainPass.GlState.capture(graphics);
        try {
            for (int capability : new int[] {GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST, GL_STENCIL_TEST, GL_DITHER}) {
                glDisable(capability);
            }
            glColorMask(true, true, true, true);
            glDepthMask(true);
            for (int unit = 0; unit <= 6; unit++) glBindSampler(unit, 0);
            work.run();
        } catch (RuntimeException | Error e) {
            before.restore(e);
            PatternRenderCommand.resetFrameState();
            throw e;
        }
        Throwable failure = before.restore(null);
        PatternRenderCommand.resetFrameState();
        if (failure instanceof Error error) throw error;
        if (failure instanceof RuntimeException runtime) throw runtime;
    }

    /** Release everything before the stage changes. The next picture that needs a look opens it again. */
    void close(GraphicsManager graphics) {
        for (Painter painter : painters) {
            if (painter.look != null && lookContext == GL.getCapabilities()) {
                guarded(graphics, () -> {
                    if (!painter.steps.isEmpty()) step(painter, Long.MAX_VALUE);
                    painter.look.close();
                });
            }
            painter.forget();
            painter.rehearse = painter.seen = false;
        }
        shown = null;
        art = null;
        hiddenPictures = 0;
        track = null;
        motion.reset();
        flights.clear();
        images.clear();
        Arrays.fill(timeAt, Float.NaN);
    }

    // Reading the stage

    private void capture(GraphicsManager graphics) {
        if (imageAtlas != graphics.getPatternAtlas()) {
            images.clear();
            imageAtlas = graphics.getPatternAtlas();
        }
        Sonic2TrackAnimator animator = stage.getTrackAnimator();
        byte[] layout = animator.stageLayout();
        if (track == null || trackLayout != layout) {
            track = new HalfpipeTrack(layout);
            trackLayout = layout;
            motion.reset();
        }
        HalfpipeTick last = motion.newest();
        int update = stage.lookUpdate();
        double s = place(animator, last);

        List<RenderState> states = new ArrayList<>(stage.getNativeRenderStates());
        flights.follow(states, update);
        states.addAll(flights.now());
        Map<Handle, List<Sonic2SpecialStageSpriteAssembly.Group>> drawn = assemble(states, false);
        Map<Handle, List<Sonic2SpecialStageSpriteAssembly.Group>> bodies = assemble(states, true);

        List<HalfpipeSprite> overlay = new ArrayList<>(), shadows = new ArrayList<>(), spilled = new ArrayList<>();
        Map<Handle, HalfpipeSprite> objects = new HashMap<>(), objectShadows = new HashMap<>();
        Map<Kind, HalfpipeSprite> playerShadows = new HashMap<>();
        Map<Kind, RenderState> players = new HashMap<>();
        int order = 0;
        for (Map.Entry<Handle, List<Sonic2SpecialStageSpriteAssembly.Group>> entry : drawn.entrySet()) {
            RenderState state = state(states, entry.getKey());
            Kind kind = state.identity().kind();
            switch (kind) {
                case SONIC, TAILS, TAILS_TAIL -> { }
                case SONIC_SHADOW, TAILS_SHADOW, OBJECT_SHADOW -> {
                    HalfpipeSprite shadow = sprite(state, HalfpipeSprite.Role.SHADOW, entry.getValue(), 0, order++);
                    shadows.add(shadow);
                    if (kind == Kind.OBJECT_SHADOW) objectShadows.put(state.identity().parent(), shadow);
                    else playerShadows.put(kind, shadow);
                }
                case RING, BOMB, EMERALD -> objects.put(entry.getKey(),
                        sprite(state, objectRole(state), entry.getValue(), 0, order++));
                case SPILLED_RING -> spilled.add(sprite(state, HalfpipeSprite.Role.RING, entry.getValue(), 0, order++));
                case HUD -> order = columns(state, entry.getValue(), order, overlay);
                case PLAYER_COUNTER, TOTAL_COUNTER, VS_SCORE, RINGS_TO_GO_NUMBER, MESSAGE_DIGIT -> {
                    int part = 0;
                    for (var digit : entry.getValue()) {
                        overlay.add(sprite(state, HalfpipeSprite.Role.NUMBER, List.of(digit), part++, order++));
                    }
                }
                default -> overlay.add(sprite(state, messageRole(kind), entry.getValue(), 0, order++));
            }
        }
        for (RenderState state : states) players.put(state.identity().kind(), state);
        // The table is front first; a painter wants the back first.
        Collections.reverse(overlay);
        Collections.reverse(shadows);
        Collections.reverse(spilled);

        List<HalfpipeTick.Player> playerList = new ArrayList<>(2);
        player(playerList, stage.getSonicPlayer(), players.get(Kind.SONIC), null, HalfpipeSprite.Role.SONIC, bodies,
                playerShadows.get(Kind.SONIC_SHADOW));
        player(playerList, stage.getTailsPlayer(), players.get(Kind.TAILS), players.get(Kind.TAILS_TAIL),
                HalfpipeSprite.Role.TAILS, bodies, playerShadows.get(Kind.TAILS_SHADOW));
        playerList.sort((a, b) -> Integer.compare(b.priority(), a.priority()));

        var rings = stage.lookRings();
        var objectManager = stage.getObjectManager();
        int need = Math.max(0, stage.lookRingRequirement() - rings.totalRings());
        motion.add(new HalfpipeTick(update, time(update, last), stage.getCurrentStage(), track, s, playerList,
                items(objectManager, objects, objectShadows, s, last), spilled, overlay, shadows,
                rings.sonicRings(), rings.tailsRings(), rings.totalRings(), need, objectManager.isRingsToGoEnabled(),
                stage.lookSkyX(), stage.lookSkyY()), clock.getAsLong() / 1e9);
    }

    /** Seconds of stage time, the same every time a rewind returns to an update. */
    private double time(int update, HalfpipeTick last) {
        if (update >= timeAt.length) {
            int from = timeAt.length;
            timeAt = Arrays.copyOf(timeAt, Math.max(update + 1, from * 2));
            Arrays.fill(timeAt, from, timeAt.length, Float.NaN);
        }
        if (Float.isNaN(timeAt[update])) {
            timeAt[update] = (float) (last != null && last.update() < update
                    ? last.time() + SECONDS_PER_UPDATE : update * SECONDS_PER_UPDATE);
        }
        return timeAt[update];
    }

    /**
     * Where the camera is, in pictures, moving a fifth of a picture per update at full speed.
     *
     * <p>The animator is already two pictures past the one on the screen, or one on the update
     * that finishes a picture and shows it. Halfway through a picture's time on the screen,
     * {@code s} is that picture's number.</p>
     */
    private double place(Sonic2TrackAnimator animator, HalfpipeTick last) {
        int updates = stage.lookUpdatesPerPicture();
        double s = track.segments()[animator.getCurrentSegmentIndex()].start() + animator.getCurrentFrameInSegment()
                - 2 + (stage.getDrawingIndex() + 1 - (updates - 1) / 2.0) / updates;
        if (last == null) return s;
        double length = track.length();
        s += length * Math.round((last.s() - s) / length);
        if (last.update() >= stage.lookUpdate()) return s;
        HalfpipeTick before = motion.previous();
        double step = before == null ? 0 : last.s() - before.s();
        return Math.max(s, last.s() + (step > 0 ? step * ROLL_OUT : 0));
    }

    private Map<Handle, List<Sonic2SpecialStageSpriteAssembly.Group>> assemble(List<RenderState> states, boolean bodies) {
        List<RenderState> wanted = new ArrayList<>(states.size());
        for (RenderState state : states) {
            boolean body = switch (state.identity().kind()) {
                case SONIC, TAILS, TAILS_TAIL -> true;
                default -> false;
            };
            // Bodies are wanted even on the updates where the ROM blinks them out.
            if (body == bodies) wanted.add(body ? new RenderState(state.identity(), 0, 0, state.mappingFrame(),
                    state.xFlip(), state.yFlip(), true, state.artRole()) : state);
        }
        Map<Handle, List<Sonic2SpecialStageSpriteAssembly.Group>> byOwner = new java.util.LinkedHashMap<>();
        for (var group : stage.lookSprites(wanted)) {
            // Knuckles' counter has a name of five tiles that show nothing.
            if (group.fragments().isEmpty()) continue;
            byOwner.computeIfAbsent(group.owner(), ignored -> new ArrayList<>()).add(group);
        }
        return byOwner;
    }

    private static RenderState state(List<RenderState> states, Handle handle) {
        for (RenderState state : states) if (state.identity().handle().equals(handle)) return state;
        throw new IllegalStateException("Sprite without an owner at slot " + handle.slot());
    }

    private void player(List<HalfpipeTick.Player> out, Sonic2SpecialStagePlayer player, RenderState body, RenderState tails,
                        HalfpipeSprite.Role role, Map<Handle, List<Sonic2SpecialStageSpriteAssembly.Group>> sprites,
                        HalfpipeSprite shadow) {
        if (player == null || body == null || player.getRoutine() == Sonic2SpecialStagePlayer.RoutineState.INIT) return;
        double x, y, z = player.getSSZPos();
        if (player.getRoutine() == Sonic2SpecialStagePlayer.RoutineState.NORMAL) {
            // ss_x and ss_y are whole pixels here, too coarse to move smoothly. The angle is what they come from.
            double angle = Math.toRadians(HalfpipeTrack.degrees(player.getAngle()));
            x = Math.sin(angle) * z;
            y = Math.cos(angle) * z;
        } else {
            x = player.getSSXPos() + player.getSSXSub() / 65536.0;
            y = player.getSSYPos() + player.getSSYSub() / 65536.0;
        }
        boolean tailsShown = tails != null && player.getAnim() < 3;
        out.add(new HalfpipeTick.Player(role, body.visible(), image(sprites.get(body.identity().handle()), 0, 0),
                tailsShown ? image(sprites.get(tails.identity().handle()), 0, 0) : null,
                body.mappingFrame(), player.getXPos(), player.getYPos(), x, y, z,
                player.getRoutine() != Sonic2SpecialStagePlayer.RoutineState.NORMAL, player.isHurt(),
                player.isInvulnerable(), body.identity().priorityBucket() * 128 + body.identity().slot(), shadow));
    }

    private static List<HalfpipeTick.Item> items(Sonic2SpecialStageManager.Sonic2SpecialStageObjectManager objects,
                                                 Map<Handle, HalfpipeSprite> sprites, Map<Handle, HalfpipeSprite> shadows,
                                                 double s, HalfpipeTick last) {
        List<HalfpipeTick.Item> items = new ArrayList<>();
        for (Sonic2SpecialStageObject object : objects.getActiveObjects()) {
            Handle handle = object.getNativeHandle();
            if (handle == null || object.getState() == Sonic2SpecialStageObject.State.REMOVED) continue;
            boolean touched = object.getState() != Sonic2SpecialStageObject.State.ACTIVE;
            HalfpipeFrame.ItemKind kind = object.isRing() ? HalfpipeFrame.ItemKind.RING
                    : object.isBomb() ? HalfpipeFrame.ItemKind.BOMB : HalfpipeFrame.ItemKind.EMERALD;
            if (object instanceof Sonic2SpecialStageEmerald emerald) {
                if (emerald.getPhase() == Sonic2SpecialStageEmerald.EmeraldPhase.INITIALIZING) continue;
                touched = emerald.getPhase() == Sonic2SpecialStageEmerald.EmeraldPhase.COLLECTED;
            }
            long id = id(handle, 0);
            double at = s + HalfpipeTrack.ITEM_AHEAD + object.depthFixed / 65536.0 / 4;
            HalfpipeSprite sprite = sprites.get(handle), shadow = shadows.get(handle);
            if (last != null && kind != HalfpipeFrame.ItemKind.EMERALD) {
                for (HalfpipeTick.Item before : last.items()) {
                    if (before.id() != id) continue;
                    // A taken ring sparkles and a bomb explodes where it was hit, not where it would have gone.
                    if (touched) at = before.s();
                    // The ROM hides whatever is level with the camera. A wide screen still shows it.
                    else if (object.getDepth() <= 0) {
                        sprite = before.sprite();
                        shadow = before.shadow();
                    }
                }
            }
            items.add(new HalfpipeTick.Item(id, kind, at, object.getAngle(), touched, sprite, shadow));
        }
        return items;
    }

    private static HalfpipeSprite.Role objectRole(RenderState state) {
        return switch (state.artRole()) {
            case STARS -> HalfpipeSprite.Role.SPARKLE;
            case BOMB -> HalfpipeSprite.Role.BOMB;
            case EXPLOSION -> HalfpipeSprite.Role.EXPLOSION;
            case EMERALD -> HalfpipeSprite.Role.EMERALD;
            default -> HalfpipeSprite.Role.RING;
        };
    }

    private static HalfpipeSprite.Role messageRole(Kind kind) {
        return switch (kind) {
            case BANNER, BANNER_PIECE -> HalfpipeSprite.Role.BANNER;
            case RAINBOW -> HalfpipeSprite.Role.RAINBOW;
            case WING -> HalfpipeSprite.Role.WINGS;
            case HAND -> HalfpipeSprite.Role.HAND;
            default -> HalfpipeSprite.Role.LETTER;
        };
    }

    private static long id(Handle handle, int part) {
        return handle.generation() << 16 | (long) handle.slot() << 8 | part;
    }

    /** One sprite for each name plate, so a wide screen can move them apart. */
    private int columns(RenderState state, List<Sonic2SpecialStageSpriteAssembly.Group> groups, int order,
                        List<HalfpipeSprite> out) {
        List<Sonic2SpecialStageSpriteAssembly.Group> sorted = new ArrayList<>(groups);
        sorted.sort((a, b) -> Integer.compare(left(a), left(b)));
        int part = 0, edge = Integer.MIN_VALUE;
        List<Sonic2SpecialStageSpriteAssembly.Group> column = new ArrayList<>();
        for (var group : sorted) {
            if (!column.isEmpty() && left(group) > edge + 12) {
                out.add(sprite(state, HalfpipeSprite.Role.HUD, column, part++, order++));
                column = new ArrayList<>();
            }
            column.add(group);
            for (var piece : group.fragments()) edge = Math.max(edge, piece.x() + 8);
        }
        if (!column.isEmpty()) out.add(sprite(state, HalfpipeSprite.Role.HUD, column, part, order++));
        return order;
    }

    private static int left(Sonic2SpecialStageSpriteAssembly.Group group) {
        int x = Integer.MAX_VALUE;
        for (var piece : group.fragments()) x = Math.min(x, piece.x());
        return x;
    }

    private HalfpipeSprite sprite(RenderState state, HalfpipeSprite.Role role,
                                  List<Sonic2SpecialStageSpriteAssembly.Group> groups, int part, int order) {
        int x = state.x(), y = state.y();
        char letter = 0;
        if (role == HalfpipeSprite.Role.NUMBER || role == HalfpipeSprite.Role.HUD) {
            // These owners place their pieces themselves.
            x = left(groups.getFirst());
            y = Integer.MAX_VALUE;
            for (var group : groups) {
                for (var piece : group.fragments()) {
                    x = Math.min(x, piece.x());
                    y = Math.min(y, piece.y());
                }
            }
            if (role == HalfpipeSprite.Role.NUMBER) {
                letter = digits().getOrDefault(groups.getFirst().geometry().getFirst().piece().rawTileWordLow11(), '\0');
            }
        } else if (role == HalfpipeSprite.Role.LETTER && state.artRole() == ArtRole.MESSAGES
                && state.mappingFrame() >= 0 && state.mappingFrame() < MESSAGE_LETTERS.length()) {
            letter = MESSAGE_LETTERS.charAt(state.mappingFrame());
        }
        return new HalfpipeSprite(id(state.identity().handle(), part), role, image(groups, x, y), x, y,
                state.mappingFrame(), letter, order, state.xFlip(), state.yFlip());
    }

    private Map<Integer, Character> digits() {
        if (digits == null) {
            digits = new HashMap<>();
            for (int i = 0; i < 10; i++) {
                var pieces = stage.getDataLoader().getNativeSpriteFrame(Sonic2SpecialStageRomMappings.Family.DIGITS, i).pieces();
                digits.put(pieces.getFirst().tileIndex() & 0x7FF, (char) ('0' + i));
            }
        }
        return digits;
    }

    /** Joins 8×8 pieces, front first, into one picture around the point ({@code x}, {@code y}). */
    private HalfpipeImage image(List<Sonic2SpecialStageSpriteAssembly.Group> groups, int x, int y) {
        if (groups == null) return null;
        int count = 0;
        for (var group : groups) count += group.fragments().size();
        if (count == 0) return null;
        int[] key = new int[count * 4];
        int at = 0, left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
        for (var group : groups) {
            for (var piece : group.fragments()) {
                int px = piece.x() - x, py = piece.y() - y;
                key[at++] = px;
                key[at++] = py;
                key[at++] = piece.firstPatternIndex();
                key[at++] = piece.paletteIndex() << 2 | (piece.hFlip() ? 1 : 0) | (piece.vFlip() ? 2 : 0);
                left = Math.min(left, px);
                top = Math.min(top, py);
                right = Math.max(right, px + 8);
                bottom = Math.max(bottom, py + 8);
            }
        }
        ImageKey imageKey = new ImageKey(key);
        HalfpipeImage known = images.get(imageKey);
        if (known != null) return known;
        int width = right - left, height = bottom - top;
        byte[] pixels = new byte[width * height];
        for (int i = 0; i < key.length; i += 4) {
            paint(key[i + 2], line(key[i + 3] >> 2), (key[i + 3] & 1) != 0, (key[i + 3] & 2) != 0,
                    pixels, width, key[i] - left, key[i + 1] - top, false);
        }
        HalfpipeImage made = new HalfpipeImage(++imageCount, width, height, -left, -top, pixels);
        images.put(imageKey, made);
        return made;
    }

    private void paint(int pattern, int line, boolean hFlip, boolean vFlip, byte[] out, int width, int x, int y, boolean over) {
        if (!PatternAtlasInternalAccess.copyTile(stage.lookGraphics(), pattern, tile)) return;
        for (int row = 0; row < 8; row++) {
            for (int column = 0; column < 8; column++) {
                int colour = tile[(vFlip ? 7 - row : row) * 8 + (hFlip ? 7 - column : column)] & 15;
                int to = (y + row) * width + x + column;
                if (colour != 0 && (over || out[to] == 0)) out[to] = (byte) (line * 16 + colour);
            }
        }
    }

    /** Our own numbering: the ROM's four lines, then any that another game's character brings. */
    private int line(int engineLine) {
        for (int i = 0; i < paletteLineCount; i++) if (paletteLines[i] == engineLine) return i;
        if (paletteLineCount == LOCAL_LINES) return 0;
        paletteLines[paletteLineCount] = engineLine;
        return paletteLineCount++;
    }

    private HalfpipeImage sky(GraphicsManager graphics) {
        byte[] mappings = stage.lookSky();
        if (mappings == null) return null;
        byte[] pixels = new byte[256 * 256];
        for (int i = 0; i < Math.min(mappings.length / 2, 32 * 32); i++) {
            int word = (mappings[i * 2] & 0xFF) << 8 | mappings[i * 2 + 1] & 0xFF;
            if (word == 0) continue;
            paint((word & 0x7FF) + stage.lookSkyPatterns(), word >> 13 & 3, (word & 0x800) != 0, (word & 0x1000) != 0,
                    pixels, 256, i % 32 * 8, i / 32 * 8, true);
        }
        return new HalfpipeImage(0, 256, 256, 0, 0, pixels);
    }

    private void colours(GraphicsManager graphics, HalfpipeFrame frame) {
        for (int line = 0; line < paletteLineCount; line++) {
            int[] argb = PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, paletteLines[line]);
            if (argb == null) continue;
            for (int i = 0; i < 16; i++) {
                int to = (line * 16 + i) * 3;
                frame.palette[to] = (argb[i] >> 16 & 255) / 255f;
                frame.palette[to + 1] = (argb[i] >> 8 & 255) / 255f;
                frame.palette[to + 2] = (argb[i] & 255) / 255f;
            }
        }
        Palette[] plain = stage.lookPalettes();
        for (int line = 0; line < 4; line++) {
            for (int i = 0; i < 16; i++) {
                Palette.Color colour = plain[line].getColor(i);
                int to = (line * 16 + i) * 3;
                frame.plainPalette[to] = (colour.r & 255) / 255f;
                frame.plainPalette[to + 1] = (colour.g & 255) / 255f;
                frame.plainPalette[to + 2] = (colour.b & 255) / 255f;
            }
        }
        PaletteFadePresentation fade = PaletteUploadPresentation.displayedFade(graphics);
        frame.fade = !fade.isActive() ? HalfpipeFrame.Fade.NONE : HalfpipeFrame.Fade.valueOf(fade.mode().name());
        frame.fadeProgress = Math.min(1, fade.steps() / (float) PaletteFadePresentation.COLOR_STEPS);
    }
}
