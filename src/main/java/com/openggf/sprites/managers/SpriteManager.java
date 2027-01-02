package com.openggf.sprites.managers;

import com.openggf.control.InputActionMasks;
import com.openggf.control.CoopLocalInput;
import com.openggf.game.coop.CoopRoster;
import com.openggf.control.CoopInputFrame;
import com.openggf.level.LevelMotionOwners;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_CONTROL;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT;

import com.openggf.audio.GameSound;
import com.openggf.configuration.KeyChord;
import com.openggf.control.InputHandler;
import com.openggf.game.JoypadPressSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.control.PlayerInputState;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.timer.TimerManager;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.internal.LevelDebugPlacementProvider;
import com.openggf.game.GameplayInputFilter;
import com.openggf.game.session.GameplayInputFilterAccess;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.camera.Camera;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.MotionPacket;
import com.openggf.graphics.SpriteMotionInternalAccess;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.graphics.RenderPriority;
import com.openggf.SpritePriorityLayerHook;
import com.openggf.level.LevelControllerPoll;
import com.openggf.level.LevelManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.physics.Direction;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.playable.CustomPlayablePhysics;
import com.openggf.sprites.playable.SidekickCpuController;
import com.openggf.sprites.SensorConfiguration;
import com.openggf.sprites.Sprite;
import com.openggf.game.GroundMode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Manages collection of available sprites to be provided to renderer and collision manager.
 * 
 * @author james
 * 
 */
@com.openggf.game.ModApi
public class SpriteManager implements PlayableSstDispatcher {
	private final SonicConfigurationService configService;

	private Map<String, Sprite> sprites;

	// Only actual followers live here. A co-op world's remaining humans have independent seats.
	private final List<AbstractPlayableSprite> sidekicks = new ArrayList<>();
	CoopRoster coop;
	private final Map<AbstractPlayableSprite, String> sidekickCharacterNames = new IdentityHashMap<>();
	private final Set<AbstractPlayableSprite> temporarySidekicks =
			Collections.newSetFromMap(new IdentityHashMap<>());
	// Immutable registration role: script-created actors own host ROM art, not launch donation.
	private final Set<AbstractPlayableSprite> nativeScriptedArtSidekicks =
			Collections.newSetFromMap(new IdentityHashMap<>());
	/**
	 * Re-creation factories for temporary sidekicks (e.g. the CNZ1 throwaway
	 * carry-in Tails), keyed by sprite code. A temporary sidekick can be removed
	 * mid-level (it flew off and self-deleted), but a rewind keyframe captured
	 * while it was alive still references it. On restore (or held-rewind scrub)
	 * the snapshot may contain a temporary-sidekick code that is no longer live;
	 * the factory rebuilds the fully-wired sprite so its per-sprite rewind state
	 * can be reapplied. Survives {@link #removeTemporarySidekick}/removal (only a
	 * full {@link #clearAllSprites()} drops it) so rewind can recreate it later.
	 */
	private final Map<String, java.util.function.Supplier<AbstractPlayableSprite>>
			temporarySidekickRecreators = new java.util.HashMap<>();

	/**
	 * Last removed instance of each rewind-recreatable temporary sidekick, by code.
	 * History captured while it was alive holds direct references to that sprite
	 * (solid-contact headroom/standing latches, plane-switcher sides). Re-admitting
	 * the identical sprite keeps them live; a factory-built replacement left every
	 * such entry keyed to the departed instance, so replay diverged.
	 */
	private final Map<String, RewindRetiredSidekick> removedRecreatableTemporaries = new java.util.HashMap<>();

	private final Map<String, RewindRetiredSidekick> rewindRetiredSidekicks = new java.util.LinkedHashMap<>();
	/** Live and script-retired followers in their original update order. */
	private final List<AbstractPlayableSprite> retiredRosterOrder = new ArrayList<>();
	final NativePlayerArtBindings nativePlayerArtBindings = new NativePlayerArtBindings(this);

    void forgetNativePlayerArt(AbstractPlayableSprite player) {
        nativePlayerArtBindings.forget(player);
    }

	private static final SensorConfiguration[][] MOVEMENT_MAPPING_ARRAY = createMovementMappingArray();

	private static final int BUCKET_COUNT = RenderPriority.MAX - RenderPriority.MIN + 1;
	@SuppressWarnings("unchecked")
	private final List<Sprite>[] lowPriorityBuckets = new ArrayList[BUCKET_COUNT];
	@SuppressWarnings("unchecked")
	private final List<Sprite>[] highPriorityBuckets = new ArrayList[BUCKET_COUNT];
	@SuppressWarnings("unchecked")
	private final List<AbstractPlayableSprite>[] unifiedBuckets = new ArrayList[BUCKET_COUNT];
	private final List<Sprite> nonPlayableSprites = new ArrayList<>();
	private boolean bucketsDirty = true;
	private boolean lastSidekickSuppressed = false;
	/** Checked once per render host; the collecting bucket pass is its only user. */
	private SpriteSatInternalAccess.Engine satAccess;
	// Render-input snapshot from the last bucket rebuild, used by
	// refreshRenderBucketsIfChanged() to detect priority/membership changes
	// without rebuilding every frame.
	private Sprite[] bucketSnapshotSprites = new Sprite[8];
	private int[] bucketSnapshotKeys = new int[8];
	private int bucketSnapshotCount;

	private LevelManager levelManager;

	private int testKey;
	private int debugModeKey;
	private boolean engineLevelDebugSelected;
	private final KeyChord superSonicDebugKey;
	private final KeyChord giveEmeraldsKey;
	private final KeyChord hyperFormDebugKey;
	private final KeyChord giveSuperEmeraldsKey;
	private int frameCounter;
	private boolean inputSuppressed;
	/**
	 * ROM {@code v_jpadpress1}/{@code v_jpadpress2} for the current level frame,
	 * published before the object pass so screen objects that poll a button
	 * (the GAME OVER card) read the same press edge the players do.
	 */
	private JoypadPressSnapshot joypadPressSnapshot = JoypadPressSnapshot.NONE;
	private InitialPlayableInput objectControllerSample = InitialPlayableInput.nativeNeutral();
	private boolean playbackInputSuppressed;
	private boolean liveDebugInputSuppressed;
	// publishHeldInputForLevelEvents() and update() are two phases of one frame. Retain the
	// already-filtered immutable P1 snapshot so level events and movement cannot observe two
	// callback results for the same raw live/replay input row.
	private InputHandler publishedInputHandler;
    private java.util.function.Supplier<InputHandler> levelEntryController;
	private PlayerInputState publishedRawPlayerOne;
	private PlayerInputState publishedEffectivePlayerOne;
	// Scratch for the current admitted native tick; the captured FIFO belongs to MotionMutatorRuntime.
	private PlayerInputState admittedMotionPlayerOne;
	private GameplayInputFilter publishedGameplayInputFilter;
	private final IdentityHashMap<AbstractPlayableSprite, Integer> playableUpdateOrder = new IdentityHashMap<>();
	// Reused per-frame scratch for buildPlayableUpdateOrderInto(); valid only
	// for the duration of one update()/updateWithoutInput() call.
	private final List<AbstractPlayableSprite> playableOrderScratch = new ArrayList<>();
	private final IdentityHashMap<AbstractPlayableSprite, Boolean> playableScheduledScratch =
			new IdentityHashMap<>();
	private final IdentityHashMap<AbstractPlayableSprite, Boolean> playableAvailableScratch =
			new IdentityHashMap<>();
	private final IdentityHashMap<AbstractPlayableSprite, List<Runnable>> deferredPostTickMutations =
			new IdentityHashMap<>();
	private AbstractPlayableSprite activePlayableUpdate;
	private boolean playableFrameActive;

	private com.openggf.sprites.playable.PlayableMutatorPolicySource mutatorPolicySource;
	private com.openggf.game.mutators.MotionMutatorRuntime motionMutators;
	/** Heroes mode: which body holds the controlled-leader role (see {@link TeamLeaderRoles}). */
	private final TeamLeaderRoles teamRoles = new TeamLeaderRoles(this);
	/** Heroes mode frame-boundary owner: runs before held input is published for a level frame. */
	private java.util.function.Consumer<InputHandler> frameBoundaryHook;
	/** Heroes mode: whether this session's team may switch leaders (session wiring, like the hooks). */
	private java.util.function.BooleanSupplier teamSwitchSource;
	/** Heroes mode: whether the leader can switch in this run, at this moment and with this team. */
	private java.util.function.BooleanSupplier leaderSwitchSource;
	/** Heroes mode presentation owner: draws a playable's body and any team effect around it. */
	private java.util.function.BiConsumer<AbstractPlayableSprite, Runnable> playableDrawHook;

	TeamLeaderRoles teamRoles() {
		return teamRoles;
	}

	AbstractPlayableSprite controlledLeaderOverride() {
		return teamRoles.leader();
	}

	/** The body the configured/session team made the main, regardless of who leads now. */
	AbstractPlayableSprite builtInMainBody() {
		var roster = nativeCompetitionRoster();
		if (roster != null) return roster.player(0);
		if (sprites.get(ActiveGameplayTeamResolver.resolveMainCharacterCode(configService))
				instanceof AbstractPlayableSprite playable) {
			return playable;
		}
		return teamRoles.leader() == null ? getMainPlayable() : null;
	}

	void setFrameBoundaryHook(java.util.function.Consumer<InputHandler> hook) {
		frameBoundaryHook = hook;
	}

	void setPlayableDrawHook(java.util.function.BiConsumer<AbstractPlayableSprite, Runnable> hook) {
		playableDrawHook = hook;
	}

	void setTeamSwitchSource(java.util.function.BooleanSupplier enabled, java.util.function.BooleanSupplier active) {
		teamSwitchSource = enabled;
		leaderSwitchSource = active;
	}

	boolean leaderCanSwitch() {
		return leaderSwitchSource != null && leaderSwitchSource.getAsBoolean();
	}

	boolean teamSwitchEnabled() {
		return teamSwitchSource != null && teamSwitchSource.getAsBoolean();
	}

	boolean isTemporarySidekick(AbstractPlayableSprite sprite) {
		return temporarySidekicks.contains(sprite);
	}

	/** Rebuilds the follower list in chain order after a leader-role change. */
	void rebuildFollowerList(List<AbstractPlayableSprite> followerOrder) {
		java.util.Map<AbstractPlayableSprite, String> names = new IdentityHashMap<>(sidekickCharacterNames);
		sidekicks.clear();
		for (AbstractPlayableSprite follower : followerOrder) {
			if (sprites.get(follower.getCode()) != follower) {
				throw new IllegalStateException("Follower is not registered: " + follower.getCode());
			}
			sidekicks.add(follower);
			sidekickCharacterNames.put(follower,
					names.getOrDefault(follower, follower.characterKey().persisted()));
		}
		bucketsDirty = true;
	}

	void bindMotionMutators(com.openggf.game.mutators.MotionMutatorRuntime runtime) {
		motionMutators = runtime;
		clearPreparedMotionInput();
		for (Sprite sprite : sprites.values()) {
			if (sprite instanceof AbstractPlayableSprite playable
					&& playable.getMovementManager() instanceof PlayableSpriteMovement movement) movement.motionMutators = runtime;
		}
	}

	void bindMutatorPolicies(com.openggf.sprites.playable.PlayableMutatorPolicySource source) {
		mutatorPolicySource = source;
		for (Sprite sprite : sprites.values()) {
			if (sprite instanceof AbstractPlayableSprite playable) {
				com.openggf.sprites.playable.PlayableSpriteInternalAccess.bindMutatorPolicies(playable, source);
			}
		}
	}

	public SpriteManager() {
		this(GameServices.configuration());
	}

	public SpriteManager(SonicConfigurationService configService) {
		this.configService = configService;
		sprites = new HashMap<String, Sprite>();
		for (int i = 0; i < BUCKET_COUNT; i++) {
			lowPriorityBuckets[i] = new ArrayList<>();
			highPriorityBuckets[i] = new ArrayList<>();
			unifiedBuckets[i] = new ArrayList<>();
		}
		testKey = configService.getInt(SonicConfiguration.TEST);
		debugModeKey = configService.getInt(SonicConfiguration.DEBUG_MODE_KEY);
		superSonicDebugKey = configService.getKeyChord(SonicConfiguration.SUPER_SONIC_DEBUG_KEY);
		giveEmeraldsKey = configService.getKeyChord(SonicConfiguration.GIVE_EMERALDS_KEY);
		hyperFormDebugKey = configService.getKeyChord(SonicConfiguration.HYPER_FORM_DEBUG_KEY);
		giveSuperEmeraldsKey = configService.getKeyChord(SonicConfiguration.GIVE_SUPER_EMERALDS_KEY);
	}

	/**
	 * Adds the given sprite to the SpriteManager. Returns true if we have
	 * overwritten a sprite, false if we are creating a new one.
	 * <p>
	 * If {@code sprite} is a CPU-controlled {@link AbstractPlayableSprite} that is
	 * not already tracked, it is added to the sidekick list so that
	 * {@link #getSidekicks()} returns it. Prefer
	 * {@link #addSprite(AbstractPlayableSprite, String)} when the character name is
	 * known.
	 *
	 * @param sprite
	 * @return true if an existing sprite was replaced
	 */
	public boolean addSprite(Sprite sprite) {
		bucketsDirty = true;
		if (sprite instanceof AbstractPlayableSprite playable) {
			com.openggf.sprites.playable.PlayableSpriteInternalAccess.bindMutatorPolicies(playable, mutatorPolicySource);
			if (playable.getMovementManager() instanceof PlayableSpriteMovement movement) movement.motionMutators = motionMutators;
		}
		var retired = rewindRetiredSidekicks.get(sprite.getCode());
		if (retired != null && retired.sprite() != sprite) {
			rewindRetiredSidekicks.remove(sprite.getCode());
		}
		var removedTemporary = removedRecreatableTemporaries.get(sprite.getCode());
		if (removedTemporary != null && removedTemporary.sprite() != sprite) {
			removedRecreatableTemporaries.remove(sprite.getCode());
		}
		Sprite previous = sprites.put(sprite.getCode(), sprite);
		boolean replaced = previous != null;
		if (previous instanceof AbstractPlayableSprite previousPlayable) {
			if (previous != sprite) com.openggf.sprites.playable.PlayableSpriteInternalAccess.bindMutatorPolicies(previousPlayable, null);
			if (previous != sprite && previousPlayable.getMovementManager() instanceof PlayableSpriteMovement movement) movement.motionMutators = null;
			sidekicks.remove(previousPlayable);
			sidekickCharacterNames.remove(previousPlayable);
			temporarySidekicks.remove(previousPlayable);
			nativeScriptedArtSidekicks.remove(previousPlayable);
		}
		if (sprite instanceof AbstractPlayableSprite playable && playable.isCpuControlled()) {
			sidekicks.add(playable);
			// characterName is null when registered via the untyped overload
		}
		return replaced;
	}

	/**
	 * Adds a CPU-controlled sidekick sprite with its character name for art loading.
	 * The character name is stored for later use by art loading and VRAM bank allocation.
	 */
	public void addSprite(AbstractPlayableSprite sprite, String characterName) {
		addSprite((Sprite) sprite);
		if (sprite.isCpuControlled()) {
			// addSprite(Sprite) already added the sprite to the sidekicks list on first
			// insertion. Just record the character name.
			sidekickCharacterNames.put(sprite, characterName);
		}
	}

	public void addTemporarySidekick(AbstractPlayableSprite sprite, String characterName) {
		addSprite(sprite, characterName);
		if (sprite.isCpuControlled()) {
			temporarySidekicks.add(sprite);
		}
	}

	/**
	 * Adds a temporary sidekick along with a factory that can rebuild it from
	 * scratch (fully wired: sprite + CPU controller + behavior) keyed by code.
	 * Used by mid-level throwaway sidekicks (e.g. the CNZ1 carry-in Tails) so a
	 * rewind keyframe captured while it was alive can recreate it after it has
	 * flown off and been removed. The factory must return a CPU-controlled sprite
	 * with the same {@code getCode()}; it is invoked during rewind restore and the
	 * snapshot's per-sprite state is reapplied afterward.
	 */
	public void addTemporarySidekick(AbstractPlayableSprite sprite, String characterName,
			java.util.function.Supplier<AbstractPlayableSprite> recreator) {
		addTemporarySidekick(sprite, characterName);
		if (sprite.isCpuControlled() && recreator != null) {
			temporarySidekickRecreators.put(sprite.getCode(), recreator);
		}
	}

	void addNativeScriptedTemporarySidekick(AbstractPlayableSprite sprite, String characterName,
			java.util.function.Supplier<AbstractPlayableSprite> recreator) {
		addTemporarySidekick(sprite, characterName, recreator);
		if (sprite.isCpuControlled()) nativeScriptedArtSidekicks.add(sprite);
	}

	boolean usesNativeScriptedArt(AbstractPlayableSprite sprite) {
		return nativeScriptedArtSidekicks.contains(sprite);
	}

	/** A scene may erase its followers while its same-world history still contains them. */
	void retireAllSidekicksForRewind() {
		for (var sidekick : new ArrayList<>(sidekicks)) retireSidekickForRewind(sidekick);
	}

	/**
	 * A script deleted one follower's object (for example a bonus object's
	 * {@code Delete_Referenced_Sprite} on {@code Player_2}). It stops updating,
	 * drawing and colliding, while same-world history can still restore it.
	 */
	void retireSidekickForRewind(AbstractPlayableSprite sidekick) {
		if (!sidekicks.contains(sidekick)) return;
		for (var live : sidekicks) if (!retiredRosterOrder.contains(live)) retiredRosterOrder.add(live);
		rewindRetiredSidekicks.put(sidekick.getCode(), new RewindRetiredSidekick(
				sidekick, sidekickCharacterNames.get(sidekick), temporarySidekicks.contains(sidekick),
				nativeScriptedArtSidekicks.contains(sidekick)));
		removeSprite(sidekick);
	}

	private void restoreRetiredSidekickRoster(Set<String> snapshotCodes) {
		// Re-admit in original roster order, at the original positions, so the CPU
		// leader chain and update order match, including duplicate characters.
		// Reapply per-sprite RAM in the ordinary restore below.
		for (var retired : rewindRetiredSidekicks.values()) {
			String code = retired.sprite().getCode();
			if (!snapshotCodes.contains(code)) {
				if (getSprite(code) == retired.sprite()) removeSprite(retired.sprite());
			} else if (getSprite(code) == null) {
				readmitRetiredSidekick(retired);
			}
		}
		restoreRetiredRosterOrder();
	}

	/**
	 * Ordinary return from a scene that deleted followers: the destination load
	 * recreates them, so the configured companions rejoin in their original order.
	 */
	void restoreRetiredSidekicksForReturn() {
		for (var retired : rewindRetiredSidekicks.values()) {
			if (getSprite(retired.sprite().getCode()) == null) readmitRetiredSidekick(retired);
		}
		restoreRetiredRosterOrder();
		rewindRetiredSidekicks.clear();
		retiredRosterOrder.clear();
	}

	private void readmitRetiredSidekick(RewindRetiredSidekick retired) {
		if (retired.temporary()) addTemporarySidekick(retired.sprite(), retired.characterName());
		else addSprite(retired.sprite(), retired.characterName());
		if (retired.nativeScriptedArt()) nativeScriptedArtSidekicks.add(retired.sprite());
	}

	/** Stable: followers absent from the recorded order keep their relative order last. */
	private void restoreRetiredRosterOrder() {
		if (retiredRosterOrder.isEmpty()) return;
		sidekicks.sort(java.util.Comparator.comparingInt(sidekick -> {
			int index = retiredRosterOrder.indexOf(sidekick);
			return index < 0 ? Integer.MAX_VALUE : index;
		}));
		bucketsDirty = true;
	}

	public void removeTemporarySidekicks() {
		if (temporarySidekicks.isEmpty()) {
			return;
		}
		for (AbstractPlayableSprite sidekick : new ArrayList<>(temporarySidekicks)) {
			removeSprite(sidekick);
		}
	}

	/**
	 * Removes a single sidekick only if it was registered as a temporary
	 * sidekick (via {@link #addTemporarySidekick}). No-op for permanently
	 * registered sidekicks. Used by the CNZ1 solo-Sonic carry-in Tails, which
	 * deletes its own throwaway carrier once it flies off-screen (ROM
	 * {@code loc_140AC}, sonic3k.asm:27003-27009).
	 *
	 * @return true if the sprite was a temporary sidekick and was removed
	 */
	public boolean removeTemporarySidekick(AbstractPlayableSprite sprite) {
		if (sprite == null || !temporarySidekicks.contains(sprite)) {
			return false;
		}
		return removeSprite(sprite);
	}

	/**
	 * Removes the Sprite with provided code from the SpriteManager. Returns
	 * true if a Sprite was removed and false if none could be found.
	 * 
	 * @param code
	 * @return
	 */
	public boolean removeSprite(String code) {
		return removeSprite(getSprite(code));
	}

	/**
	 * Removes all sprites from the manager.
	 * Useful for test cleanup to ensure a clean state.
	 */
	public void clearAllSprites() {
		nativePlayerArtBindings.clear();
		for (Sprite sprite : sprites.values()) {
			if (sprite instanceof AbstractPlayableSprite playable) {
				com.openggf.sprites.playable.PlayableSpriteInternalAccess.bindMutatorPolicies(playable, null);
				if (playable.getMovementManager() instanceof PlayableSpriteMovement movement) movement.motionMutators = null;
			}
		}
		sprites.clear();
		sidekicks.clear();
		sidekickCharacterNames.clear();
		temporarySidekicks.clear();
		nativeScriptedArtSidekicks.clear();
		temporarySidekickRecreators.clear();
		removedRecreatableTemporaries.clear();
		rewindRetiredSidekicks.clear();
		retiredRosterOrder.clear();
		teamRoles.clear();
		bucketsDirty = true;
	}

	/**
	 * Resets mutable state without destroying the singleton instance.
	 */
	public void resetState() {
		clearAllSprites();
		mutatorPolicySource = null;
		motionMutators = null;
		// frameBoundaryHook, playableDrawHook and teamSwitchSource are session wiring (GameplaySessionFactory),
		// kept across state resets.
		levelManager = null;
		frameCounter = 0;
		inputSuppressed = false;
		joypadPressSnapshot = JoypadPressSnapshot.NONE;
        objectControllerSample = InitialPlayableInput.nativeNeutral();
		playbackInputSuppressed = false;
		liveDebugInputSuppressed = false;
		lastSidekickSuppressed = false;
		playableUpdateOrder.clear();
		deferredPostTickMutations.clear();
		playableOrderScratch.clear();
		playableScheduledScratch.clear();
		playableAvailableScratch.clear();
		activePlayableUpdate = null;
		playableFrameActive = false;
		clearPublishedPlayerOne();
	}

	/**
	 * Forces the cached render buckets to rebuild on the next draw.
	 *
	 * Needed when per-frame state like high priority or bucket index changes
	 * outside add/remove paths (for example, plane switchers or zone events).
	 */
	public void invalidateRenderBuckets() {
		bucketsDirty = true;
	}

	/**
	 * Marks the cached render buckets dirty only when their inputs actually
	 * changed since the last rebuild. Playable-sprite priority is mutated from
	 * many gameplay paths (plane switchers, hurt/death, zone events, spin
	 * tubes) without notifying this manager, so there is no central mutation
	 * hook; this cheap once-per-frame scan replaces the previous unconditional
	 * per-frame rebuild while staying immune to untracked priority changes.
	 */
	public void refreshRenderBucketsIfChanged() {
		if (bucketsDirty) {
			return;
		}
		if (renderBucketInputsChanged()) {
			bucketsDirty = true;
		}
	}

	private boolean renderBucketInputsChanged() {
		return SpriteRenderBucketInputGate.inputsChanged(
				sprites, bucketSnapshotSprites, bucketSnapshotKeys, bucketSnapshotCount);
	}

	private void captureRenderBucketSnapshot() {
		int required = sprites.size();
		if (bucketSnapshotSprites.length < required) {
			int newLength = Math.max(required, bucketSnapshotSprites.length * 2);
			bucketSnapshotSprites = new Sprite[newLength];
			bucketSnapshotKeys = new int[newLength];
		}
		int position = 0;
		for (Sprite sprite : getAllSprites()) {
			bucketSnapshotSprites[position] = sprite;
			bucketSnapshotKeys[position] = SpriteRenderBucketInputGate.inputKey(sprite);
			position++;
		}
		// Release stale references beyond the live range so removed sprites
		// are not retained by the snapshot.
		for (int i = position; i < bucketSnapshotCount; i++) {
			bucketSnapshotSprites[i] = null;
		}
		bucketSnapshotCount = position;
	}

	public Collection<Sprite> getAllSprites() {
		return sprites.values();
	}

	public Sprite getSprite(String code) {
		return sprites.get(code);
	}

	/**
	 * Returns active partners in team order, including the other human seats in co-op.
	 * Returns empty list when sidekicks are suppressed for the current zone.
	 */
	public List<AbstractPlayableSprite> getSidekicks() {
		if (coop != null) return coopPartners(!isCpuSidekickSuppressed());
		var roster = nativeCompetitionRoster();
		if (roster != null) return roster.player(1) == null ? List.of() : List.of(roster.player(1));
		if (isCpuSidekickSuppressed()) {
			return List.of();
		}
		return Collections.unmodifiableList(sidekicks);
	}

	/**
	 * Returns registered partners without applying zone-level
	 * suppression. Trace comparison uses this to observe hidden/suppressed
	 * sidekick state without mutating it.
	 */
	public List<AbstractPlayableSprite> getRegisteredSidekicks() {
		if (coop != null) return coopPartners(true);
		var roster = nativeCompetitionRoster();
		if (roster != null) return roster.player(1) == null ? List.of() : List.of(roster.player(1));
		return Collections.unmodifiableList(sidekicks);
	}

	/**
	 * Returns the character name for a sidekick (e.g. "tails", "sonic", "knuckles").
	 */
	public String getSidekickCharacterName(AbstractPlayableSprite sidekick) {
		if (coop != null && coop.slotOf(sidekick) >= 0) return sidekick.characterKey().persisted();
		var roster = nativeCompetitionRoster();
		if (roster != null && roster.slotOf(sidekick) == 1) return sidekick.characterKey().persisted();
		return sidekickCharacterNames.get(sidekick);
	}


	/**
	 * Returns the current frame counter (gameplay frames since level boot).
	 * Increments at the start of each {@link #update(InputHandler)} call. Skipped
	 * when {@code stepFrame} returns early (e.g. for seamless transitions) and
	 * during {@code skipFrameFromRecording()} lag-frame skips, so this counter is
	 * <em>not</em> guaranteed to track ROM's {@code Level_frame_counter} unless
	 * the bootstrap explicitly aligns it.
	 */
	public int getFrameCounter() {
		return frameCounter;
	}

	/** Returns the active session/configured main playable participant. */
	public AbstractPlayableSprite getMainPlayable() {
		if (coop != null && !coop.members().isEmpty()) return coop.leader();
		var roster = nativeCompetitionRoster();
		if (roster != null) return roster.player(0);
		AbstractPlayableSprite switchedLeader = controlledLeaderOverride();
		if (switchedLeader != null) return switchedLeader;
		String mainCode = ActiveGameplayTeamResolver.resolveMainCharacterCode(configService);
		Sprite namedMain = sprites.get(mainCode);
		if (namedMain instanceof AbstractPlayableSprite playable && !playable.isCpuControlled()) {
			return playable;
		}

		// Compatibility for synthetic tests/tools whose sole playable uses a
		// non-character code. A second human makes the fallback intentionally
		// unresolved rather than dependent on HashMap iteration order.
		AbstractPlayableSprite main = null;
		for (Sprite sprite : sprites.values()) {
			if (!(sprite instanceof AbstractPlayableSprite playable) || playable.isCpuControlled()) {
				continue;
			}
			if (main != null && main != playable) {
				throw new IllegalStateException(
						"Cannot resolve main playable: configured/session participant '"
								+ mainCode + "' is absent and multiple non-CPU fallback candidates exist ('"
								+ main.getCode() + "', '" + playable.getCode() + "')");
			}
			main = playable;
		}
		return main;
	}

	/**
	 * Sets the gameplay frame counter. Used by trace-replay setup to align the
	 * engine's counter with the ROM's {@code Level_frame_counter} at the start
	 * of comparison so AI logic that gates on {@code (Level_frame_counter & MASK)}
	 * fires on the same frames as the ROM.
	 */
	public void setFrameCounter(int value) {
		this.frameCounter = value;
	}

    void bindLevelEntryController(java.util.function.Supplier<InputHandler> controller) {
        levelEntryController = controller;
    }

    PlayerInputState levelEntryPlayerOne() {
        InputHandler input = levelEntryController == null ? null : levelEntryController.get();
        return (input == null ? publishedLogicalInput() : input.logical()).player1();
    }

    com.openggf.control.LogicalInputSnapshot publishedLogicalInput() {
        return publishedInputHandler == null ? com.openggf.control.LogicalInputSnapshot.neutral() : publishedInputHandler.logical();
    }

	public void publishHeldInputForLevelEvents(InputHandler handler) {
		if (handler == null) {
			return;
		}
		// Heroes mode commits a team switch here, at the frame boundary, so level events and
		// every playable pass of this frame see one leader.
		if (frameBoundaryHook != null) frameBoundaryHook.accept(handler);
		boolean suppressInput = inputSuppressed
				|| (playbackInputSuppressed && !handler.hasLogicalOverride());
		PlayerInputState raw = handler.logical().player1();
		clearPreparedMotionInput();
		publishedInputHandler = handler;
		publishedRawPlayerOne = raw;
		publishedGameplayInputFilter = GameplayInputFilterAccess.currentSessionFilter();
		publishedEffectivePlayerOne = null;
		publishedEffectivePlayerOne = filterPlayerOne(raw, publishedGameplayInputFilter);
		for (Sprite sprite : getAllSprites()) {
			if (sprite instanceof AbstractPlayableSprite playable && !playable.isCpuControlled())
				playable.applyQueuedControlStateForFrameStart();
		}
		publishPlayerOneSnapshot(publishedEffectivePlayerOne, handler.logical().player2(), suppressInput);
	}

	void prepareMotionInputForNativeTick() {
		if (motionMutators == null || publishedInputHandler == null || admittedMotionPlayerOne != null) return;
		boolean suppressInput = inputSuppressed
				|| (playbackInputSuppressed && !publishedInputHandler.hasLogicalOverride());
		PlayerInputState raw = publishedInputHandler.logical().player1();
		GameplayInputFilter filter = GameplayInputFilterAccess.currentSessionFilter();
		if (raw != publishedRawPlayerOne || filter != publishedGameplayInputFilter) {
			publishedRawPlayerOne = raw;
			publishedGameplayInputFilter = filter;
			publishedEffectivePlayerOne = filterPlayerOne(raw, filter);
		}
		admittedMotionPlayerOne = motionMutators.admitInput(publishedEffectivePlayerOne, suppressInput);
		publishPlayerOneSnapshot(admittedMotionPlayerOne, publishedInputHandler.logical().player2(), suppressInput);
	}

	void clearPreparedMotionInput() { admittedMotionPlayerOne = null; }

	CoopInputFrame coopInput() {
		return inputSuppressed || (playbackInputSuppressed &&
				(publishedInputHandler == null || !publishedInputHandler.hasLogicalOverride()))
				? CoopInputFrame.NEUTRAL : CoopLocalInput.read(publishedInputHandler);
	}

	CoopInputFrame previousCoopInput() {
		return CoopLocalInput.previous(publishedInputHandler);
	}

	void publishCoopInput() {
		var first = coop.input(coop.pilot());
		var second = coop.secondaryInput();
		joypadPressSnapshot = new JoypadPressSnapshot(first.actionPressedMask(), first.startPressed(),
				second.actionPressedMask(), second.startPressed());
		for (var seat : coop.seats()) {
			var actor = coop.members().get(seat.slot());
			int held = coop.input(seat.slot()).heldMask();
			actor.setDirectionalInputPressed((held & AbstractPlayableSprite.INPUT_UP) != 0,
					(held & AbstractPlayableSprite.INPUT_DOWN) != 0, (held & AbstractPlayableSprite.INPUT_LEFT) != 0,
					(held & AbstractPlayableSprite.INPUT_RIGHT) != 0);
		}
	}

	private void publishPlayerOneSnapshot(PlayerInputState p1, PlayerInputState p2, boolean suppressInput) {
		if (coop != null) return; // Publish once the native tick is admitted, after setup/holds.
		p2 = physicalControllerSample(p2);
		joypadPressSnapshot = suppressInput
				? JoypadPressSnapshot.NONE
				: new JoypadPressSnapshot(
						p1.actionPressedMask(), p1.startPressed(),
						p2.actionPressedMask(), p2.startPressed());
		int p1Held = !suppressInput ? p1.heldMask() : 0;
		boolean up = (p1Held & AbstractPlayableSprite.INPUT_UP) != 0;
		boolean down = (p1Held & AbstractPlayableSprite.INPUT_DOWN) != 0;
		boolean left = (p1Held & AbstractPlayableSprite.INPUT_LEFT) != 0;
		boolean right = (p1Held & AbstractPlayableSprite.INPUT_RIGHT) != 0;
		for (Sprite sprite : getAllSprites()) {
			if (sprite instanceof AbstractPlayableSprite playable && !playable.isCpuControlled()) {
				var roster = nativeCompetitionRoster();
				if (roster != null && roster.slotOf(playable) == 1) {
					int held = suppressInput ? 0 : p2.heldMask();
					playable.setDirectionalInputPressed(
							(held & AbstractPlayableSprite.INPUT_UP) != 0,
							(held & AbstractPlayableSprite.INPUT_DOWN) != 0,
							(held & AbstractPlayableSprite.INPUT_LEFT) != 0,
							(held & AbstractPlayableSprite.INPUT_RIGHT) != 0);
				} else playable.setDirectionalInputPressed(up, down, left, right);
			}
		}
	}

	/** This level frame's controller press edges; {@link JoypadPressSnapshot#NONE} while input is suppressed. */
	public JoypadPressSnapshot getJoypadPressSnapshot() {
		return joypadPressSnapshot;
	}

    int objectControllerPressed(boolean secondController) {
        return secondController ? objectControllerSample.p2Pressed() : objectControllerSample.p1Pressed();
    }


    private java.util.Map<String, PlayerInputState> scriptedActorInputs;
    private record CreditsDemoPress(AbstractPlayableSprite player, boolean jumpPress) { }
    // Valid only inside the ending owner's one canonical gameplay pass. Previous
    // held input already belongs to the player's captured logical controller bank.
    private CreditsDemoPress creditsDemoPress;

    void withCreditsDemoInputPresses(AbstractPlayableSprite player, boolean repeatHeldPresses, Runnable frame) {
        if (creditsDemoPress != null) throw new IllegalStateException("Nested credits input frame");
        boolean held = player.isForcedInputActive(AbstractPlayableSprite.INPUT_JUMP);
        boolean previous = (player.getLogicalInputState() & AbstractPlayableSprite.INPUT_JUMP) != 0;
        creditsDemoPress = new CreditsDemoPress(player, held && (repeatHeldPresses || !previous));
        try { frame.run(); }
        finally { creditsDemoPress = null; }
    }

    boolean ownsScriptedInput(AbstractPlayableSprite sprite) {
        return scriptedActorInputs != null && getSprite(sprite.getCode()) == sprite
                && scriptedActorInputs.containsKey(sprite.getCode());
    }

    /** Frame-scoped independent controllers; the canonical playable/object passes still own updates. */
    public void withScriptedInputs(java.util.Map<String, PlayerInputState> inputs,
                                   java.util.function.Consumer<InputHandler> frame) {
        if (scriptedActorInputs != null) throw new IllegalStateException("Nested scripted input frame");
        scriptedActorInputs = java.util.Map.copyOf(inputs);
        var handler = new InputHandler();
        var main = getMainPlayable();
        PlayerInputState first = main == null ? PlayerInputState.neutral()
                : scriptedActorInputs.getOrDefault(main.getCode(), PlayerInputState.neutral());
        PlayerInputState second = sidekicks.isEmpty() ? PlayerInputState.neutral()
                : scriptedActorInputs.getOrDefault(sidekicks.getFirst().getCode(), PlayerInputState.neutral());
        handler.setLogicalOverride(com.openggf.control.LogicalInputSnapshot.ofPlayers(first, second));
        try {
            publishHeldInputForLevelEvents(handler);
            for (var entry : scriptedActorInputs.entrySet()) {
                var sprite = getSprite(entry.getKey());
                if (sprite instanceof AbstractPlayableSprite playable) {
                    int held = entry.getValue().heldMask(), pressed = entry.getValue().pressedMask();
                    playable.setDirectionalInputPressed((held & AbstractPlayableSprite.INPUT_UP) != 0,
                            (held & AbstractPlayableSprite.INPUT_DOWN) != 0, (held & AbstractPlayableSprite.INPUT_LEFT) != 0,
                            (held & AbstractPlayableSprite.INPUT_RIGHT) != 0);
                    playable.setJumpInputPressed((held & AbstractPlayableSprite.INPUT_JUMP) != 0,
                            (pressed & AbstractPlayableSprite.INPUT_JUMP) != 0);
                }
            }
            frame.accept(handler);
        } finally { scriptedActorInputs = null; }
    }

    public void updateScripted(java.util.Map<String, PlayerInputState> inputs) {
        withScriptedInputs(inputs, this::update);
    }

	public void update(InputHandler handler) {
		if (mutatorPolicySource != null) mutatorPolicySource.beforeForwardTick();
		frameCounter++;
		boolean suppressInput = inputSuppressed
				|| (playbackInputSuppressed && !handler.hasLogicalOverride());
		PlayerInputState p1 = admittedMotionPlayerOne;
		if (p1 != null) {
			clearPublishedPlayerOne();
		} else {
			p1 = effectivePlayerOneForUpdate(handler);
			if (motionMutators != null) p1 = motionMutators.admitInput(p1, suppressInput);
		}
		if (coop != null) p1 = coop.input(coop.pilot());
		int p1Held = !suppressInput ? p1.heldMask() : 0;
		int p1Pressed = !suppressInput ? p1.pressedMask() : 0;
		int p1ActionPressedMask = !suppressInput ? p1.actionPressedMask() : 0;
		// Controller 2 input (Tails CPU manual override / sidekick respawn).
		// ROM convention:
		//   Ctrl_2_held    = bits currently pressed THIS frame
		//   Ctrl_2_logical = bits that just transitioned from up to down ("just-pressed")
		// SidekickCpuController treats them differently: e.g. updateCatchUpFlight
		// uses controller2Logical (edge-detect) to fire the early A/B/C/START
		// trigger, while the manual-control timer uses controller2Held.
		int p2Held = 0;
		int p2Logical = 0;
		int p2ActionPressedMask = 0;
		if (!suppressInput) {
			PlayerInputState p2 = coop == null ? physicalControllerSample(handler.logical().player2()) : coop.secondaryInput();
			p2Held = p2.heldMask();
			p2Logical = p2.pressedMask();
			p2ActionPressedMask = p2.actionPressedMask();
			if (p2.startPressed()) {
				p2Logical |= 0x20;
			}
		}
		boolean recordedDebugInput = liveDebugInputSuppressed && handler.hasLogicalOverride();
		boolean allowLiveDebugInput = !liveDebugInputSuppressed;
		boolean testButton = allowLiveDebugInput && !suppressInput && handler.isKeyDown(testKey);
		boolean speedUp = recordedDebugInput ? handler.isShiftDown()
				: allowLiveDebugInput && isDebugSpeedUpModifierDown(handler);
		boolean slowDown = recordedDebugInput ? handler.isControlDown()
				: allowLiveDebugInput && isDebugSlowDownModifierDown(handler);
		boolean debugShortcutsEnabled = configService.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED);
		var placementProvider = LevelDebugPlacement.provider(getLevelManager());
		boolean engineDebug = LevelDebugPlacement.engineMode(configService, placementProvider);
		if (engineLevelDebugSelected && !engineDebug) {
			for (Sprite sprite : getAllSprites()) {
				if (sprite instanceof AbstractPlayableSprite player && player.isDebugMode()) {
					player.toggleDebugMode();
				}
			}
		}
		engineLevelDebugSelected = engineDebug;
		boolean debugModePressed = engineDebug && debugShortcutsEnabled
				&& (allowLiveDebugInput || recordedDebugInput) && handler.isKeyPressed(debugModeKey);
		boolean superSonicDebugPressed = superShortcutPressed(handler);
		boolean giveEmeraldsPressed = debugShortcutsEnabled && allowLiveDebugInput
				&& isChordPressed(handler, giveEmeraldsKey);
		boolean giveSuperEmeraldsPressed = debugShortcutsEnabled && allowLiveDebugInput
				&& isChordPressed(handler, giveSuperEmeraldsKey);

		// Give all chaos emeralds, or the host's own collectibles (debug)
		var hostedForm = giveEmeraldsPressed
				? GameServices.module().getGameService(com.openggf.game.internal.HostedSuperForm.class) : null;
		if (hostedForm != null) {
			hostedForm.giveAllCollectibles();
		} else if (giveEmeraldsPressed) {
			var gsm = currentGameStateManager();
			if (!gsm.hasAllEmeralds()) {
				for (int i = 0; i < gsm.getChaosEmeraldCount(); i++) {
					gsm.markEmeraldCollected(i);
				}
				GameServices.audio().playSfx(GameSound.CHECKPOINT);
			}
		}
		if (giveSuperEmeraldsPressed) {
			var gsm = currentGameStateManager();
			if (!gsm.hasAllSuperEmeralds()) {
				for (int i = 0; i < gsm.getChaosEmeraldCount(); i++) {
					gsm.markSuperEmeraldCollected(i);
				}
				GameServices.audio().playSfx(GameSound.CHECKPOINT);
			}
		}

		processPlayableSlots(PlayableDispatchContext.ordinary(
				ProcessSpritesEpoch.ordinary(
						frameCounter,
						currentObjectDispatchOrdinal()),
				new InitialPlayableInput(
						p1Held, p1Pressed, p1ActionPressedMask, p2Held, p2Logical, p2ActionPressedMask, true),
				testButton,
				speedUp,
				slowDown,
				debugModePressed,
				superSonicDebugPressed), placementProvider,
				suppressInput ? PlayerInputState.neutral() : p1, engineDebug);
	}

	boolean superShortcutPressed(InputHandler handler) {
		return !liveDebugInputSuppressed && configService.getBoolean(SonicConfiguration.DEBUG_VIEW_ENABLED)
				&& (isChordPressed(handler, superSonicDebugKey) || isChordPressed(handler, hyperFormDebugKey));
	}

	private static boolean isChordPressed(InputHandler handler, KeyChord chord) {
		return chord.isBound()
				&& handler.isKeyPressed(chord.keyCode())
				&& chord.matchesModifiers(handler.isShiftDown(), handler.isControlDown(),
						handler.isAltDown(), handler.isSuperDown());
	}

	@Override
	public void processInitialPlayableSlots(
			ProcessSpritesEpoch epoch,
			InitialPlayableInput input) {
		if (epoch == null) {
			throw new IllegalArgumentException("epoch must not be null");
		}
		if (input == null) {
			throw new IllegalArgumentException("input must not be null");
		}
		if (epoch.advanceGameplayCounter()) {
			throw new IllegalArgumentException(
					"initial playable dispatch must not advance the gameplay counter");
		}
		validateInitialProcessSpritesEpoch(epoch);
		processPlayableSlots(PlayableDispatchContext.initial(epoch, input));
	}

	private void validateInitialProcessSpritesEpoch(ProcessSpritesEpoch epoch) {
		LevelManager manager = getLevelManager();
		int levelEpoch = manager != null ? manager.getFrameCounter() : 0;
		ObjectManager objects = manager != null ? manager.getObjectManager() : null;
		int completedObjectOrdinal = currentObjectDispatchOrdinal();
		int setupObjectOrdinal = objects != null
				&& objects.hasActiveInitialProcessSpritesDispatch()
				? completedObjectOrdinal
				: completedObjectOrdinal + 1;
		if (frameCounter != epoch.nativeLevelEpoch()
				|| levelEpoch != epoch.nativeLevelEpoch()
				|| setupObjectOrdinal != epoch.objectDispatchOrdinal()) {
			throw new IllegalArgumentException(
					"initial Process_Sprites epoch does not match production counters: "
							+ "expected level/sprite/object="
							+ levelEpoch + "/" + frameCounter + "/" + setupObjectOrdinal
							+ ", received " + epoch.nativeLevelEpoch() + "/"
							+ epoch.nativeLevelEpoch() + "/" + epoch.objectDispatchOrdinal());
		}
	}

	/**
	 * S2 Level's leading RunObjects and locked leave-loop player slots. These
	 * execute ordinary physics, history and animation with both controllers zero,
	 * while Level_frame_counter remains zero. Level (s2.asm:4945-4952) clears
	 * and locks both controllers; Level_FromCheckpoint (s2.asm:5004-5009) and
	 * Level_FromCheckpoint (s2.asm:5056-5066) own these object passes. The caller
	 * owns the following object pass and any preceding WaitForVint; neither
	 * clock advances here.
	 */
	void runNativeCompetitionTitlePlayablePass() {
		var roster = nativeCompetitionRoster();
		LevelManager manager = getLevelManager();
		ObjectManager objects = manager != null ? manager.getObjectManager() : null;
		if (roster == null || objects == null || frameCounter != 0
				|| manager.getFrameCounter() != 0 || objects.hasActiveInitialProcessSpritesDispatch()) {
			throw new IllegalStateException("Native title playable pass requires the assembled zero-epoch world");
		}
		AbstractPlayableSprite p1 = roster.player(0);
		AbstractPlayableSprite p2 = roster.player(1);
		if (p1 == null || p2 == null || p1 == p2) {
			throw new IllegalStateException("Native title playable pass requires two distinct human actors");
		}
		for (AbstractPlayableSprite player : List.of(p1, p2)) {
			if (player.isCpuControlled() || player.getCpuController() != null
					|| sprites.get(player.getCode()) != player
					|| player.currentSpriteManagerOrNull() != this
					|| player.currentLevelManagerIfAvailable() != manager) {
				throw new IllegalStateException("Native title playable pass requires this world's registered human actors");
			}
		}
		var epoch = new ProcessSpritesEpoch(0, objects.getFrameCounter() + 1, false);
		try (var ignored = NativeCompetitionTitlePlayableScope.enter(p1, p2)) {
			processPlayableSlots(PlayableDispatchContext.ordinaryWithoutInput(epoch));
		}
	}

	/** Ordinary playable physics inside an already-owned initial object scope, with no clock advance. */
	void runNativeUncountedPlayablePass() {
		LevelManager level = getLevelManager();
		ObjectManager objects = level != null ? level.getObjectManager() : null;
		if (objects == null || !objects.hasActiveInitialProcessSpritesDispatch())
			throw new IllegalStateException("Native uncounted playable pass requires the actual initial object scope");
		// Level_FDLoop keeps executing objects after it stops incrementing
		// v_framecount (sonic.asm:3073-3090). The next uncounted assembly
		// therefore inherits independently owned level and sprite clocks.
		// Preserve both until the native post-pass clear; do not use the
		// synchronized fresh Process_Sprites epoch validator here.
		var epoch = new ProcessSpritesEpoch(level.getFrameCounter(), objects.getFrameCounter(), false);
		processPlayableSlots(PlayableDispatchContext.nativeUncounted(epoch));
	}

	private void processPlayableSlots(PlayableDispatchContext context) {
		processPlayableSlots(context, null, PlayerInputState.neutral(), true);
	}

	private void processPlayableSlots(PlayableDispatchContext context,
			LevelDebugPlacementProvider placementProvider, PlayerInputState playerOneInput,
			boolean engineDebug) {
		processPlayableSlots(context, placementProvider, playerOneInput, engineDebug, null);
	}

	void runInitialTitlePlayer(AbstractPlayableSprite player) {
		if (frameCounter != 0 || getLevelManager().getFrameCounter() != 0) {
			throw new IllegalStateException("Leading player dispatch requires the cleared gameplay clock");
		}
		if (player == getMainPlayable()) {
			// This dispatch assembles the roster before the first forward
			// tick. Leave pending mutator changes and input history alone.
			clearPublishedPlayerOne();
		} else if (!getSidekicks().contains(player)) {
			throw new IllegalStateException("No such player in the title pass");
		}
		var epoch = new ProcessSpritesEpoch(0, currentObjectDispatchOrdinal() + 1, false);
		processPlayableSlots(PlayableDispatchContext.lockedTitleSlot(epoch), null,
				PlayerInputState.neutral(), true, player);
	}

	private void processPlayableSlots(PlayableDispatchContext context,
			LevelDebugPlacementProvider placementProvider, PlayerInputState playerOneInput,
			boolean engineDebug, AbstractPlayableSprite selectedSlot) {
        // Objects read this tick's physical controller edges after the playable slots
        // have composed their own scripted, forced or CPU logical input.
        objectControllerSample = context.input();
		// Note: bucketsDirty is already marked in addSprite()/removeSprite(),
		// no need to unconditionally mark dirty every frame.
		Collection<Sprite> sprites = getAllSprites();
		List<AbstractPlayableSprite> playables = buildPlayableUpdateOrderInto(
				sprites, sidekicks, isCpuSidekickSuppressed(),
				playableOrderScratch, playableScheduledScratch, playableAvailableScratch);
		var nativeRoster = nativeCompetitionRoster();
		if (coop != null) {
			// Humans first, then any temporary scripted actors in their original order.
			playables.removeIf(actor -> coop.slotOf(actor) >= 0);
			playables.addAll(0, coop.members());
		} else if (nativeRoster != null) {
			// Native SST player slots execute in controller order, independent of
			// map iteration, selected character, or ordinary CPU-follow ordering.
			playables.clear();
			if (nativeRoster.player(0) != null) playables.add(nativeRoster.player(0));
			if (nativeRoster.player(1) != null) playables.add(nativeRoster.player(1));
		}
		beginPlayableFrame(selectedSlot == null ? playables : List.of(selectedSlot),
				selectedSlot == null || selectedSlot == getMainPlayable());

		InitialPlayableInput input = context.input();
		int p1Held = input.p1Held();
		boolean up = (p1Held & AbstractPlayableSprite.INPUT_UP) != 0;
		boolean down = (p1Held & AbstractPlayableSprite.INPUT_DOWN) != 0;
		boolean left = (p1Held & AbstractPlayableSprite.INPUT_LEFT) != 0;
		boolean right = (p1Held & AbstractPlayableSprite.INPUT_RIGHT) != 0;
		boolean jump = (p1Held & AbstractPlayableSprite.INPUT_JUMP) != 0;
		boolean rawJumpPress = (input.p1Pressed() & AbstractPlayableSprite.INPUT_JUMP) != 0;
		LevelManager levelManager = getLevelManager();
		int cadence = context.epoch().nativeLevelEpoch();
		AbstractPlayableSprite placementActor = placementProvider != null && nativeRoster == null
				? getMainPlayable() : null;
		try {
			for (AbstractPlayableSprite playable : playables) {
				if (selectedSlot != null && selectedSlot != playable) continue;
				activePlayableUpdate = playable;
				try {
					if (context.initialAssemblySlot()) {
						initializeInitialAssemblyPlayableSlot(playable);
					}
					if (input.consumeQueuedObjectControlState()) {
						playable.applyQueuedControlStateForFrameStart();
					}
					if (playable == placementActor && LevelDebugPlacement.of(currentGameStateManager())
							.dispatch(placementProvider, levelManager, playable, playerOneInput, engineDebug)) {
						continue;
					}
					if (context.debugModePressed()) {
						playable.toggleDebugMode();
					}
					if (context.superSonicDebugPressed()) {
						com.openggf.sprites.playable.SuperStateInternalAccess.toggleDebugForm(playable);
					}

                    boolean primaryDrowning = com.openggf.sprites.playable.PlayableSpriteInternalAccess
                            .hasPrimaryDrowningRoutine(playable);
                    PlayerInputState actorInput = actorInput(playable, context);
                    refreshPhysicalControllerBeforePrimaryDispatch(playable, input, nativeRoster, primaryDrowning, actorInput);

					if (context.initialAssemblySlot()) {
						publishInitialAssemblyInput(playable, input);
						continue;
					}

                    if ((playable.isCpuControlled() || coop != null && coop.partners().contains(playable)) && GameServices.hasRuntime()
                            && GameServices.zoneRuntimeState() instanceof com.openggf.game.internal.ScriptedTeamFlight flight
                            && flight.teamInFlight()) {
                        playable.getAnimationManager().update(cadence);
                        playable.tickStatus();
                        playable.endOfTick();
                        continue;
                    }
                    if (primaryDrowning) {
                        tickPlayablePhysics(playable, false, false, false, false, false, false,
                                false, false, levelManager, cadence);
                        continue;
                    }

					boolean effectiveUp, effectiveDown, effectiveLeft, effectiveRight, effectiveJump, effectiveTest;
					SidekickCpuController cpuControllerForDiagnostics = null;

					if (scriptedActorInputs == null && context.runCpuControllers()
							&& playable.isCpuControlled()
							&& playable.getCpuController() != null) {
						// CPU-controlled sprite: run AI to generate virtual input
						var cpuController = playable.getCpuController();
						cpuControllerForDiagnostics = cpuController;
						if (context.epoch().advanceGameplayCounter()) {
							cpuController.update(cadence);
						} else {
							com.openggf.sprites.playable.PlayableSpriteInternalAccess
									.updateCpuAtLevelEpoch(cpuController, cadence);
						}

						boolean aiUp = cpuController.getInputUp();
						boolean aiDown = cpuController.getInputDown();
						boolean aiLeft = cpuController.getInputLeft();
						boolean aiRight = cpuController.getInputRight();
						boolean aiJump = cpuController.getInputJump();
						boolean aiJumpPress = cpuController.getInputJumpPress();

						boolean forcedRight = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_RIGHT)
								|| playable.isForceInputRight();
						boolean forcedLeft = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_LEFT);
						boolean forcedUp = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_UP);
						boolean forcedDown = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_DOWN);
						boolean forcedJump = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_JUMP);
						effectiveRight = aiRight || forcedRight;
						effectiveLeft = (aiLeft || forcedLeft) && !forcedRight;
						effectiveUp = aiUp || forcedUp;
						effectiveDown = aiDown || forcedDown;
						effectiveJump = aiJump || forcedJump;
						effectiveTest = false;

						publishInputState(playable,
								aiUp, aiDown, aiLeft, aiRight, aiJump, aiJumpPress,
								effectiveUp, effectiveDown, effectiveLeft, effectiveRight, effectiveJump,
								true, aiJumpPress);

						// If approaching (respawn in progress) and the strategy handles movement
						// directly (Tails fly-in, Knuckles glide), skip normal physics.
						// Strategies that need physics (Sonic walk/spindash) fall through.
						if (cpuController.isApproaching()
								&& !cpuController.getRespawnStrategy().requiresPhysics()) {
							applyScreenYWrapValueAfterControl(playable);
							playable.getAnimationManager().update(cadence);
							tickDisplayPhaseTimers(playable);
							playable.tickStatus();
							playable.endOfTick();
							continue;
						}
						if (aiJumpPress) {
							playable.setForcedJumpPress(true);
						}
                    } else {
                        boolean nativeSecondController = scriptedActorInputs == null && nativeRoster != null
                                && nativeRoster.slotOf(playable) == 1;
                        int actorHeld = actorInput != null ? actorInput.heldMask()
                                : nativeSecondController ? input.p2Held() : p1Held;
                        up = (actorHeld & AbstractPlayableSprite.INPUT_UP) != 0;
                        down = (actorHeld & AbstractPlayableSprite.INPUT_DOWN) != 0;
                        left = (actorHeld & AbstractPlayableSprite.INPUT_LEFT) != 0;
                        right = (actorHeld & AbstractPlayableSprite.INPUT_RIGHT) != 0;
                        jump = (actorHeld & AbstractPlayableSprite.INPUT_JUMP) != 0;
                        rawJumpPress = ((actorInput != null ? actorInput.pressedMask()
                                : nativeSecondController ? input.p2Pressed() : input.p1Pressed())
                                & AbstractPlayableSprite.INPUT_JUMP) != 0;
                        // Player-controlled sprite, or the historical
						// updateWithoutInput path where CPU dispatch is intentionally skipped.
						boolean controlLocked = playable.isControlLocked();
						boolean forcedRight = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_RIGHT)
								|| playable.isForceInputRight();
						boolean forcedLeft = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_LEFT);
						boolean forcedUp = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_UP);
						boolean forcedDown = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_DOWN);
						boolean forcedJump = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_JUMP);
						boolean recordedLogicalJumpPress = false;
						if (context.useEffectiveRuntimeInput()) {
							effectiveRight = (!controlLocked && right) || forcedRight;
							effectiveLeft = ((!controlLocked && left) || forcedLeft) && !playable.isForceInputRight();
							effectiveUp = (!controlLocked && up) || forcedUp;
							effectiveDown = (!controlLocked && down) || forcedDown;
							effectiveJump = (!controlLocked && jump) || forcedJump;
							effectiveTest = !controlLocked && context.testButton();
							recordedLogicalJumpPress = !controlLocked
                                    && InputActionMasks.hasNativeAction(actorInput != null ? actorInput.actionPressedMask()
                                        : nativeSecondController ? input.p2ActionPressedMask() : input.p1ActionPressedMask());
						} else {
							effectiveRight = false;
							effectiveLeft = false;
							effectiveUp = false;
							effectiveDown = false;
							effectiveJump = false;
							effectiveTest = false;
						}

						// Store RAW input state for objects (like flippers) that need to query
						// button state even when control is locked. This matches ROM behavior
						// where obj_control locks movement but objects can still read button state.
						boolean logicalJumpPress = playable.isForcedJumpPress()
								|| recordedLogicalJumpPress;
						publishInputState(playable,
								up, down, left, right, jump, rawJumpPress,
								effectiveUp, effectiveDown, effectiveLeft, effectiveRight, effectiveJump,
								true, logicalJumpPress);
						if (recordedLogicalJumpPress) {
							playable.setForcedJumpPress(true);
						}
					}

					// Keep the filtered physical A button distinct from B/C, injected jumps and CPU input.
					if (playable.getMovementManager() instanceof PlayableSpriteMovement movement) {
						movement.dropDash.sample(playable, effectiveJump && nativeRoster == null
								&& scriptedActorInputs == null && playerOneInput.actionHeld(PlayerInputState.Action.A));
					}
					tickPlayablePhysics(playable, effectiveUp, effectiveDown, effectiveLeft,
							effectiveRight, effectiveJump, effectiveTest,
							context.speedUp(), context.slowDown(),
							levelManager, cadence);
					levelManager.updateZoneFeaturesAfterPlayablePhysics(playable);
					if (cpuControllerForDiagnostics != null) {
						cpuControllerForDiagnostics.recordDiagnosticPostPhysics();
					}
				} finally {
					runDeferredPostTickMutations(playable);
					activePlayableUpdate = null;
				}
			}
			if (context.sweepTemporarySidekicks()) {
				sweepFlyoffDespawnedTemporarySidekicks();
			}
		} finally {
			endPlayableFrame();
		}
	}

	private PlayerInputState effectivePlayerOneForUpdate(InputHandler handler) {
		PlayerInputState raw = handler.logical().player1();
		GameplayInputFilter currentFilter = GameplayInputFilterAccess.currentSessionFilter();
		PlayerInputState effective = handler == publishedInputHandler && raw == publishedRawPlayerOne
				&& currentFilter == publishedGameplayInputFilter
				&& publishedEffectivePlayerOne != null
				? publishedEffectivePlayerOne
				: filterPlayerOne(raw, currentFilter);
		clearPublishedPlayerOne();
		return effective;
	}

	private PlayerInputState filterPlayerOne(PlayerInputState raw, GameplayInputFilter filter) {
		return Objects.requireNonNull(filter.filter(physicalControllerSample(raw)),
				"gameplay input filter result");
	}

	private PlayerInputState physicalControllerSample(PlayerInputState input) {
		if (scriptedActorInputs != null || !LevelControllerPoll.isPrimed(getLevelManager())) return input;
		return PlayerInputState.of(input.heldMask(), 0, input.actionHeldMask(), 0,
				input.startHeld(), input.startPressed());
	}

	private void clearPublishedPlayerOne() {
		clearPreparedMotionInput();
		publishedInputHandler = null;
		publishedRawPlayerOne = null;
		publishedEffectivePlayerOne = null;
		publishedGameplayInputFilter = null;
	}

	private void initializeInitialAssemblyPlayableSlot(AbstractPlayableSprite playable) {
		// A custom-physics playable is a dedicated player object, not
		// Obj_Sonic/Tails/Knuckles: the Slot stage's Obj_Sonic_RotatingSlotBonus
		// spawn routine loc_4B9CE (sonic3k.asm:98756-98788) never reaches
		// Sonic_Init. The Slot stage already initializes its own animation
		// state during that pass.
		if (playable instanceof CustomPlayablePhysics) {
			return;
		}
		if (!playable.isCpuControlled()) {
			// Sonic_Init temporarily applies the Player_2 spawn offset, calls
			// Reset_Player_Position_Array, then restores Player_1
			// (sonic3k.asm:21967-21977,22202-22229).
			short originalX = playable.getCentreX();
			short originalY = playable.getCentreY();
			playable.setCentreXPreserveSubpixel((short) (originalX - 0x20));
			playable.setCentreYPreserveSubpixel((short) (originalY + 4));
			playable.resetPositionAndStatTableHistory();
			playable.setCentreXPreserveSubpixel(originalX);
			playable.setCentreYPreserveSubpixel(originalY);
			playable.setObjectRoutineOverride(null);
			playable.getDrowningController().reset();
			playable.setFlipSpeed(4);
			// Knuckles_Init (sonic3k.asm:30389-30426) leaves the previous
			// animation byte written by SpawnLevelMainSprites intact.
			playable.getAnimationManager().initializePreviousAnimationIdIfUnset();
			return;
		}

		// Player_2 is the first CPU slot after Player_1. Tails_Init resets the
		// CPU globals and returns before the normal delayed-follow CPU routine.
		// SpawnLevelMainSprites has already placed the assembled team
		// before this slot executes (sonic3k.asm:26141-26196).
		if (sidekicks.isEmpty() || sidekicks.getFirst() != playable) {
			return;
		}
		AbstractPlayableSprite leader = getMainPlayable();
		SidekickCpuController cpu = playable.getCpuController();
		if (leader == null || cpu == null) {
			return;
		}
		boolean controlLocked = playable.isControlLocked();
		boolean objectControlled = playable.isObjectControlled();
		boolean objectControlAllowsCpu = playable.isObjectControlAllowsCpu();
		boolean objectControlSuppressesMovement = playable.isObjectControlSuppressesMovement();
		cpu.resetForInitialProcessSpritesSlot();
		playable.setObjectControlled(objectControlled);
		playable.setObjectControlAllowsCpu(objectControlAllowsCpu);
		playable.setObjectControlSuppressesMovement(objectControlSuppressesMovement);
		playable.setControlLocked(controlLocked);
		// SpawnLevelMainSprites owns Player_2 placement before Process_Sprites.
		// Tails_Init (sonic3k.asm:26141-26200) writes no position or velocity.
		// Repeating the spawn offset here overwrites a later object owner such
		// as sub_90A4C (sonic3k.asm:197928-197936), which locks both shrine players.
		playable.setObjectRoutineOverride(null);
		playable.getDrowningController().reset();
		playable.setFlipSpeed(4);
		playable.getAnimationManager().publishPreviousAnimationId(0);
		cpu.suppressInitialLevelEventPresentationIfNeeded();
	}

	private void publishInitialAssemblyInput(
			AbstractPlayableSprite playable,
			InitialPlayableInput input) {
		var roster = nativeCompetitionRoster();
		boolean secondController = playable.isCpuControlled() || roster != null && roster.slotOf(playable) == 1;
		// Uncounted co-op assembly never consumes or copies a live controller edge.
		int held = coop != null ? 0 : secondController ? input.p2Held() : input.p1Held();
		boolean rawUp = (held & AbstractPlayableSprite.INPUT_UP) != 0;
		boolean rawDown = (held & AbstractPlayableSprite.INPUT_DOWN) != 0;
		boolean rawLeft = (held & AbstractPlayableSprite.INPUT_LEFT) != 0;
		boolean rawRight = (held & AbstractPlayableSprite.INPUT_RIGHT) != 0;
		boolean rawJump = (held & AbstractPlayableSprite.INPUT_JUMP) != 0;
		boolean rawJumpPress = coop == null && ((secondController ? input.p2Pressed() : input.p1Pressed())
				& AbstractPlayableSprite.INPUT_JUMP) != 0;
		boolean controlLocked = playable.isControlLocked();
		boolean forcedRight = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_RIGHT)
				|| playable.isForceInputRight();
		boolean forcedLeft = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_LEFT);
		boolean forcedUp = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_UP);
		boolean forcedDown = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_DOWN);
		boolean forcedJump = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_JUMP);
		boolean effectiveRight = (!controlLocked && rawRight) || forcedRight;
		boolean effectiveLeft = ((!controlLocked && rawLeft) || forcedLeft) && !forcedRight;
		boolean effectiveUp = (!controlLocked && rawUp) || forcedUp;
		boolean effectiveDown = (!controlLocked && rawDown) || forcedDown;
		boolean effectiveJump = (!controlLocked && rawJump) || forcedJump;
		publishInputState(playable,
				rawUp, rawDown, rawLeft, rawRight, rawJump, rawJumpPress,
				effectiveUp, effectiveDown, effectiveLeft, effectiveRight, effectiveJump,
				false, false);
	}

	private int currentObjectDispatchOrdinal() {
		LevelManager manager = getLevelManager();
		ObjectManager objects = manager != null ? manager.getObjectManager() : null;
		return objects != null ? objects.getFrameCounter() : 0;
	}

	/**
	 * Post-dynamic-object fixed-slot playable pass, in ROM SST order.
	 *
	 * <p>ROM places Tails' tails (Obj05) and the skid/spindash dust in the
	 * fixed-in-level object RAM that begins AFTER the dynamic object RAM:
	 * S2 {@code LevelOnly_Object_RAM: Tails_Tails} follows {@code Object_RAM_End}
	 * / {@code Dynamic_Object_RAM_End} (docs/s2disasm/s2.constants.asm:1144-1152),
	 * and S3K {@code Level_object_RAM: Tails_tails} then {@code Dust} follow
	 * {@code Dynamic_object_RAM_end} (docs/skdisasm/sonic3k.constants.asm:314-324).
	 * Both therefore execute after every dynamic level object, and Tails' tails
	 * executes before the dust.
	 */
	public void advancePlayableFixedSlotsAfterObjectExecution() {
		// These slots are the tail of the SAME ROM object walk that just ran, so
		// they execute only if that walk reached them. A routine that rewrites
		// the loop counter can end the walk inside the dynamic window, and then
		// the ROM never dispatches Tails' tails or the fixed dust at all that
		// frame -- see ObjectManager#objectLoopReachedFixedInLevelSlots.
		if (!objectLoopReachedFixedInLevelSlots()) {
			return;
		}
		advanceTailsTailsAfterObjectExecution();
		advanceFixedSkidDustAfterObjectExecution();
	}

	private boolean objectLoopReachedFixedInLevelSlots() {
		LevelManager levelManager = getLevelManager();
		ObjectManager objects = levelManager != null ? levelManager.getObjectManager() : null;
		return objects == null || objects.objectLoopReachedFixedInLevelSlots();
	}

	/**
	 * ROM Obj05_Main: reads {@code anim(a2)} from its parent at ITS OWN (late)
	 * execution point (docs/s2disasm/s2.asm:41735), then unconditionally runs
	 * {@code Tails_Animate_Part2} and {@code LoadTailsTailsDynPLC}
	 * (docs/s2disasm/s2.asm:41756-41763). S3K's Obj_Tails_Tail_Main is the same
	 * shape (docs/skdisasm/sonic3k.asm:30095-30111). Running this inside the
	 * sidekick's own animation pass read the parent anim one dispatch too early
	 * and minted DPLC edges the ROM never queues.
	 */
	public void advanceTailsTailsAfterObjectExecution() {
		AbstractPlayableSprite main = getMainPlayable();
		if (main != null && main.getTailsTailsController() != null && !NativeDustDisplayInternalAccess.owns(main)) {
			main.getTailsTailsController().update();
		}
		for (AbstractPlayableSprite sidekick : getRegisteredSidekicks()) {
			if (sidekick != null && sidekick.getTailsTailsController() != null && !NativeDustDisplayInternalAccess.owns(sidekick)) {
				sidekick.getTailsTailsController().update();
			}
		}
	}
	public void advanceFixedSkidDustAfterObjectExecution() {
		Collection<Sprite> sprites = getAllSprites();
		List<AbstractPlayableSprite> playables = buildPlayableUpdateOrderInto(
				sprites, sidekicks, isCpuSidekickSuppressed(),
				playableOrderScratch, playableScheduledScratch, playableAvailableScratch);
		for (AbstractPlayableSprite playable : playables) {
            // Native capability-owned controllers run at their actual reserved SSTs,
            // inside the admitted object walk, not a second broad tail callback.
            if (NativeDustDisplayInternalAccess.owns(playable)) continue;
			if (!(playable.getMovementManager() instanceof PlayableSpriteMovement movement)) {
				continue;
			}
			movement.advanceFixedSkidDustWhileStopAnimPersists(frameCounter);
		}
	}

	public void processInitialTailsFixedSlot() {
		// S3K's Level_object_RAM slot 97 is Tails_tails. In a solo Tails
		// session its parent is the main playable; in a Sonic-and-Tails session
		// it is the Tails sidekick. Select the parent that owns Obj05 rather than
		// assuming that the slot always belongs to player two.
		AbstractPlayableSprite owner = getMainPlayable();
		if (owner == null || owner.getTailsTailsController() == null) {
			List<AbstractPlayableSprite> registeredSidekicks = getRegisteredSidekicks();
			owner = registeredSidekicks.isEmpty() ? null : registeredSidekicks.getFirst();
		}
		if (owner != null && owner.getTailsTailsController() != null) {
			owner.getTailsTailsController().update();
		}
	}

	public void processInitialDustFixedSlot(int playerIndex) {
		AbstractPlayableSprite owner;
		if (playerIndex == 0) {
			owner = getMainPlayable();
		} else if (playerIndex == 1) {
			List<AbstractPlayableSprite> registeredSidekicks = getRegisteredSidekicks();
			owner = registeredSidekicks.isEmpty() ? null : registeredSidekicks.getFirst();
		} else {
			throw new IllegalArgumentException("fixed dust slot player index must be 0 or 1");
		}
		if (owner == null || owner.getSpindashDustController() == null
				|| owner.getSpindashDustController().fixedSlotIndex() < 0) {
			return;
		}
		owner.getSpindashDustController().update();
		if (owner.getMovementManager() instanceof PlayableSpriteMovement movement) {
			movement.advanceFixedSkidDustWhileStopAnimPersists(frameCounter);
		}
	}

	/**
	 * Advances the native playable-slot prefix exposed by an interrupted
	 * {@code Process_Sprites} pass.
	 *
	 * <p>{@code Sonic_RecordPos} runs in the main player's slot before
	 * {@code Animate_*}; a replay row that proves this prefix ran must advance
	 * both the leader history ring and playable animations without running
	 * later dynamic-object slots.
	 */
	public void advancePlayableSlotPrefix() {
		AbstractPlayableSprite leader = getMainPlayable();
		if (leader != null) {
			leader.recordFollowerHistoryForTick();
			leader.clearFollowerHistoryRecordedFlag();
		}
		int animationFrame = getFrameCounter();
		for (Sprite candidate : getAllSprites()) {
			if (candidate instanceof AbstractPlayableSprite playable) {
				playable.getAnimationManager().update(animationFrame);
			}
		}
	}

	/**
	 * Removes throwaway carry-in sidekicks (e.g. the CNZ1 solo-Sonic Tails)
	 * once their CPU controller has flown off-screen and flagged itself for
	 * despawn (ROM {@code loc_140AC}, sonic3k.asm:27003-27009). Run after the
	 * playable update loop so the roster is mutated outside iteration; the
	 * controller only sets the flag and never reaches back into global services
	 * to mutate the roster.
	 */
	private void sweepFlyoffDespawnedTemporarySidekicks() {
		if (temporarySidekicks.isEmpty()) {
			return;
		}
		for (AbstractPlayableSprite sidekick : new ArrayList<>(temporarySidekicks)) {
			SidekickCpuController controller = sidekick.getCpuController();
			if (controller != null && controller.isTransientFlyoffDespawned()) {
				removeTemporarySidekick(sidekick);
			}
		}
	}

	public void updateWithoutInput() {
		clearPublishedPlayerOne();
		if (mutatorPolicySource != null) mutatorPolicySource.beforeForwardTick();
		if (motionMutators != null) motionMutators.admitInput(PlayerInputState.neutral(), true);
		frameCounter++;
		processPlayableSlots(PlayableDispatchContext.ordinaryWithoutInput(
				ProcessSpritesEpoch.ordinary(
						frameCounter,
						currentObjectDispatchOrdinal())));
	}

	/**
	 * Runs only the freshly created main playable through the native object
	 * dispatch that precedes the first counted gameplay frame.
	 *
	 * <p>The player slot has just been cleared in the ROM, so status starts on
	 * the ground with angle zero even when no floor exists at the spawn point.
	 * The normal movement code discovers that condition during this pass (for
	 * example S1 SBZ3 at {@code y_pos=0}), while the normal animation code
	 * publishes the corresponding Wait mapping. The gameplay frame counter is
	 * restored because this pass occurs before the ROM clears/starts its level
	 * counter.
	 */
	public void warmUpFreshMainPlayableOnly(int frames,
			LevelManager levelManager,
			AbstractPlayableSprite mainPlayable) {
		if (frames <= 0 || levelManager == null || mainPlayable == null) {
			return;
		}
		int savedFrameCounter = frameCounter;
		try {
			mainPlayable.setAir(false);
			mainPlayable.setAngle((byte) 0);
			mainPlayable.setGroundMode(GroundMode.GROUND);
			mainPlayable.setOnObject(false);
			mainPlayable.setPushing(false);
			// The ROM cleared both anim and prev_anim with the object slot.
			// Reused engine sprite instances must likewise force the first
			// native animation dispatch to initialize its script even when the
			// prior level happened to end on the same animation id.
			mainPlayable.forceAnimationRestart();
			for (int i = 0; i < frames; i++) {
				frameCounter++;
				List<AbstractPlayableSprite> mainOnly = List.of(mainPlayable);
				beginPlayableFrame(mainOnly);
				try {
					activePlayableUpdate = mainPlayable;
					mainPlayable.applyQueuedControlStateForFrameStart();
					publishInputState(mainPlayable,
							false, false, false, false, false, false,
							false, false, false, false, false,
							false, false);
					tickPlayablePhysics(mainPlayable,
							false, false, false, false, false, false, false, false,
							levelManager, frameCounter);
					levelManager.updateZoneFeaturesAfterPlayablePhysics(mainPlayable);
				} finally {
					runDeferredPostTickMutations(mainPlayable);
					activePlayableUpdate = null;
					endPlayableFrame();
				}
			}
		} finally {
			frameCounter = savedFrameCounter;
		}
	}

	/**
	 * Runs the CPU-controlled sidekicks through the short object prelude that
	 * happens while the ROM title card still holds the main player. The main
	 * player and BK2 cursor are intentionally untouched; callers restore
	 * {@link #frameCounter} afterwards because ROM's Level_frame_counter has not
	 * started advancing during this prelude.
	 *
	 * <p>ROM runs Obj01_Control before Obj02_Control inside the title-card
	 * RunObjects loop, so Sonic_RecordPos overwrites the next Pos_table slot
	 * with Sonic's current centre before Tails_CPU_Normal reads its delayed
	 * lookup target. Mirror that ordering by ticking the leader's follower
	 * history once per prelude frame.
	 */
	public void warmUpCpuSidekicksOnly(int frames, LevelManager levelManager) {
		warmUpCpuSidekicksOnly(frames, levelManager, null);
	}

	public void warmUpCpuSidekicksOnly(int frames,
			LevelManager levelManager,
			AbstractPlayableSprite leaderFallback) {
		if (frames <= 0 || levelManager == null) {
			return;
		}
		int savedFrameCounter = frameCounter;
		try {
			for (int i = 0; i < frames; i++) {
				frameCounter++;
				List<AbstractPlayableSprite> activeSidekicks = new ArrayList<>(getSidekicks());
				// ROM Obj01_Control calls Sonic_RecordPos before Obj02_Control
				// runs. Match that ordering so Tails_CPU_Normal's 16-frame
				// delayed lookup sees the freshly written Pos_table entry.
				AbstractPlayableSprite leaderToRecord = null;
				for (AbstractPlayableSprite playable : activeSidekicks) {
					var cpuController = playable.getCpuController();
					if (cpuController != null) {
						leaderToRecord = cpuController.getLeader();
						break;
					}
				}
				if (leaderToRecord == null) {
					leaderToRecord = leaderFallback;
				}
				if (leaderToRecord == null) {
					for (Sprite sprite : getAllSprites()) {
						if (sprite instanceof AbstractPlayableSprite playable
								&& !playable.isCpuControlled()) {
							leaderToRecord = playable;
							break;
						}
					}
				}
				if (leaderToRecord != null) {
					// The prelude does NOT run the leader's full tick (no
					// endOfTick() to clear the per-tick gate), so reset the
					// gate manually after writing so the next prelude frame
					// can record again.
					leaderToRecord.recordFollowerHistoryForTick();
					leaderToRecord.clearFollowerHistoryRecordedFlag();
				}
				beginPlayableFrame(activeSidekicks);
				try {
					for (AbstractPlayableSprite playable : activeSidekicks) {
						if (playable.getCpuController() == null) {
							continue;
						}
						activePlayableUpdate = playable;
						try {
                            playable.applyQueuedControlStateForFrameStart();
                            if (com.openggf.sprites.playable.PlayableSpriteInternalAccess.hasPrimaryDrowningRoutine(playable)) {
                                tickPlayablePhysics(playable, false, false, false, false, false, false,
                                        false, false, levelManager, frameCounter);
                                continue;
                            }
                            var cpuController = playable.getCpuController();
							cpuController.update(frameCounter);

							boolean aiUp = cpuController.getInputUp();
							boolean aiDown = cpuController.getInputDown();
							boolean aiLeft = cpuController.getInputLeft();
							boolean aiRight = cpuController.getInputRight();
							boolean aiJump = cpuController.getInputJump();
							boolean aiJumpPress = cpuController.getInputJumpPress();
							boolean forcedRight = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_RIGHT)
									|| playable.isForceInputRight();
							boolean forcedLeft = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_LEFT);
							boolean forcedUp = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_UP);
							boolean forcedDown = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_DOWN);
							boolean forcedJump = playable.isForcedInputActive(AbstractPlayableSprite.INPUT_JUMP);
							boolean effectiveRight = aiRight || forcedRight;
							boolean effectiveLeft = (aiLeft || forcedLeft) && !forcedRight;
							boolean effectiveUp = aiUp || forcedUp;
							boolean effectiveDown = aiDown || forcedDown;
							boolean effectiveJump = aiJump || forcedJump;

							publishInputState(playable,
									aiUp, aiDown, aiLeft, aiRight, aiJump, aiJumpPress,
									effectiveUp, effectiveDown, effectiveLeft, effectiveRight, effectiveJump,
									true, aiJumpPress);
							if (cpuController.isApproaching()
									&& !cpuController.getRespawnStrategy().requiresPhysics()) {
								playable.getAnimationManager().update(frameCounter);
								tickDisplayPhaseTimers(playable);
								playable.tickStatus();
								playable.endOfTick();
								continue;
							}
							if (cpuController.getInputJumpPress()) {
								playable.setForcedJumpPress(true);
							}
							tickPlayablePhysics(playable, effectiveUp, effectiveDown,
									effectiveLeft, effectiveRight, effectiveJump, false,
									false, false, levelManager, frameCounter);
							levelManager.updateZoneFeaturesAfterPlayablePhysics(playable);
						} finally {
							runDeferredPostTickMutations(playable);
							activePlayableUpdate = null;
						}
					}
				} finally {
					endPlayableFrame();
				}
			}
		} finally {
			frameCounter = savedFrameCounter;
		}
	}

	/**
	 * Defers a cross-playable mutation until the target sprite has finished its
	 * current physics slot in this frame.
	 * <p>
	 * ROM touch handlers can mutate another character's status during the current
	 * player's ReactToItem slot. When the target player's slot still lies ahead in
	 * the engine's update order, applying that mutation immediately would let the
	 * later player tick consume it one frame too early.
	 */
	public void deferCrossPlayableMutationUntilPostTick(AbstractPlayableSprite target, Runnable mutation) {
		if (target == null || mutation == null) {
			return;
		}
		if (!playableFrameActive) {
			mutation.run();
			return;
		}
		Integer targetOrder = playableUpdateOrder.get(target);
		Integer activeOrder = activePlayableUpdate != null ? playableUpdateOrder.get(activePlayableUpdate) : null;
		if (targetOrder == null || activeOrder == null || targetOrder <= activeOrder) {
			mutation.run();
			return;
		}
		deferredPostTickMutations.computeIfAbsent(target, ignored -> new ArrayList<>()).add(mutation);
	}

	private void beginPlayableFrame(List<AbstractPlayableSprite> playables) {
		beginPlayableFrame(playables, true);
	}

	private void beginPlayableFrame(List<AbstractPlayableSprite> playables, boolean firstSlot) {
		// The prior BuildSprites admission expires before any new playable pass,
		// including uncounted title passes on the next level's zero epoch.
		if (firstSlot) nativeDisplayAdmissions.clear();
		playableFrameActive = true;
		playableUpdateOrder.clear();
		deferredPostTickMutations.clear();
		activePlayableUpdate = null;
		for (int i = 0; i < playables.size(); i++) {
			AbstractPlayableSprite playable = playables.get(i);
			playableUpdateOrder.put(playable, i);
			// Snapshot Status_OnObj before any player tick runs so cross-playable
			// reads (e.g. Tails_CPU_Control follow-steering, sonic3k.asm:26728-26740,
			// s2.asm:38933+) see the leader's bit as it stood mid-frame, before
			// Sonic_Jump-driven engine clears (PlayableSpriteMovement.doJump and
			// the air-unseat path in ObjectManager.processInlineObjectForPlayer)
			// have run. ROM only clears Status_OnObj later in solid-object
			// processing (sub_1FF1E sonic3k.asm:44346-44359, loc_1FFC4
			// sonic3k.asm:44409-44421).
			playable.captureOnObjectAtFrameStart();
		}
	}

	private void endPlayableFrame() {
		playableFrameActive = false;
		playableUpdateOrder.clear();
		deferredPostTickMutations.clear();
		activePlayableUpdate = null;
	}

	private void runDeferredPostTickMutations(AbstractPlayableSprite playable) {
		List<Runnable> deferred = deferredPostTickMutations.remove(playable);
		if (deferred == null) {
			return;
		}
		for (Runnable mutation : deferred) {
			mutation.run();
		}
	}

    private PlayerInputState actorInput(AbstractPlayableSprite playable, PlayableDispatchContext context) {
        if (scriptedActorInputs != null) {
            var pad = scriptedActorInputs.get(playable.getCode());
            if (pad == null) throw new IllegalArgumentException("Missing scripted controller: " + playable.getCode());
            return pad;
        }
        int slot = coop == null ? -1 : coop.slotOf(playable);
        if (slot < 0) return null;
        return context.runCpuControllers() && context.useEffectiveRuntimeInput()
                ? coop.input(slot) : PlayerInputState.neutral();
    }

    /** Physical Ctrl_* is current even when a primary routine bypasses logical publication/CPU control. */
    private void refreshPhysicalControllerBeforePrimaryDispatch(AbstractPlayableSprite playable,
            InitialPlayableInput input, com.openggf.game.competition.NativeCompetitionRoster roster,
            boolean primaryDrowning, PlayerInputState actor) {
        boolean firstCpuSidekick = playable.isCpuControlled()
                && !sidekicks.isEmpty() && sidekicks.getFirst() == playable;
        boolean secondController = (roster != null && roster.slotOf(playable) == 1) || firstCpuSidekick;
        int held;
        int pressed;
        if (actor != null) {
            held = actor.heldMask();
            pressed = actor.pressedMask();
        } else if (secondController) {
            held = input.p2Held();
            pressed = input.p2Pressed();
        } else if (!playable.isCpuControlled()) {
            held = input.p1Held();
            pressed = input.p1Pressed();
        } else {
            // Extra CPU actors have no physical port unless the frame supplies
            // their independent scripted controller. Never inherit P1 or P2.
            held = pressed = 0;
        }
        if (playable.isCpuControlled() && playable.getCpuController() != null)
            playable.getCpuController().setController2Input(held, pressed);
        if (primaryDrowning) {
            // Normal publication still owns its combined held/forced edge state.
            // Only the bypassed primary routine needs this separate raw refresh.
            com.openggf.sprites.playable.PlayableSpriteInternalAccess.refreshRawControllerSample(
                    playable, held, pressed);
        }
    }

	private void publishInputState(AbstractPlayableSprite playable,
			boolean rawUp, boolean rawDown, boolean rawLeft, boolean rawRight,
			boolean rawJump, boolean rawJumpPress,
			boolean logicalUp, boolean logicalDown, boolean logicalLeft, boolean logicalRight, boolean logicalJump,
			boolean explicitLogicalJumpPress, boolean logicalJumpPress) {
		// Scripted/demo input is ROM Ctrl_*_logical data, not a side channel.
		// Merge it before publishing the frame's logical word so a late object
		// write survives the next hardware-input sampling pass.
		logicalUp |= playable.isForcedInputActive(AbstractPlayableSprite.INPUT_UP);
		logicalDown |= playable.isForcedInputActive(AbstractPlayableSprite.INPUT_DOWN);
		logicalLeft |= playable.isForcedInputActive(AbstractPlayableSprite.INPUT_LEFT);
		logicalRight |= playable.isForcedInputActive(AbstractPlayableSprite.INPUT_RIGHT);
		logicalJump |= playable.isForcedInputActive(AbstractPlayableSprite.INPUT_JUMP);
		// The forced word's pressed byte, not its held byte, is the logical press:
		// loc_76404 (sonic3k.asm:157316-157317) holds C with no press every frame.
		boolean forcedJumpPress = creditsDemoPress != null && creditsDemoPress.player() == playable
                ? creditsDemoPress.jumpPress()
                : (PlayableSpriteInternalAccess.forcedPressedMask(playable) & AbstractPlayableSprite.INPUT_JUMP) != 0;
		logicalJumpPress |= forcedJumpPress;
		playable.setJumpInputPressed(
				rawJump || playable.isForcedInputActive(AbstractPlayableSprite.INPUT_JUMP),
				rawJumpPress || forcedJumpPress);
		playable.setDirectionalInputPressed(rawUp, rawDown, rawLeft, rawRight);
		if (explicitLogicalJumpPress) {
			playable.setLogicalInputState(logicalUp, logicalDown, logicalLeft, logicalRight, logicalJump,
					logicalJumpPress);
		} else {
			playable.setLogicalInputState(logicalUp, logicalDown, logicalLeft, logicalRight, logicalJump);
		}
	}

	private final java.util.Map<AbstractPlayableSprite, Boolean> nativeDisplayAdmissions = new java.util.IdentityHashMap<>();

	boolean nativeDisplayAdmission(AbstractPlayableSprite player) {
		return nativeDisplayAdmissions.getOrDefault(player, player.shouldRefreshRenderFlagThisFrame());
	}

	public void refreshPlayableRenderFlags(Camera camera) {
		if (camera == null) {
			return;
		}
		nativeDisplayAdmissions.clear();
		for (Sprite sprite : getAllSprites()) {
			if (sprite instanceof AbstractPlayableSprite playable) {
				boolean refresh = playable.shouldRefreshRenderFlagThisFrame();
				nativeDisplayAdmissions.put(playable, refresh);
				// The hurt routine's unconditional DisplaySprite owns only the
				// current BuildSprites pass.
				playable.clearHurtRoutineOwnedDisplayLatch();
				if (!refresh) {
					continue;
				}
				playable.setRenderFlagOnScreen(camera.isVisibleForRenderFlag(playable));
			}
		}
	}

	static boolean isDebugSpeedUpModifierDown(InputHandler handler) {
		return handler.isKeyDown(GLFW_KEY_LEFT_SHIFT) || handler.isKeyDown(GLFW_KEY_RIGHT_SHIFT);
	}

	static boolean isDebugSlowDownModifierDown(InputHandler handler) {
		return handler.isKeyDown(GLFW_KEY_LEFT_CONTROL) || handler.isKeyDown(GLFW_KEY_RIGHT_CONTROL);
	}

	private void drawSprite(Sprite sprite) {
		if (coop != null && sprite instanceof AbstractPlayableSprite actor
				&& com.openggf.game.coop.CoopStreak.drawBody(coop, actor)) return;
		if (sprite instanceof AbstractPlayableSprite playable && LevelDebugPlacement.drawPreview(playable)) {
			return;
		}
		if (playableDrawHook != null && sprite instanceof AbstractPlayableSprite playable) {
			playableDrawHook.accept(playable, sprite::draw);
			return;
		}
		sprite.draw();
	}

	public void draw() {
		boolean wrapEnabled = enableVerticalWrapIfNeeded();
		try {
			Collection<Sprite> sprites = getAllSprites();
			for (Sprite sprite : sprites) {
				if (isSuppressedSidekickSprite(sprite)) {
					continue;
				}
				drawSprite(sprite);
			}
		} finally {
			if (wrapEnabled) disableVerticalWrap();
		}
	}

	public void drawLowPriority() {
		boolean wrapEnabled = enableVerticalWrapIfNeeded();
		try {
			bucketSprites();
			for (int bucket = RenderPriority.MAX; bucket >= RenderPriority.MIN; bucket--) {
				int idx = bucket - RenderPriority.MIN;
				for (Sprite sprite : lowPriorityBuckets[idx]) {
					drawSprite(sprite);
				}
			}
		} finally {
			if (wrapEnabled) disableVerticalWrap();
		}
	}

	public void drawHighPriority() {
		boolean wrapEnabled = enableVerticalWrapIfNeeded();
		try {
			for (int bucket = RenderPriority.MAX; bucket >= RenderPriority.MIN; bucket--) {
				int idx = bucket - RenderPriority.MIN;
				for (Sprite sprite : highPriorityBuckets[idx]) {
					drawSprite(sprite);
				}
				if (bucket == RenderPriority.MIN) {
					for (Sprite sprite : nonPlayableSprites) {
						drawSprite(sprite);
					}
				}
			}
		} finally {
			if (wrapEnabled) disableVerticalWrap();
		}
	}

	public void drawPriorityBucket(int bucket, boolean highPriority) {
		boolean wrapEnabled = enableVerticalWrapIfNeeded();
		try {
			bucketSprites(); // Ensure sprites are bucketed
			int targetBucket = RenderPriority.clamp(bucket);
			int idx = targetBucket - RenderPriority.MIN;

			List<Sprite>[] buckets = highPriority ? highPriorityBuckets : lowPriorityBuckets;
			for (Sprite sprite : buckets[idx]) {
				drawSprite(sprite);
			}

			// Non-playable sprites are only drawn once at the minimum high-priority bucket
			if (highPriority && targetBucket == RenderPriority.MIN) {
				for (Sprite sprite : nonPlayableSprites) {
					drawSprite(sprite);
				}
			}
		} finally {
			if (wrapEnabled) disableVerticalWrap();
		}
	}

	/**
	 * Draw all sprites in a single unified bucket, regardless of their isHighPriority flag.
	 * Calls the provided callback before drawing each sprite with its high priority status.
	 *
	 * This supports ROM-accurate sprite-to-sprite ordering where bucket number determines
	 * draw order independently of the sprite-to-tile priority (isHighPriority flag).
	 *
	 * @param bucket   The priority bucket to draw (0-7)
	 * @param callback Called before each sprite draw with (sprite, isHighPriority)
	 */
	public void drawUnifiedBucket(int bucket, SpriteDrawCallback callback) {
		boolean wrapEnabled = enableVerticalWrapIfNeeded();
		try {
			bucketSprites(); // Ensure sprites are bucketed
			int targetBucket = RenderPriority.clamp(bucket);
			int idx = targetBucket - RenderPriority.MIN;

			// Terrain priority does not change sprite-to-sprite ordering.
			for (AbstractPlayableSprite sprite : unifiedBuckets[idx]) {
				if (callback != null) callback.beforeDraw(sprite, sprite.isHighPriority());
				drawSprite(sprite);
			}

			// Non-playable sprites are drawn at the minimum bucket
			if (targetBucket == RenderPriority.MIN) {
				for (Sprite sprite : nonPlayableSprites) {
					// Non-playable sprites default to low priority for tile layering
					if (callback != null) {
						callback.beforeDraw(sprite, false);
					}
					drawSprite(sprite);
				}
			}
		} finally {
			if (wrapEnabled) disableVerticalWrap();
		}
	}

	/**
	 * Callback interface for unified sprite drawing.
	 * Called before each sprite is drawn to allow setting up shader uniforms.
	 */
	@com.openggf.game.ModApi
	public interface SpriteDrawCallback {
		/**
		 * Called before drawing a sprite.
		 *
		 * @param sprite       The sprite about to be drawn
		 * @param highPriority True if sprite should appear above high-priority tiles
		 */
		void beforeDraw(Sprite sprite, boolean highPriority);
	}

	/** Resolves live suppression/priority inputs and prepares all buckets for one render pass. */
	public void prepareRenderBucketsForPass() {
		refreshRenderBucketsIfChanged();
		bucketSprites(resolveCpuSidekickSuppressed());
	}

	/**
	 * Draw all sprites in a single unified bucket with per-instance priority.
	 * Priority is now handled per-instance in the shader, so no batch flushing
	 * is needed when switching between low and high priority sprites.
	 *
	 * @param bucket The priority bucket to draw (0-7)
	 * @param gfx    The graphics manager to use for priority state
	 */
	public void drawUnifiedBucketWithPriority(int bucket, GraphicsManager gfx) {
		prepareRenderBucketsForPass();
		drawPreparedUnifiedBucketWithPriority(bucket, gfx, null);
	}

	/**
	 * Draws one bucket from the most recent {@link #prepareRenderBucketsForPass()} snapshot.
	 * Callers must prepare once immediately before their bucket loop and must not mutate
	 * sprite membership or priority until that loop completes.
	 */
	public void drawPreparedUnifiedBucketWithPriority(int bucket, GraphicsManager gfx,
			SpritePriorityLayerHook hook) {
		boolean wrapEnabled = enableVerticalWrapIfNeeded();
		try {
			int idx = RenderPriority.clamp(bucket) - RenderPriority.MIN;
			List<AbstractPlayableSprite> instances = unifiedBuckets[idx];
			boolean collectingSat = gfx.isSpriteSatCollectionActive();
			boolean lowHookDrawn = false;
			boolean highHookDrawn = false;
            // Remote ghosts have layers even when no local player anchors them.
            // Painter order places such layers behind this bucket's local actors.
            if (!collectingSat && hook != null) {
                if (lowPriorityBuckets[idx].isEmpty()) {
                    drawUnanchoredPriorityLayer(hook, bucket, false, gfx);
                    lowHookDrawn = true;
                }
                if (highPriorityBuckets[idx].isEmpty()) {
                    drawUnanchoredPriorityLayer(hook, bucket, true, gfx);
                    highHookDrawn = true;
                }
            }
			for (int i = 0; i < instances.size(); i++) {
				AbstractPlayableSprite sprite = instances.get(collectingSat ? instances.size() - 1 - i : i);
				boolean high = sprite.isHighPriority();
				gfx.flushPatternBatch();
				gfx.setCurrentSpriteHighPriority(high);
				gfx.beginPatternBatch();
				// Painter order: a layer's hook draws just behind its first player sprite.
				if (!collectingSat && hook != null && !(high ? highHookDrawn : lowHookDrawn)) {
					hook.beforePriorityLayer(bucket, high);
					if (high) highHookDrawn = true; else lowHookDrawn = true;
					gfx.setCurrentSpriteHighPriority(high);
					gfx.beginPatternBatch();
				}
				int submitted = -1;
				if (collectingSat) {
					submitted = satAccess(gfx).beginObject();
					satAccess.extraPartner(isBeyondNativeRoster(sprite));
				}
				try {
					if (SpriteMotionInternalAccess.collecting(gfx)
							&& sprite.getClass().getClassLoader() == SpriteManager.class.getClassLoader()) {
						SpriteMotionInternalAccess.withOwner(gfx,
								LevelMotionOwners.playerOwner(this, sprite), () -> drawSprite(sprite));
					} else drawSprite(sprite);
				} finally {
					if (collectingSat) satAccess.extraPartner(false);
				}
				if (collectingSat) satAccess.endObject(submitted);
				// SAT order is front to back (earlier entries win), so the same layering puts the
				// hook's entries straight after that layer's last player sprite.
				if (collectingSat && hook != null && !(high ? highHookDrawn : lowHookDrawn)
						&& lastOfLayer(instances, instances.size() - 1 - i, high)) {
					hook.beforePriorityLayer(bucket, high);
					if (high) highHookDrawn = true; else lowHookDrawn = true;
					gfx.flushPatternBatch();
					gfx.setCurrentSpriteHighPriority(high);
					gfx.beginPatternBatch();
				}
			}
            if (collectingSat && hook != null) {
                // Reverse painter order: missing layers follow every local actor.
                if (!highHookDrawn) drawUnanchoredPriorityLayer(hook, bucket, true, gfx);
                if (!lowHookDrawn) drawUnanchoredPriorityLayer(hook, bucket, false, gfx);
                gfx.flushPatternBatch();
                gfx.setCurrentSpriteHighPriority(false);
                gfx.beginPatternBatch();
            }
			if (bucket == RenderPriority.MIN && !nonPlayableSprites.isEmpty()) {
				gfx.flushPatternBatch();
				gfx.setCurrentSpriteHighPriority(false);
				gfx.beginPatternBatch();
				for (Sprite sprite : nonPlayableSprites) drawSprite(sprite);
			}
		} finally {
			if (wrapEnabled) disableVerticalWrap();
		}
	}

	private SpriteSatInternalAccess.Engine satAccess(GraphicsManager gfx) {
		if (satAccess == null || !satAccess.boundTo(gfx)) satAccess = SpriteSatInternalAccess.engine(gfx);
		return satAccess;
	}

	/**
	 * Whether this partner has no counterpart in the original game's object slots: any partner
	 * where the game had no sidekick, otherwise every partner after the first.
	 */
	private boolean isBeyondNativeRoster(AbstractPlayableSprite sprite) {
		int follower = sidekicks.indexOf(sprite);
		if (follower < 0) return false;
		LevelManager level = getLevelManager();
		var module = level == null ? null : level.getGameModule();
		return follower > 0 || module != null && !module.supportsSidekick();
	}

    private void drawUnanchoredPriorityLayer(SpritePriorityLayerHook hook, int bucket, boolean high,
            GraphicsManager graphics) {
        graphics.flushPatternBatch();
        graphics.setCurrentSpriteHighPriority(high);
        graphics.beginPatternBatch();
        hook.beforePriorityLayer(bucket, high);
        graphics.flushPatternBatch();
        graphics.setCurrentSpriteHighPriority(high);
        graphics.beginPatternBatch();
    }

	/** Whether no sprite before {@code index} in painter order shares its priority layer. */
	private static boolean lastOfLayer(List<AbstractPlayableSprite> instances, int index, boolean high) {
		for (int j = 0; j < index; j++) {
			if (instances.get(j).isHighPriority() == high) return false;
		}
		return true;
	}

	/**
	 * Enables vertical wrap Y adjustment on GraphicsManager when the camera
	 * has vertical wrapping active. Returns true if wrap was enabled (and
	 * caller must disable it after drawing).
	 */
	private boolean enableVerticalWrapIfNeeded() {
		Camera camera = GameServices.cameraOrNull();
		if (camera != null && camera.isVerticalWrapEnabled()) {
			GameServices.graphics().enableVerticalWrapAdjust(
					camera.getVerticalWrapRange(), camera.getY());
			return true;
		}
		return false;
	}

	private void disableVerticalWrap() {
		GameServices.graphics().disableVerticalWrapAdjust();
	}

	private boolean removeSprite(Sprite sprite) {
		if (sprite == null) {
			return false;
		}
		bucketsDirty = true;
		if (sprite instanceof AbstractPlayableSprite playable) {
			com.openggf.sprites.playable.PlayableSpriteInternalAccess.bindMutatorPolicies(playable, null);
			if (playable.getMovementManager() instanceof PlayableSpriteMovement movement) movement.motionMutators = null;
			if (temporarySidekicks.contains(playable) && temporarySidekickRecreators.containsKey(playable.getCode())) {
				removedRecreatableTemporaries.put(playable.getCode(), new RewindRetiredSidekick(playable,
						sidekickCharacterNames.get(playable), true, nativeScriptedArtSidekicks.contains(playable)));
			}
			sidekicks.remove(playable);
			sidekickCharacterNames.remove(playable);
			temporarySidekicks.remove(playable);
			nativeScriptedArtSidekicks.remove(playable);
		}
		return (sprites.remove(sprite.getCode()) != null);
	}

	private void bucketSprites() {
		bucketSprites(resolveCpuSidekickSuppressed());
	}

	private void bucketSprites(boolean currentSuppressed) {
		if (currentSuppressed != lastSidekickSuppressed) {
			bucketsDirty = true;
			lastSidekickSuppressed = currentSuppressed;
		}
		if (!bucketsDirty) {
			return;
		}
		bucketsDirty = false;

		for (int i = 0; i < BUCKET_COUNT; i++) {
			lowPriorityBuckets[i].clear();
			highPriorityBuckets[i].clear();
			unifiedBuckets[i].clear();
		}
		nonPlayableSprites.clear();

		// Two-pass bucketing: sidekicks first (drawn behind), then main player
		// (drawn on top). On the VDP, lower sprite indices have higher priority
		// and appear in front. Sonic occupies slot 0 and Tails slot 1, so Sonic
		// must be drawn last in painter's-algorithm order.
		Collection<Sprite> sprites = getAllSprites();
		if (coop != null) {
			for (AbstractPlayableSprite partner : coop.partners()) addPlayableToRenderBucket(partner);
		}
		if (!currentSuppressed) {
			for (AbstractPlayableSprite sidekick : sidekicks) {
				if (sprites.contains(sidekick)) {
					addPlayableToRenderBucket(sidekick);
				}
			}
		}
		for (Sprite sprite : sprites) {
			if (isSuppressedSidekickSprite(sprite, currentSuppressed)) {
				continue;
			}
			if (sprite instanceof AbstractPlayableSprite playable) {
				if (playable.isCpuControlled() || coop != null && coop.partners().contains(playable)) {
					continue; // already added in first pass
				}
				addPlayableToRenderBucket(playable);
			} else {
				nonPlayableSprites.add(sprite);
			}
		}

		captureRenderBucketSnapshot();
	}

	private void addPlayableToRenderBucket(AbstractPlayableSprite playable) {
		int bucket = RenderPriority.clamp(playable.getPriorityBucket());
		int idx = bucket - RenderPriority.MIN;
		unifiedBuckets[idx].add(playable);
		if (playable.isHighPriority()) {
			highPriorityBuckets[idx].add(playable);
		} else {
			lowPriorityBuckets[idx].add(playable);
		}
	}

	private LevelManager getLevelManager() {
		LevelManager runtimeLevelManager = GameServices.levelOrNull();
		if (runtimeLevelManager != null && levelManager != runtimeLevelManager) {
			levelManager = runtimeLevelManager;
		}
		return levelManager;
	}

	private List<AbstractPlayableSprite> coopPartners(boolean includeFollowers) {
		if (!includeFollowers || sidekicks.isEmpty()) return coop.partners();
		var all = new ArrayList<>(coop.partners());
		all.addAll(sidekicks);
		return List.copyOf(all);
	}

	private com.openggf.game.competition.NativeCompetitionRoster nativeCompetitionRoster() {
		var gameplay = com.openggf.game.session.SessionManager.getCurrentGameplayMode();
		return gameplay != null && gameplay.getSpriteManager() == this
				? com.openggf.game.competition.NativeCompetitionRoster.from(gameplay.getWorldSession()) : null;
	}

	private GameStateManager currentGameStateManager() {
		return GameServices.gameState();
	}

	/**
	 * Suppresses all player keyboard input (directional + jump + test).
	 * Forced input masks (demo playback) still apply.
	 */
	public void setInputSuppressed(boolean suppressed) {
		this.inputSuppressed = suppressed;
	}

	/** Suppresses live-only debug actions while recording or playing a movie. */
	void setLiveDebugInputSuppressed(boolean suppressed) {
		this.liveDebugInputSuppressed = suppressed;
	}

	boolean isLiveDebugInputSuppressed() {
		return liveDebugInputSuppressed;
	}

	/**
	 * Suppresses keyboard-driven gameplay input specifically for playback mode.
	 * This is separate from generic suppression used by title cards/credits.
	 */
	public void setPlaybackInputSuppressed(boolean suppressed) {
		this.playbackInputSuppressed = suppressed;
	}

	protected boolean resolveCpuSidekickSuppressed() {
		LevelManager lm = GameServices.levelOrNull();
		GameModule module = null;
		var session = com.openggf.game.session.SessionManager.getCurrentWorldSession();
		if (session != null) {
			module = session.getGameModule();
		}
		if (lm == null) {
			lm = getLevelManager();
		}
		if (lm == null) return false;
		if (module == null) {
			module = lm.getGameModule();
		}
		int currentZone = lm.getCurrentZone();
		if (module != null && module.isSidekickSuppressedForZone(currentZone)) return true;
		return false;
	}

	boolean isCpuSidekickSuppressed() {
		return resolveCpuSidekickSuppressed();
	}

	private boolean isSuppressedSidekickSprite(Sprite sprite) {
		return isSuppressedSidekickSprite(sprite, resolveCpuSidekickSuppressed());
	}

	private boolean isSuppressedSidekickSprite(Sprite sprite, boolean suppressed) {
		return suppressed
				&& sprite instanceof AbstractPlayableSprite playable
				&& playable.isCpuControlled();
	}

	public void refreshPowerUpObjectsAfterRewindRestore() {
		for (Sprite sprite : sprites.values()) {
			if (sprite instanceof AbstractPlayableSprite playable) {
				playable.refreshPowerUpObjectsAfterRewindRestore();
			}
		}
	}

	/**
	 * Relinks each player's carry-owner reference (MGZ top-platform style
	 * object-controlled carry) after a rewind restore. The reference itself is
	 * not captured in snapshots: the owning object's restored carry state is
	 * authoritative, so this pass points the player at the live restored owner
	 * (or clears a stale reference when no restored object owns the player).
	 */
	public void refreshCarrySolidContactOwnersAfterRewindRestore(ObjectManager objectManager) {
		if (objectManager == null) {
			return;
		}
		Collection<ObjectInstance> activeObjects = objectManager.getActiveObjects();
		for (Sprite sprite : sprites.values()) {
			if (!(sprite instanceof AbstractPlayableSprite playable)) {
				continue;
			}
			ObjectInstance owner = null;
			for (ObjectInstance object : activeObjects) {
				if (object instanceof com.openggf.level.objects.ObjectControlledSolidContactController controller
						&& com.openggf.level.objects.ObjectCallbackDispatch.call(objectManager, object,
								() -> controller.ownsCarriedPlayerForRewind(playable))) {
					owner = object;
					break;
				}
			}
			playable.setMgzTopPlatformCarrySolidContactObject(owner);
		}
	}

	public void refreshLatchedSolidObjectsAfterRewindRestore(ObjectManager objectManager) {
		if (objectManager == null) {
			return;
		}
		Collection<ObjectInstance> activeObjects = objectManager.getActiveObjects();
		for (Sprite sprite : sprites.values()) {
			if (sprite instanceof AbstractPlayableSprite playable) {
				int objectId = playable.getLatchedSolidObjectId() & 0xFF;
				// A placed-object ID is not an identity: event-created S3K solids
				// legitimately use zero. The captured binding distinguishes them
				// from a cleared contact whose ROM interact slot remains sticky.
				if (objectId == 0 && !playable.hasLatchedSolidObjectBinding()) {
					playable.setLatchedSolidObjectInstance(null);
					continue;
				}
				// Deleted owners are absent from the restored object set. Keep the
				// captured release provenance even if their SST slot has been reused.
				if (playable.isLatchedSolidObjectReleased()) {
					continue;
				}
				ObjectInstance current = playable.getLatchedSolidObjectInstance();
				if (playable.getInteractSlotIndex() < 0
						&& isActiveObjectWithId(objectManager, current, activeObjects, objectId)) {
					continue;
				}
				ObjectInstance restored = activeObjectAtInteractSlot(objectManager, playable, activeObjects, objectId);
				if (restored == null && playable.getInteractSlotIndex() < 0) {
					restored = nearestActiveObjectWithId(objectManager, playable, activeObjects, objectId);
				}
				playable.setLatchedSolidObjectInstance(restored);
			}
		}
	}

	private boolean isActiveObjectWithId(ObjectManager objectManager, ObjectInstance object,
			Collection<ObjectInstance> activeObjects,
			int objectId) {
		if (object == null || !activeObjects.contains(object)) return false;
		ObjectSpawn spawn = com.openggf.level.objects.ObjectCallbackDispatch.call(
				objectManager, object, object::getSpawn);
		return spawn != null && (spawn.objectId() & 0xFF) == objectId;
	}

	private ObjectInstance activeObjectAtInteractSlot(ObjectManager objectManager, AbstractPlayableSprite playable,
			Collection<ObjectInstance> activeObjects,
			int objectId) {
		int slotIndex = playable.getInteractSlotIndex();
		if (slotIndex < 0) {
			return null;
		}
		for (ObjectInstance object : activeObjects) {
			if (!(object instanceof AbstractObjectInstance aoi)) continue;
			int candidateSlot = com.openggf.level.objects.ObjectCallbackDispatch.call(
					objectManager, object, aoi::getSlotIndex);
			ObjectSpawn spawn = com.openggf.level.objects.ObjectCallbackDispatch.call(
					objectManager, object, object::getSpawn);
			if (candidateSlot != slotIndex || spawn == null || (spawn.objectId() & 0xFF) != objectId) {
				continue;
			}
			return object;
		}
		return null;
	}

	private ObjectInstance nearestActiveObjectWithId(ObjectManager objectManager, AbstractPlayableSprite playable,
			Collection<ObjectInstance> activeObjects,
			int objectId) {
		ObjectInstance best = null;
		long bestDistance = Long.MAX_VALUE;
		for (ObjectInstance object : activeObjects) {
			ObjectSpawn spawn = com.openggf.level.objects.ObjectCallbackDispatch.call(
					objectManager, object, object::getSpawn);
			if (spawn == null || (spawn.objectId() & 0xFF) != objectId) {
				continue;
			}
			long dx = (long) spawn.x() - playable.getCentreX();
			long dy = (long) spawn.y() - playable.getCentreY();
			long distance = dx * dx + dy * dy;
			if (distance < bestDistance) {
				best = object;
				bestDistance = distance;
			}
		}
		return best;
	}

	/**
	 * Runs the canonical per-sprite physics tick: solid contacts, movement,
	 * post-movement solid pass, plane switchers, animation, and status.
	 * <p>
	 * This is the single source of truth for per-sprite update ordering.
	 * Both {@code SpriteManager.update()} and {@code HeadlessTestRunner}
	 * MUST delegate here rather than duplicating the step sequence.
	 *
	 * @param playable     the playable sprite to tick
	 * @param up           effective up input (after control-lock / forced-input filtering)
	 * @param down         effective down input
	 * @param left         effective left input
	 * @param right        effective right input
	 * @param jump         effective jump input
	 * @param test         effective test button input
	 * @param speedUp      debug speed-up modifier
	 * @param slowDown     debug slow-down modifier
	 * @param levelManager the level manager
	 * @param frameCounter the current frame number
	 */
	public static void tickPlayablePhysics(AbstractPlayableSprite playable,
										   boolean up, boolean down, boolean left, boolean right,
										   boolean jump, boolean test, boolean speedUp, boolean slowDown,
										   LevelManager levelManager, int frameCounter) {
        if (com.openggf.sprites.playable.PlayableSpriteInternalAccess.hasPrimaryDrowningRoutine(playable)) {
            // loc_15810 clears the carrier latch before the drowning move.
            playable.getTailsCarryController().releaseAfterCarrierHurt();
            playable.getMovementManager().handleMovement(false, false, false, false, false, false, false, false);
            playable.recordFollowerHistoryForTick();
            playable.getAnimationManager().update(frameCounter);
            playable.endOfTick();
            return;
        }
		// Capture the hurt-routine membership BEFORE movement runs, because the
		// landing-from-hurt step clears the hurt flag mid-tick (calculateLanding ->
		// resetOnFloor). The ROM hurt routine owns the whole frame and never calls
		// the water-handling routine, including the frame it transitions back to the
		// normal control routine: S2 Obj02_Hurt / Obj01_Hurt have no Tails_Water /
		// Sonic_Water call (docs/s2disasm/s2.asm:41057 Obj02_Hurt;
		// docs/s2disasm/s2.asm:38158 Obj01_Hurt), S1 Sonic_Hurt only gains the
		// water call under the FixBugs assembly switch ("Fix water not being
		// acknowledged during a hurt state", docs/s1disasm/_incObj/01 Sonic.asm:1814-1817),
		// and S3K Tails hurt loc_156D6 likewise omits it (docs/skdisasm/sonic3k.asm:29234-29250).
		// Only the next, first normal-control frame's Obj02_Control reaches Tails_Water,
		// and it runs AFTER Tails_Move (docs/s2disasm/s2.asm:39673 move, :39676 water),
		// so the underwater acceleration switch (Tails_acceleration $C->$6,
		// docs/s2disasm/s2.asm:39550 vs dry $C at :38902/:39045) is first observed by the
		// frame after that move. Skipping the water update on the hurt-landing frame keeps
		// the engine's waterPhysicsActive flag from being set one frame early.
		boolean hurtAtTickStart = playable.isHurt();
		// The routine dispatcher likewise selects Obj01_Dead / Obj02_Dead before
		// movement. Those routines perform ObjectMoveAndFall and never call
		// Sonic_Water / Tails_Water (S2 s2.asm:38255-38267, :41131-41137).
		// Snapshot this rather than testing after movement: a control-routine frame
		// that enters death during its own boundary checks still finishes the
		// already-selected control routine in the ROM.
		boolean deadAtTickStart = playable.getDead();
		var nativeDeath = com.openggf.game.competition.NativePlayerDeathPass.from(playable);
		boolean nativeDeathDispatch = nativeDeath != null && nativeDeath.ownsDispatch(playable);
		// ROM Obj01_Modes dispatches the movement mode BEFORE the move itself
		// runs, and the Super transformation gate is the first thing inside the
		// jump mode: Obj01_MdJump calls Sonic_JumpHeight, which ends
		// `tst.b y_vel(a0) / beq.s Sonic_CheckGoSuper`
		// (docs/s2disasm/s2.asm:36241, :37432-37434). The gate therefore reads
		// the y_vel left by the PREVIOUS frame. Driving it from tickStatus at
		// the end of this tick read the value this frame's move had just
		// produced, firing the same predicate one frame early.
		var superStateBeforeMove = playable.getSuperStateController();
		if (superStateBeforeMove != null && !nativeDeathDispatch) {
			superStateBeforeMove.checkTransformationBeforeMove();
		}
		boolean waitingForLeader = PlayableSpriteInternalAccess.waitsForDeadLeader(playable);
		if (waitingForLeader && !hurtAtTickStart && !deadAtTickStart
				&& PlayableSpriteInternalAccess.standsOnPausedSupport(playable)
				&& playable.getMovementManager() instanceof PlayableSpriteMovement movement) {
			movement.standOnPausedSupport();
		} else if (playable instanceof CustomPlayablePhysics customPhysics) {
			customPhysics.tickCustomPhysics(up, down, left, right, jump, test, speedUp, slowDown,
					levelManager, frameCounter);
		} else {
			playable.getMovementManager().handleMovement(up, down, left, right, jump, test, speedUp, slowDown);
		}
		if (nativeDeathDispatch) {
			// Native 6/8/A own no control tail; the dispatch selected before
			// movement remains authoritative even when 6 -> A or A -> 2.
			if (nativeDeath.animatesThisPass(playable)) playable.getAnimationManager().update(frameCounter);
			playable.endOfTick();
			return;
		}
		applyScreenYWrapValueAfterControl(playable);
		SidekickCpuController cpuController = playable.getCpuController();
		if (cpuController != null) {
			cpuController.finishCarryAfterCarrierMovement();
		}
		// Tails_FlyingSwimming (sonic3k.asm:27610-27624) calls the carry
		// tail after movement in Sonic+Tails mode. The solo fly-off skips it.
		if (cpuController == null
				|| (cpuController.getState() != SidekickCpuController.State.CARRYING
				&& cpuController.getState() != SidekickCpuController.State.CARRY_INIT
				&& cpuController.getState() != SidekickCpuController.State.CARRY_FLYOFF)) {
			SpriteManager sprites = playable.currentSpriteManagerOrNull();
			AbstractPlayableSprite main = sprites != null ? sprites.getMainPlayable() : null;
			int mainCarryInput = 0;
			if (main != null) {
				if (main.isUpPressed()) mainCarryInput |= AbstractPlayableSprite.INPUT_UP;
				if (main.isDownPressed()) mainCarryInput |= AbstractPlayableSprite.INPUT_DOWN;
				if (main.isLeftPressed()) mainCarryInput |= AbstractPlayableSprite.INPUT_LEFT;
				if (main.isRightPressed()) mainCarryInput |= AbstractPlayableSprite.INPUT_RIGHT;
				if (main.isJumpJustPressed()) mainCarryInput |= AbstractPlayableSprite.INPUT_JUMP;
			}
			playable.getTailsCarryController().updateAfterTailsCollision(mainCarryInput);
		}
		// Obj01_Control calls Sonic_Display / Sonic_Super immediately after
		// movement, before Sonic_RecordPos, Sonic_Water and Sonic_Animate
		// (s2.asm:36248-36264). Reversion must reset prev_anim before this
		// frame's animation dispatch. Controllers with other native owners
		// keep their existing status-tail phase.
		boolean nativeSuperControlPhase = playable.getSuperStateController() instanceof
				com.openggf.game.internal.NativeSuperStateBeforeAnimation;
		com.openggf.game.internal.OrdinarySuperControl ordinarySuperControl = null;
		if (nativeSuperControlPhase && !hurtAtTickStart && !deadAtTickStart) {
			playable.tickInvulnerabilityDisplayTimerBeforeTouchResponse();
			com.openggf.sprites.playable.PlayableSpriteInternalAccess.tickNativeDisplayInvincibility(playable);
			tickDisplayPhaseTimers(playable);
            ((com.openggf.game.internal.NativeSuperStateBeforeAnimation)
                    playable.getSuperStateController()).updateNativeControlBeforeAnimation();
		} else if (!hurtAtTickStart && !deadAtTickStart) {
			ordinarySuperControl = com.openggf.sprites.playable.SuperStateInternalAccess
					.advanceOrdinaryControlBeforeAnimation(playable.getSuperStateController());
		}
		playable.recordFollowerHistoryForTick();
		if (levelManager != null && !hurtAtTickStart && !deadAtTickStart) {
			// S2/S3K run Sonic_Water/Tails_Water after movement and the
			// position-history write, but before animation and TouchResponse
			// (sonic3k.asm:22031-22058). Object launchers touched on a water-entry
			// frame therefore overwrite the quartered entry velocity, rather than
			// having their launch velocity quartered afterward.
			levelManager.updatePlayableWaterStateForCurrentLevel(playable);
		}
		if (playable.getMovementManager() instanceof PlayableSpriteMovement movement) {
			movement.applyDeferredSpindashAnimationPushClear();
		}
		// ROM Obj01_Control runs Sonic_Display before Sonic_Animate and
		// TouchResponse (S1 01 Sonic.asm:73-90, S2 s2.asm:36243-36258,
		// S3K sonic3k.asm:22031-22058). Sonic_Display decrements
		// invulnerable_time, and spilled-ring touch checks read that decremented
		// value in the same object-interaction pass.
		if (!nativeSuperControlPhase) {
			playable.tickInvulnerabilityDisplayTimerBeforeTouchResponse();
			tickDisplayPhaseTimers(playable);
		}
		if (!hurtAtTickStart && !deadAtTickStart) {
			com.openggf.sprites.playable.SuperStateInternalAccess.publishTransformationLockBeforeAnimation(
					playable.getSuperStateController());
		}
		// ROM Obj01_Control: movement runs first, then Sonic_Animate, then
		// TouchResponse. Special objects like monitors gate on anim(a0), so
		// ReactToItem must observe the post-movement animation state from the
		// current player slot, not the previous frame's mapping state.
		playable.getAnimationManager().update(frameCounter);
		// S3K/S2/S1 hurt and death routines animate/draw but do not call
		// TouchResponse. In particular, S3K Tails loc_156D6 runs movement,
		// collision, Animate_Tails and Draw_Sprite only; allowing another touch
		// pass lets an already-hurt sidekick trigger SPECIAL objects such as the
		// MGZ Spiker spring while the ROM cannot.
		// Obj02_Dead (s2.asm:41131-41137) also owns the deferred CPU fall
		// before the marker warp, which can run with the sprite's dead flag clear.
		boolean deferredCpuDeath = cpuController != null && cpuController.isDeferredDespawnDeadFallContinuingThisFrame();
		// Match the flying partner's touch exclusion for both rings and objects,
		// without setting object_control and taking movement away from gravity.
		if (!hurtAtTickStart && !playable.getDead() && !deferredCpuDeath && !waitingForLeader
				&& stageObjectCollisionEnabled(playable)) {
			levelManager.applyTouchResponses(playable);
		}
		levelManager.applyPlaneSwitchers(playable);
		com.openggf.sprites.playable.PlayableSpriteInternalAccess.tickStatus(playable, ordinarySuperControl);
		playable.endOfTick();
	}

	/**
	 * Runs a character's display-phase countdowns, at the point in the frame the
	 * ROM's {@code Sonic_Display} occupies. All three games call it from the
	 * control routine after the movement modes have been dispatched
	 * (S1 {@code docs/s1disasm/_incObj/01 Sonic.asm:76,80},
	 * S2 {@code docs/s2disasm/s2.asm:36242,36248},
	 * S3K {@code docs/skdisasm/sonic3k.asm:22057,22067}), and its
	 * {@code Sonic_ChkShoes} tail does both consequences of the speed-shoes
	 * countdown reaching zero there in the one frame: the top-speed,
	 * acceleration and deceleration restore, and the slow-down music command.
	 * Driving the countdown here instead of from the level loop's pre-physics
	 * timer pass keeps those two together and puts the queue write ahead of the
	 * same frame's driver service, where the ROM's is.
	 */
	/**
	 * The game's {@code PlayerStageRoutines} gate on the touch pass (Sonic CD's
	 * {@code oPlayerCtrl} and per-zone tests before {@code Player_ObjCollide},
	 * scddisasm src/Level/_Objects/Sonic/Main.asm:342-348); open for every other game.
	 */
	private static boolean stageObjectCollisionEnabled(AbstractPlayableSprite playable) {
		var module = playable.currentGameModule();
		var provider = module != null ? module.getPhysicsProvider() : null;
		return !(provider instanceof com.openggf.game.internal.PlayerStageRoutines routines)
				|| routines.objectCollisionEnabled(playable);
	}

	private static void tickDisplayPhaseTimers(AbstractPlayableSprite playable) {
		TimerManager timers = com.openggf.sprites.playable.PlayableRuntimeContext.timersOrNull(playable);
		if (timers != null) {
			timers.updateDisplayPhaseTimersFor(playable);
		}
	}

	private static void applyScreenYWrapValueAfterControl(AbstractPlayableSprite playable) {
		if (playable.getDead() && !playable.isCpuControlled()) {
			// Main routine-6 owners use raw gravity primitives, not the control
			// mask; preserve the same native dispatch as PlayableSpriteMovement.
			return;
		}
		// ROM Obj02_Dead (docs/s2disasm/s2.asm:41131-41137) runs the dead CPU
		// sidekick's fall through jsr (ObjectMoveAndFall).l directly and never
		// applies the Screen_Y_wrap mask that the live control/hurt paths use, so
		// the falling body's y_pos keeps climbing past the wrap boundary until
		// Obj02_CheckGameOver (s2.asm:41135-41147) crosses Tails_Max_Y_pos+$100 and
		// branches to TailsCPU_Despawn (s2.asm:39390-39399). Mirror that by skipping
		// the wrap for a dead CPU sidekick on the dead-fall path — matching the
		// existing bypass in PlayableSpriteMovement.applyScreenYWrapValueAfterControl().
		// Without this, the engine masked the dead Tails' y_pos at 0x800
		// (0x0807 & 0x07FF = 0x0007), so getCentreY() never crossed the despawn
		// threshold and MTZ3 trace replay diverged at frame 3719 (tails_y).
		SidekickCpuController cpu = playable.getCpuController();
		if (playable.isCpuControlled() && cpu != null && cpu.deadFallBypassesScreenYWrapValue()) {
			return;
		}
		Camera camera = com.openggf.sprites.playable.PlayableRuntimeContext.cameraOrNull(playable);
		if (camera != null) {
			camera.applyScreenYWrapValue(playable);
		}
	}


	static List<AbstractPlayableSprite> buildPlayableUpdateOrder(Collection<Sprite> sprites,
			List<AbstractPlayableSprite> sidekicks,
			boolean suppressCpuSidekicks) {
		return buildPlayableUpdateOrderInto(sprites, sidekicks, suppressCpuSidekicks,
				new ArrayList<>(), new IdentityHashMap<>(), new IdentityHashMap<>());
	}

	/**
	 * Allocation-free variant of {@link #buildPlayableUpdateOrder}: fills the
	 * caller-supplied collections (cleared first) and returns {@code ordered}.
	 * The per-frame update paths pass reused scratch fields; the returned list
	 * is only valid until the next call with the same scratch.
	 */
	private static List<AbstractPlayableSprite> buildPlayableUpdateOrderInto(
			Collection<Sprite> sprites,
			List<AbstractPlayableSprite> sidekicks,
			boolean suppressCpuSidekicks,
			List<AbstractPlayableSprite> ordered,
			IdentityHashMap<AbstractPlayableSprite, Boolean> scheduled,
			IdentityHashMap<AbstractPlayableSprite, Boolean> available) {
		ordered.clear();
		scheduled.clear();
		available.clear();

		for (Sprite sprite : sprites) {
			if (sprite instanceof AbstractPlayableSprite playable) {
				available.put(playable, Boolean.TRUE);
				if (!playable.isCpuControlled()) {
					ordered.add(playable);
					scheduled.put(playable, Boolean.TRUE);
				}
			}
		}

		if (!suppressCpuSidekicks) {
			for (AbstractPlayableSprite sidekick : sidekicks) {
				if (available.containsKey(sidekick) && !scheduled.containsKey(sidekick)) {
					ordered.add(sidekick);
					scheduled.put(sidekick, Boolean.TRUE);
				}
			}
		}

		for (Sprite sprite : sprites) {
			if (!(sprite instanceof AbstractPlayableSprite playable)) {
				continue;
			}
			if (playable.isCpuControlled() && suppressCpuSidekicks) {
				continue;
			}
			if (!scheduled.containsKey(playable)) {
				ordered.add(playable);
				scheduled.put(playable, Boolean.TRUE);
			}
		}

		return ordered;
	}


	public static SensorConfiguration[][] createMovementMappingArray() {
		SensorConfiguration[][] output = new SensorConfiguration[GroundMode.values().length][Direction.values().length];
		// Initialize the array with all possible GroundMode and Direction combinations
		// Ground Mode
		output[GroundMode.GROUND.ordinal()][Direction.UP.ordinal()] = new SensorConfiguration((byte) 0, (byte) -16, true, Direction.UP);
		output[GroundMode.GROUND.ordinal()][Direction.DOWN.ordinal()] = new SensorConfiguration((byte) 0, (byte) 16, true, Direction.DOWN);
		output[GroundMode.GROUND.ordinal()][Direction.LEFT.ordinal()] = new SensorConfiguration((byte) -16, (byte) 0, false, Direction.LEFT);
		output[GroundMode.GROUND.ordinal()][Direction.RIGHT.ordinal()] = new SensorConfiguration((byte) 16, (byte) 0, false, Direction.RIGHT);

		// Right Wall (0x40 quadrant): Sonic on right wall, surface to his RIGHT
		// ROM's WalkVertR: probes right (a3=+$10), add.w d1,obX
		output[GroundMode.RIGHTWALL.ordinal()][Direction.UP.ordinal()] = new SensorConfiguration((byte) -16, (byte) 0, false, Direction.LEFT);
		output[GroundMode.RIGHTWALL.ordinal()][Direction.DOWN.ordinal()] = new SensorConfiguration((byte) 16, (byte) 0, false, Direction.RIGHT);
		output[GroundMode.RIGHTWALL.ordinal()][Direction.LEFT.ordinal()] = new SensorConfiguration((byte) 0, (byte) 16, true, Direction.DOWN);
		output[GroundMode.RIGHTWALL.ordinal()][Direction.RIGHT.ordinal()] = new SensorConfiguration((byte) 0, (byte) -16, true, Direction.UP);

		// Ceiling
		output[GroundMode.CEILING.ordinal()][Direction.UP.ordinal()] = new SensorConfiguration((byte) 0, (byte) 16, true, Direction.DOWN);
		output[GroundMode.CEILING.ordinal()][Direction.DOWN.ordinal()] = new SensorConfiguration((byte) 0, (byte) -16, true, Direction.UP);
		output[GroundMode.CEILING.ordinal()][Direction.LEFT.ordinal()] = new SensorConfiguration((byte) 16, (byte) 0, false, Direction.RIGHT);
		output[GroundMode.CEILING.ordinal()][Direction.RIGHT.ordinal()] = new SensorConfiguration((byte) -16, (byte) 0, false, Direction.LEFT);

		// Left Wall (0xC0 quadrant): Sonic on left wall, surface to his LEFT
		// ROM's WalkVertL: probes left (a3=-$10), sub.w d1,obX
		output[GroundMode.LEFTWALL.ordinal()][Direction.UP.ordinal()] = new SensorConfiguration((byte) 16, (byte) 0, false, Direction.RIGHT);
		output[GroundMode.LEFTWALL.ordinal()][Direction.DOWN.ordinal()] = new SensorConfiguration((byte) -16, (byte) 0, false, Direction.LEFT);
		output[GroundMode.LEFTWALL.ordinal()][Direction.LEFT.ordinal()] = new SensorConfiguration((byte) 0, (byte) -16, true, Direction.UP);
		output[GroundMode.LEFTWALL.ordinal()][Direction.RIGHT.ordinal()] = new SensorConfiguration((byte) 0, (byte) 16, true, Direction.DOWN);

		return output;
	}

	public static SensorConfiguration getSensorConfigurationForGroundModeAndDirection(GroundMode groundMode, Direction direction) {
		return MOVEMENT_MAPPING_ARRAY[groundMode.ordinal()][direction.ordinal()];
	}

	/**
	 * Returns a {@link com.openggf.game.rewind.RewindSnapshottable} adapter for
	 * all active playable sprites.
	 *
	 * <p><strong>Capture</strong> records the full mutable gameplay surface of
	 * every active playable sprite (main player + sidekicks) keyed by
	 * {@link Sprite#getCode()} via
	 * {@link AbstractPlayableSprite#captureRewindState()}.
	 *
	 * <p><strong>Restore</strong> applies the captured snapshots back to the
	 * currently registered sprites by code.  Sprites not present in the
	 * snapshot (e.g. mid-level sidekick joins) are left untouched; sprites
	 * in the snapshot but not present in the current manager are skipped.
	 */
	public com.openggf.game.rewind.RewindSnapshottable<com.openggf.game.rewind.snapshot.SpriteManagerSnapshot>
			rewindSnapshottable() {
		return new com.openggf.game.rewind.RewindSnapshottable<>() {
			@Override
			public String key() {
				return "sprites";
			}

			@Override
			public com.openggf.game.rewind.snapshot.SpriteManagerSnapshot capture() {
				Set<AbstractPlayableSprite> leadersWithFollowers = currentDirectSidekickLeaders();
				java.util.List<com.openggf.game.rewind.snapshot.SpriteManagerSnapshot.SpriteEntry> snap =
						new java.util.ArrayList<>();
				for (Sprite sprite : sprites.values()) {
					if (sprite instanceof AbstractPlayableSprite aps) {
						boolean includeFollowHistory =
								!aps.isCpuControlled() || leadersWithFollowers.contains(aps);
						snap.add(new com.openggf.game.rewind.snapshot.SpriteManagerSnapshot.SpriteEntry(
								aps.getCode(), aps.captureRewindState(includeFollowHistory)));
					}
				}
				return new com.openggf.game.rewind.snapshot.SpriteManagerSnapshot(
						frameCounter,
						snap.toArray(new com.openggf.game.rewind.snapshot.SpriteManagerSnapshot.SpriteEntry[0]),
						nativeCompetitionRoster() == null ? teamRoles.capture() : null);
			}

			@Override
			public void restore(com.openggf.game.rewind.snapshot.SpriteManagerSnapshot s) {
				com.openggf.game.mode.ControlledFrameRuntime.prepareRoster(
						com.openggf.game.session.SessionManager.getCurrentGameplayMode(), s);
				frameCounter = s.frameCounter();
				java.util.Set<String> snapshotCodes = new java.util.HashSet<>();
				for (com.openggf.game.rewind.snapshot.SpriteManagerSnapshot.SpriteEntry entry : s.sprites()) {
					snapshotCodes.add(entry.code());
				}
				var gameplay = com.openggf.game.session.SessionManager.getCurrentGameplayMode();
				var nativeRoster = gameplay != null && gameplay.getSpriteManager() == SpriteManager.this
						? com.openggf.game.competition.NativeCompetitionRoster.from(gameplay.getWorldSession()) : null;
				if (nativeRoster != null) nativeRoster.prepareRestore(gameplay, Set.copyOf(snapshotCodes));
				restoreRetiredSidekickRoster(snapshotCodes);
				for (AbstractPlayableSprite sidekick : new ArrayList<>(temporarySidekicks)) {
					if (!snapshotCodes.contains(sidekick.getCode())) {
						removeSprite(sidekick);
					}
				}
				// Recreate any temporary sidekick that the keyframe still contains
				// but that has since been removed (e.g. the CNZ1 carry-in Tails that
				// flew off). Without this, rewinding back into the carry intro would
				// leave the leader object-controlled with no carrier present. The
				// factory fully wires and registers the sprite; its per-sprite state
				// is reapplied by the restore loop below. The departed instance is
				// preferred so captured references to it resolve to the live sprite.
				for (com.openggf.game.rewind.snapshot.SpriteManagerSnapshot.SpriteEntry entry : s.sprites()) {
					if (getSprite(entry.code()) == null) {
						var removed = removedRecreatableTemporaries.get(entry.code());
						if (removed != null) {
							readmitRetiredSidekick(removed);
							continue;
						}
						java.util.function.Supplier<AbstractPlayableSprite> recreator =
								temporarySidekickRecreators.get(entry.code());
						if (recreator != null) {
							recreator.get();
						}
					}
				}
				// Heroes mode: put controllers back on the bodies that held CPU state before the
				// per-body restore needs them, and rebuild the chain and leader identity.
				AbstractPlayableSprite restoredLeader = nativeRoster == null
						? teamRoles.restore(s.teamRoles(), builtInMainBody()) : null;
				for (Sprite sprite : sprites.values()) {
					if (sprite instanceof AbstractPlayableSprite aps) {
						com.openggf.level.objects.PerObjectRewindSnapshot perSprite = null;
						for (com.openggf.game.rewind.snapshot.SpriteManagerSnapshot.SpriteEntry entry : s.sprites()) {
							if (entry.code().equals(aps.getCode())) {
								perSprite = entry.state();
								break;
							}
						}
						if (perSprite != null) {
							aps.restoreRewindState(perSprite);
						}
					}
				}
				if (gameplay != null && gameplay.getSpriteManager() == SpriteManager.this) {
					if (restoredLeader != null && gameplay.getCamera() != null) {
						var camera = gameplay.getCamera();
						camera.restore(camera.capture(), restoredLeader);
					}
					com.openggf.game.session.WorldSessionPolicyAccess.bindRoster(gameplay.getWorldSession(), SpriteManager.this);
					if (nativeRoster != null) {
						// Object reconstruction resolves participants through both native cameras.
						// Repair references now, retaining the exact restored camera RAM; the
						// final camera callback still reconciles after all adapters complete.
						for (int slot = 0; slot < 2; slot++) {
							var actor = nativeRoster.player(slot);
							if (actor != null) nativeRoster.camera(slot).restore(nativeRoster.camera(slot).capture(), actor);
						}
					}
				}
			}
		};
	}

	private Set<AbstractPlayableSprite> currentDirectSidekickLeaders() {
		Set<AbstractPlayableSprite> leaders = Collections.newSetFromMap(new IdentityHashMap<>());
		for (AbstractPlayableSprite sidekick : sidekicks) {
			SidekickCpuController controller = sidekick.getCpuController();
			if (controller != null && controller.getLeader() != null) {
				leaders.add(controller.getLeader());
			}
		}
		return leaders;
	}

}
