package com.openggf.game.coop;

import com.openggf.control.CoopInputFrame;
import com.openggf.control.CoopLocalInput;
import com.openggf.control.InputHandler;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.LevelState;
import com.openggf.game.GameModule;
import com.openggf.game.timing.VIntRunCounter;
import com.openggf.level.LevelManager;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.playable.CoopCarry;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.WorldSession;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** World-owned human seats. Neither the camera nor a device change can reorder them. */
public final class CoopRoster implements CoopLocalInput.Party {
    public record Seat(int slot, String bodyCode, CharacterKey character) { }
    public record Controls(long tick, CoopInputFrame previous, CoopInputFrame held) { }

    private final List<Seat> seats;
    private final CoopCamera camera;
    private final CoopCarry carries = new CoopCarry(this);
    public CoopCarry carries() { return carries; }
    private final CoopReturns returns;
    private final PlayerInputState[] inputs;
    private Controls controls;
    private int departed;

    @Override public boolean vacant(int seat) { return (departed & (1 << seat)) != 0; }
    public int activeCount() { return seats.size() - Integer.bitCount(departed); }
    public int pilot() { return Integer.numberOfTrailingZeros(~departed); }
    int departed() { return departed; }
    void restoreDeparted(int mask) { departed = mask; }

    void leave(CoopEvent event) {
        int seat = Objects.checkIndex(event.seat(), seats.size());
        if (activeCount() <= 1 || vacant(seat)) throw new IllegalStateException("No remaining player");
        // Keep the departing share in the team total without giving anyone
        // else their rings. Only the pilot's balance is implicit.
        if (!banks.isEmpty() && seat == pilot()) banks.get(seat).restore(banks.get(seat).getRings());
        carries.drop(seat);
        departed |= 1 << seat;
        // Flight owns the outgoing body's control lock until it can transfer it.
        if (!members.isEmpty() && members.get(seat) == leader() && CoopLeadership.inFlight()) return;
        returns.retire(seat);
    }
    private List<CoopRingBank> banks = List.of();
    private List<AbstractPlayableSprite> members = List.of();
    private SpriteManager sprites;
    private List<List<AbstractPlayableSprite>> partnersByLeader = List.of();

    public CoopRoster(GameplayLaunchTeam team, CoopSession.CameraRule rule) {
        int size = 1 + team.sidekicks().size();
        if (size < 2 || size > 4) throw new IllegalArgumentException("Co-op needs two to four players");
        var members = new ArrayList<Seat>(size);
        members.add(new Seat(0, team.main().persisted(), team.main()));
        for (int slot = 1; slot < size; slot++) {
            var character = team.sidekicks().get(slot - 1);
            members.add(new Seat(slot, character.persisted() + "_p" + (slot + 1), character));
        }
        seats = List.copyOf(members);
        inputs = new PlayerInputState[size];
        camera = new CoopCamera(this, rule);
        returns = new CoopReturns(this);
        resetControls();
    }

    public static void bindInput(InputHandler input, GameplayModeContext gameplay) {
        CoopLocalInput.bind(input, gameplay == null ? null : from(gameplay.getWorldSession()));
    }

    @Override public int seatCount() { return seats.size(); }
    @Override public CoopInputFrame restoredInput() { return controls.held(); }
    @Override public CoopPause createMenu(java.util.function.LongSupplier pass) {
        return new CoopPause(this, pass);
    }
    @Override public LogicalInputSnapshot project(CoopInputFrame row, CoopInputFrame previous) {
        return LogicalInputSnapshot.ofPlayers(bodyInput(pilot(), row, previous), secondaryInput(row, previous));
    }

    public static CoopRoster from(WorldSession world) {
        return WorldSessionPolicyAccess.getService(world, CoopRoster.class);
    }

    public static boolean isHuman(AbstractPlayableSprite actor) {
        var level = actor.currentLevelManagerIfAvailable();
        var roster = level == null ? null : from(level.getWorldSession());
        return roster != null && roster.slotOf(actor) >= 0;
    }

    /** Resolve the entire team before publishing a new binding, also on restore. */
    public void bind(SpriteManager sprites) {
        var bound = new ArrayList<AbstractPlayableSprite>(seats.size());
        for (Seat seat : seats) {
            if (!(sprites.getSprite(seat.bodyCode()) instanceof AbstractPlayableSprite actor)
                    || actor.isCpuControlled() || actor.getCpuController() != null
                    || !seat.character().equals(actor.characterKey())) {
                throw new IllegalStateException("Missing co-op player " + seat.bodyCode());
            }
            bound.add(actor);
        }
        members = List.copyOf(bound);
        this.sprites = sprites;
        partnersByLeader = members.stream().map(main ->
                members.stream().filter(member -> member != main).toList()).toList();
    }

    void bindLevel(LevelManager level) {
        banks = seats.stream().map(s -> new CoopRingBank(level, this, s.slot())).toList();
    }

    public LevelState levelState(AbstractPlayableSprite player, LevelState shared) {
        int slot = slotOf(player);
        return slot < 0 || shared == null ? shared : banks.get(slot);
    }

    int partnerRings() {
        int total = 0;
        for (int i = 0; i < banks.size(); i++) if (i != pilot()) total += banks.get(i).getRings();
        return total;
    }

    /** Seamless act changes can replace the level clock without placing the party again. */
    public void resetRingBalances() {
        for (var bank : banks) bank.restore(0);
    }

    List<Integer> captureRings() {
        return banks.stream().map(CoopRingBank::capture).toList();
    }

    void restoreRings(List<Integer> states) {
        for (int i = 0; i < states.size(); i++) banks.get(i).restore(states.get(i));
    }

    /** Also covers games with no native partner spawn step. */
    public void placePartners(AbstractPlayableSprite primary, WorldSession world) {
        var partners = partners();
        int spacing = CoopLanding.entrySpacing(primary, partners);
        int rank = 0;
        for (var player : partners) {
            player.resetState();
            if (returns.retired(slotOf(player))) {
                returns.retire(slotOf(player));
                continue;
            }
            player.setNativeSlotPresent(true);
            PlayableSpriteInternalAccess.initializeNativeSpeedWords(player, world);
            rank++;
            NativePositionOps.writeXPosResetSubpixel(player, Math.max(16, primary.getCentreX() - rank * spacing));
            NativePositionOps.writeYPosResetSubpixel(player, primary.getCentreY()
                    + primary.getYRadius() - player.getYRadius());
            player.setAir(primary.getAir());
            player.setDirection(primary.getDirection());
            player.setTopSolidBit(primary.getTopSolidBit());
            player.setLrbSolidBit(primary.getLrbSolidBit());
            player.resetPositionAndStatTableHistory();
        }
    }

    // The process clock belongs to the menu and ordinary games. Borrow it once
    // per world, after retiring the old clock and before installing a new one.
    private VIntRunCounter campaignClock;
    private long previousCount;

    public void startCampaign(GameModule module, VIntRunCounter clock) {
        if (campaignClock != null) return;
        if (clock.isObjectClockBound()) throw new IllegalStateException("Outgoing object clock is still bound");
        module.resetModuleScopedState();
        previousCount = clock.value();
        campaignClock = clock;
        clock.seed(0);
    }

    void unbind() {
        if (campaignClock != null) {
            campaignClock.seed(previousCount);
            campaignClock = null;
        }
        members = List.of();
        partnersByLeader = List.of();
        sprites = null;
    }

    public List<AbstractPlayableSprite> members() { return members; }
    public AbstractPlayableSprite leader() {
        var switched = SpriteManagerInternalAccess.controlledLeaderOverride(sprites);
        return switched == null ? members.getFirst() : switched;
    }

    public List<AbstractPlayableSprite> partners() {
        return members.isEmpty() ? List.of() : partnersByLeader.get(slotOf(leader()));
    }

    /** Per-player contacts run in seat order. Timers and object updates remain per object. */
    public void forEachActive(java.util.function.Consumer<AbstractPlayableSprite> visit) {
        for (int i = 0; i < members.size(); i++) {
            var player = members.get(i);
            if (!player.getDead() && !returns.at(i).away()) visit.accept(player);
        }
    }

    /** A co-op finish counts all banks. Native competition scores each runner separately. */
    public static int resultsRings(WorldSession world, LevelState level, AbstractPlayableSprite finisher) {
        return from(world) != null && level != null ? level.getRings() : finisher.getRingCount();
    }

    public int slotOf(Object actor) {
        for (int i = 0; i < members.size(); i++) if (members.get(i) == actor) return i;
        return -1;
    }

    /** Keep the seat and its inputs. Only its body sits out this scripted sequence. */
    public void sitOutFlight(AbstractPlayableSprite member) {
        int slot = slotOf(member);
        if (slot < 0 || member == leader()) throw new IllegalArgumentException("Expected a co-op wing");
        carries.drop(slot);
        returns.retire(slot);
    }

    public CoopCamera camera() { return camera; }
    CoopReturns returns() { return returns; }
    public CoopEvent recoveryEvent() { return returns.recovery(); }
    public boolean wipe() { return returns.wipe(); }

    public boolean returning(Object actor) {
        int slot = slotOf(actor);
        return slot >= 0 && returns.at(slot).away();
    }

    boolean canLead(int slot) {
        var actor = members.get(slot);
        return !returns.at(slot).away() && !actor.getDead() && !actor.isDrowningPreDeath() && !actor.isHidden();
    }

    public void afterObjects(LevelManager level, com.openggf.camera.Camera view) {
        carries.advance(level, view);
        returns.afterObjects(level, view);
    }

    public List<Seat> seats() { return seats; }
    public Controls controls() { return controls; }
    public PlayerInputState input(int slot) { return inputs[slot]; }

    /** Commit one complete row, once per actual tick. Never called for assembly or waiting. */
    void admit(CoopInputFrame frame, CoopInputFrame previous) {
        restoreControls(new Controls(controls.tick() + 1, previous, Objects.requireNonNull(frame)));
    }

    /** Rows are always in seat order, including rows made before a departure. */
    public PlayerInputState bodyInput(int body, CoopInputFrame frame, CoopInputFrame previous) {
        return vacant(body) ? PlayerInputState.neutral() : frame.input(body, previous);
    }

    /** Script controls follow the pilot without publishing the same pad as both native ports. */
    public PlayerInputState secondaryInput(CoopInputFrame frame, CoopInputFrame previous) {
        return pilot() == 1 ? PlayerInputState.neutral() : bodyInput(1, frame, previous);
    }

    public PlayerInputState secondaryInput() {
        return pilot() == 1 ? PlayerInputState.neutral() : input(1);
    }

    void resetControls() {
        camera.reset();
        returns.reset();
        controls = new Controls(0, CoopInputFrame.NEUTRAL, CoopInputFrame.NEUTRAL);
        Arrays.fill(inputs, PlayerInputState.neutral());
    }

    void restoreControls(Controls restored) {
        controls = restored;
        for (int slot = 0; slot < inputs.length; slot++) {
            inputs[slot] = bodyInput(slot, controls.held(), controls.previous());
        }
    }
}
