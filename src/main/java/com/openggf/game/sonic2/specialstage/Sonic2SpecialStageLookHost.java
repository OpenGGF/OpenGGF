package com.openggf.game.sonic2.specialstage;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.SpecialStageViewport;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.sonic2.specialstage.look.HalfpipeMotion;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTick;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.game.sonic2.specialstage.look.PlainLook;
import com.openggf.game.sonic2.specialstage.look.modern.ModernLook;
import com.openggf.game.specialstage.look.LookHost;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookImages;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;
import com.openggf.graphics.GraphicsManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.ArtRole;
import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.Handle;
import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.Kind;
import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStageSlotPool.RenderState;

/**
 * Draws the stage the way the player has chosen ({@link SonicConfiguration#S2_SPECIAL_STAGE_DISPLAY}).
 * The original is the ROM's own picture, carried on past both edges of its 256 columns to fill a wider
 * screen. The 3D displays hand the whole picture to a {@link StageLook}.
 *
 * <p>For those it copies each finished update out of the stage and lets {@link HalfpipeMotion} smooth
 * between them. It never writes to the stage, so replays, rewinds and scores cannot differ from the
 * original's, and the choice may change for any picture.</p>
 *
 * <p>A player who has only seen the original pays for nothing else. What draws another display is made ready by another
 * thread when the player first chooses it, and the display before stays on the screen until then. From there on this
 * keeps following the stage even while the original is on the screen, and all that the player has used draw in turn
 * behind the white screen that a stage loads behind. Every later switch then costs one ordinary picture and carries
 * straight on.</p>
 */
final class Sonic2SpecialStageLookHost extends LookHost<HalfpipeFrame> {
    /** Obj5A_MapUnc_35E1E's pictures. 10 and 11 are half letters that the ROM never shows alone. */
    private static final String MESSAGE_LETTERS = "GETRINSCOL\0\0PAYMW!";
    private static final double SECONDS_PER_UPDATE = 1 / 39.0;
    /** When the stage is told to stop, the camera rolls to rest over this much of its last step each update. */
    private static final double ROLL_OUT = 0.8;

    private final Sonic2SpecialStageManager stage;
    private final HalfpipeMotion motion = new HalfpipeMotion();
    private final Sonic2SpecialStageFlights flights = new Sonic2SpecialStageFlights();
    private final LookImages images = new LookImages();
    private HalfpipeTrack track;
    private byte[] trackLayout;
    private Map<Integer, Character> digits;
    private float[] timeAt = new float[4096];

    private boolean wide;

    Sonic2SpecialStageLookHost(Sonic2SpecialStageManager stage) {
        super(LookTarget.H32_PIXEL_ASPECT, 112, PlainLook::new, ModernLook::new);
        this.stage = stage;
        Arrays.fill(timeAt, Float.NaN);
    }

    @Override protected String choice() {
        return stage.lookSetting(SonicConfiguration.S2_SPECIAL_STAGE_DISPLAY);
    }

    /** The stage has finished an update. */
    void afterUpdate(GraphicsManager graphics) {
        if (!canDraw(graphics)) return;
        if (following()) capture(graphics);
        else if (wideScreen()) flights.follow(stage.getNativeRenderStates(), stage.lookUpdate());
    }

    void paused(boolean paused) {
        motion.paused(paused);
    }

    private boolean wideScreen() {
        return stage.getSpecialStageViewport().logicalWidth() > SpecialStageViewport.NATIVE_WIDTH;
    }

    boolean draw(GraphicsManager graphics) {
        boolean drawn = draw(graphics, stage.isEntryPresentationReady(), stage.getSpecialStageViewport().logicalWidth());
        wide = !drawn && canDraw(graphics) && wideScreen();
        return drawn;
    }

    @Override protected HalfpipeFrame frame(GraphicsManager graphics) {
        HalfpipeTick newest = motion.newest();
        if (newest == null || newest.update() != stage.lookUpdate()) capture(graphics);
        HalfpipeFrame frame = motion.show(now());
        frame.sonicName = stage.lookLeaderName();
        frame.tailsName = stage.lookFollowerName();
        return frame;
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

    @Override public void close(GraphicsManager graphics) {
        super.close(graphics);
        track = null;
        motion.reset();
        flights.clear();
        images.clear();
        Arrays.fill(timeAt, Float.NaN);
    }

    // Reading the stage

    private void capture(GraphicsManager graphics) {
        images.use(graphics);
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

        List<LookSprite> overlay = new ArrayList<>(), counters = new ArrayList<>(), spilled = new ArrayList<>();
        Map<Handle, LookSprite> objects = new HashMap<>(), objectShadows = new HashMap<>();
        Map<Kind, LookSprite> playerShadows = new HashMap<>();
        Map<Kind, RenderState> players = new HashMap<>();
        int order = 0;
        for (Map.Entry<Handle, List<Sonic2SpecialStageSpriteAssembly.Group>> entry : drawn.entrySet()) {
            RenderState state = state(states, entry.getKey());
            Kind kind = state.identity().kind();
            switch (kind) {
                case SONIC, TAILS, TAILS_TAIL -> { }
                case SONIC_SHADOW, TAILS_SHADOW, OBJECT_SHADOW -> {
                    LookSprite shadow = sprite(state, LookSprite.Role.SHADOW, entry.getValue(), 0, order++);
                    if (kind == Kind.OBJECT_SHADOW) objectShadows.put(state.identity().parent(), shadow);
                    else playerShadows.put(kind, shadow);
                }
                case RING, BOMB, EMERALD -> objects.put(entry.getKey(),
                        sprite(state, objectRole(state), entry.getValue(), 0, order++));
                case SPILLED_RING -> spilled.add(sprite(state, LookSprite.Role.RING, entry.getValue(), 0, order++));
                case HUD -> order = columns(state, entry.getValue(), order, counters);
                case PLAYER_COUNTER, TOTAL_COUNTER, VS_SCORE, RINGS_TO_GO_NUMBER, MESSAGE_DIGIT -> {
                    int part = 0;
                    boolean message = kind == Kind.MESSAGE_DIGIT || kind == Kind.RINGS_TO_GO_NUMBER;
                    for (var digit : entry.getValue()) {
                        (message ? overlay : counters).add(sprite(state, LookSprite.Role.NUMBER, List.of(digit), part++, order++));
                    }
                }
                default -> overlay.add(sprite(state, messageRole(kind), entry.getValue(), 0, order++));
            }
        }
        for (RenderState state : states) players.put(state.identity().kind(), state);
        // The table is front first; a painter wants the back first.
        Collections.reverse(overlay);
        Collections.reverse(counters);
        Collections.reverse(spilled);

        List<HalfpipeTick.Player> playerList = new ArrayList<>(2);
        player(playerList, stage.getSonicPlayer(), players.get(Kind.SONIC), null, LookSprite.Role.SONIC, bodies,
                playerShadows.get(Kind.SONIC_SHADOW));
        player(playerList, stage.getTailsPlayer(), players.get(Kind.TAILS), players.get(Kind.TAILS_TAIL),
                LookSprite.Role.TAILS, bodies, playerShadows.get(Kind.TAILS_SHADOW));
        playerList.sort((a, b) -> Integer.compare(b.priority(), a.priority()));

        var rings = stage.lookRings();
        var objectManager = stage.getObjectManager();
        int need = Math.max(0, stage.lookRingRequirement() - rings.totalRings());
        motion.add(new HalfpipeTick(update, time(update, last), stage.getCurrentStage(), track, s, playerList,
                items(objectManager, objects, objectShadows, s, last), spilled, overlay, counters,
                stage.getCheckpoint().rainbowStep(), rings.sonicRings(), rings.tailsRings(), rings.totalRings(), need, objectManager.isRingsToGoEnabled(),
                stage.lookSkyX(), stage.lookSkyY()), now());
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
                        LookSprite.Role role, Map<Handle, List<Sonic2SpecialStageSpriteAssembly.Group>> sprites,
                        LookSprite shadow) {
        if (player == null || body == null || player.getRoutine() == Sonic2SpecialStagePlayer.RoutineState.INIT) return;
        double x, y, nextX, nextY, z = player.getSSZPos();
        if (player.getRoutine() == Sonic2SpecialStagePlayer.RoutineState.NORMAL) {
            // ss_x and ss_y are whole pixels here, too coarse to move smoothly. The angle is what they come from.
            double angle = Math.toRadians(HalfpipeTrack.degrees(player.getAngle()));
            x = Math.sin(angle) * z;
            y = Math.cos(angle) * z;
            double next = Math.toRadians(HalfpipeTrack.degrees(player.expectedAngle()));
            nextX = Math.sin(next) * z;
            nextY = Math.cos(next) * z;
        } else {
            x = player.getSSXPos() + player.getSSXSub() / 65536.0;
            y = player.getSSYPos() + player.getSSYSub() / 65536.0;
            nextX = x + player.getXVel() / 256.0;
            nextY = y + player.getYVel() / 256.0;
        }
        boolean tailsShown = tails != null && player.getAnim() < 3;
        out.add(new HalfpipeTick.Player(role, body.visible(), image(sprites.get(body.identity().handle()), 0, 0),
                tailsShown ? image(sprites.get(tails.identity().handle()), 0, 0) : null,
                body.mappingFrame(), player.getXPos(), player.getYPos(), x, y, z, nextX, nextY,
                player.getRoutine() != Sonic2SpecialStagePlayer.RoutineState.NORMAL, player.isHurt(),
                player.isInvulnerable(), body.identity().priorityBucket() * 128 + body.identity().slot(), shadow));
    }

    private static List<HalfpipeTick.Item> items(Sonic2SpecialStageManager.Sonic2SpecialStageObjectManager objects,
                                                 Map<Handle, LookSprite> sprites, Map<Handle, LookSprite> shadows,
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
            LookSprite sprite = sprites.get(handle), shadow = shadows.get(handle);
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

    private static LookSprite.Role objectRole(RenderState state) {
        return switch (state.artRole()) {
            case STARS -> LookSprite.Role.SPARKLE;
            case BOMB -> LookSprite.Role.BOMB;
            case EXPLOSION -> LookSprite.Role.EXPLOSION;
            case EMERALD -> LookSprite.Role.EMERALD;
            default -> LookSprite.Role.RING;
        };
    }

    private static LookSprite.Role messageRole(Kind kind) {
        return switch (kind) {
            case BANNER, BANNER_PIECE -> LookSprite.Role.BANNER;
            case RAINBOW -> LookSprite.Role.RAINBOW;
            case WING -> LookSprite.Role.WINGS;
            case HAND -> LookSprite.Role.HAND;
            default -> LookSprite.Role.LETTER;
        };
    }

    private static long id(Handle handle, int part) {
        return handle.generation() << 16 | (long) handle.slot() << 8 | part;
    }

    /** One sprite for each name plate, so a wide screen can move them apart. */
    private int columns(RenderState state, List<Sonic2SpecialStageSpriteAssembly.Group> groups, int order,
                        List<LookSprite> out) {
        List<Sonic2SpecialStageSpriteAssembly.Group> sorted = new ArrayList<>(groups);
        sorted.sort((a, b) -> Integer.compare(left(a), left(b)));
        int part = 0, edge = Integer.MIN_VALUE;
        List<Sonic2SpecialStageSpriteAssembly.Group> column = new ArrayList<>();
        for (var group : sorted) {
            if (!column.isEmpty() && left(group) > edge + 12) {
                out.add(sprite(state, LookSprite.Role.HUD, column, part++, order++));
                column = new ArrayList<>();
            }
            column.add(group);
            for (var piece : group.fragments()) edge = Math.max(edge, piece.x() + 8);
        }
        if (!column.isEmpty()) out.add(sprite(state, LookSprite.Role.HUD, column, part, order++));
        return order;
    }

    private static int left(Sonic2SpecialStageSpriteAssembly.Group group) {
        int x = Integer.MAX_VALUE;
        for (var piece : group.fragments()) x = Math.min(x, piece.x());
        return x;
    }

    private LookSprite sprite(RenderState state, LookSprite.Role role,
                                  List<Sonic2SpecialStageSpriteAssembly.Group> groups, int part, int order) {
        int x = state.x(), y = state.y();
        char letter = 0;
        if (role == LookSprite.Role.NUMBER || role == LookSprite.Role.HUD) {
            // These owners place their pieces themselves.
            x = left(groups.getFirst());
            y = Integer.MAX_VALUE;
            for (var group : groups) {
                for (var piece : group.fragments()) {
                    x = Math.min(x, piece.x());
                    y = Math.min(y, piece.y());
                }
            }
            if (role == LookSprite.Role.NUMBER) {
                letter = digits().getOrDefault(groups.getFirst().geometry().getFirst().piece().rawTileWordLow11(), '\0');
            }
        } else if (role == LookSprite.Role.LETTER && state.artRole() == ArtRole.MESSAGES
                && state.mappingFrame() >= 0 && state.mappingFrame() < MESSAGE_LETTERS.length()) {
            letter = MESSAGE_LETTERS.charAt(state.mappingFrame());
        }
        return new LookSprite(id(state.identity().handle(), part), role, image(groups, x, y), x, y,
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
    private LookImage image(List<Sonic2SpecialStageSpriteAssembly.Group> groups, int x, int y) {
        if (groups == null) return null;
        images.begin();
        for (var group : groups) {
            for (var piece : group.fragments()) {
                images.tile(piece.firstPatternIndex(), piece.paletteIndex(), piece.hFlip(), piece.vFlip(),
                        piece.x() - x, piece.y() - y);
            }
        }
        return images.finish();
    }

    @Override protected LookImage sky(GraphicsManager graphics) {
        byte[] mappings = stage.lookSky();
        if (mappings == null) return null;
        images.use(graphics);
        byte[] pixels = new byte[256 * 256];
        for (int i = 0; i < Math.min(mappings.length / 2, 32 * 32); i++) {
            int word = (mappings[i * 2] & 0xFF) << 8 | mappings[i * 2 + 1] & 0xFF;
            if (word == 0) continue;
            images.paint((word & 0x7FF) + stage.lookSkyPatterns(), word >> 13 & 3, (word & 0x800) != 0, (word & 0x1000) != 0,
                    pixels, 256, i % 32 * 8, i / 32 * 8, true);
        }
        return new LookImage(0, 256, 256, 0, 0, pixels);
    }

    @Override protected void colours(GraphicsManager graphics, HalfpipeFrame frame) {
        images.colours(graphics, frame, stage.lookPalettes());
    }
}
