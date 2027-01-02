package com.openggf.level.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.sprites.playable.PoweredBadnikScoring;

/**
 * Centralised badnik destruction sequence shared across S1, S2, and S3K.
 * <p>
 * Each game configures a {@link DestructionConfig} capturing what varies
 * (SFX, animal spawn, respawn tracking, points popup factory) while the
 * core sequence (explosion, score chain, SFX) stays in one place.
 */
@com.openggf.game.ModApi
public final class DestructionEffects {

    private DestructionEffects() {
        // utility class
    }

    /**
     * Functional interface for game-specific points popup creation.
     * S2 creates {@code PointsObjectInstance}, S1 creates {@code Sonic1PointsObjectInstance},
     * S3K retains its native {@code Sonic3kPointsObjectInstance} popup.
     */
    @FunctionalInterface
    @com.openggf.game.ModApi
    public interface PointsFactory {
        ObjectInstance create(ObjectSpawn spawn, ObjectServices services, int pointsValue);
    }

    /**
     * Functional interface for game-specific animal creation.
     * Sonic 1 uses the ROM-ported {@code Sonic1AnimalsObjectInstance}, while
     * Sonic 2 and S3K use the shared generic animal object.
     */
    @FunctionalInterface
    @com.openggf.game.ModApi
    public interface AnimalFactory {
        ObjectInstance create(ObjectSpawn spawn, ObjectServices services);
    }

    /**
     * Functional interface for game-specific badnik replacement explosions.
     * Sonic 1 uses a custom ExplosionItem object that later spawns the animal.
     */
    @FunctionalInterface
    @com.openggf.game.ModApi
    public interface ExplosionFactory {
        ObjectInstance create(int x, int y, ObjectServices services, int pointsValue);
    }

    /**
     * Immutable configuration record capturing what varies between games.
     *
     * @param sfxId              explosion SFX ID (game-specific)
     * @param animalFactory      game-specific animal factory, or {@code null} to skip
     * @param useRespawnTracking if true, uses {@code markRemembered} for respawn-tracked spawns;
     *                           if false, always uses {@code removeFromActiveSpawns}
     * @param pointsFactory      factory for the floating points popup, or {@code null} to skip
     * @param explosionFactory   factory for a custom replacement explosion object, or {@code null}
     * @param pointsAllocatedBeforeAnimal if true, allocate the points popup before the animal object
     */
    @com.openggf.game.ModApi
    public record DestructionConfig(
            int sfxId,
            AnimalFactory animalFactory,
            boolean useRespawnTracking,
            PointsFactory pointsFactory,
            ExplosionFactory explosionFactory,
            boolean pointsAllocatedBeforeAnimal,
            SoundCue sound
    ) {
        public DestructionConfig(int sfxId,AnimalFactory animalFactory,boolean useRespawnTracking,
                PointsFactory pointsFactory,ExplosionFactory explosionFactory,boolean pointsAllocatedBeforeAnimal) {
            this(sfxId,animalFactory,useRespawnTracking,pointsFactory,explosionFactory,pointsAllocatedBeforeAnimal,null);
        }
        public DestructionConfig withSound(SoundCue cue) {
            return new DestructionConfig(sfxId,animalFactory,useRespawnTracking,pointsFactory,
                    explosionFactory,pointsAllocatedBeforeAnimal,java.util.Objects.requireNonNull(cue,"sound"));
        }
    }

    @com.openggf.game.ModApi
    public enum SoundOrder { BEFORE_LATCH, AFTER_EFFECTS }

    /** Typed immutable sound route. Legacy configurations keep their existing native id/order. */
    @com.openggf.game.ModApi
    public record SoundCue(com.openggf.audio.StreamedMusicPort.SfxRef namespaced,
            com.openggf.audio.GameSound semantic,SoundOrder order) {
        public SoundCue {
            java.util.Objects.requireNonNull(order,"sound order");
            if((namespaced==null)==(semantic==null))throw new IllegalArgumentException("Choose one sound route");
        }
        public static SoundCue namespaced(com.openggf.audio.StreamedMusicPort.SfxRef sound,SoundOrder order) {
            return new SoundCue(java.util.Objects.requireNonNull(sound,"sound"),null,order);
        }
        public static SoundCue semantic(com.openggf.audio.GameSound sound,SoundOrder order) {
            return new SoundCue(null,java.util.Objects.requireNonNull(sound,"sound"),order);
        }
        void play(ObjectServices services) {
            if(namespaced!=null)services.playSfx(namespaced);else services.playSfx(semantic);
        }
    }

    /**
     * Generic ROM animal released from the explosion's first update, with no deferred points child.
     * Suitable for the S2/S3K shared animal owner; S1's ExplosionItem/animal recipe remains distinct.
     * Caller chooses respawn policy and sound. Scoring and transferred explosion slots stay shared.
     */
    public static DestructionConfig deferredAnimalWithoutPopup(int sfxId,boolean respawnTracking) {
        return new DestructionConfig(sfxId,(spawn,services)->AnimalObjectInstance.deferredArtVariant(spawn,services,null),
                respawnTracking,null,null,false);
    }

    /** Final enemy defeat with native policy notification before identity/slot retirement, exactly once. */
    public static void defeatBadnik(AbstractBadnikInstance instance, PlayableEntity player, boolean powered) {
        java.util.Objects.requireNonNull(instance, "instance");
        if (instance.isDestroyed()) return;
        var services = instance.services();
        var config = prepareBeforeLatch(instance.getDestructionConfig(), services);
        var policies = com.openggf.game.mutators.NativeObjectPolicyAccess.port(services);
        if (policies != null) policies.badnikDefeated(instance, player);
        int slot = ObjectLifetimeOps.detachSlotForTransfer(instance);
        ObjectLifetimeOps.destroyLatched(instance);
        destroyBadnik(instance.getX(), instance.getY(), instance.spawn, slot, player, services, config, powered);
    }

    /** Called by the badnik owner before slot transfer; returns a silent copy so shared effects cannot replay it. */
    static DestructionConfig prepareBeforeLatch(DestructionConfig config,ObjectServices services) {
        if(config.sound()!=null&&config.sound().order()==SoundOrder.BEFORE_LATCH) {
            if(services!=null)config.sound().play(services);
            return new DestructionConfig(-1,config.animalFactory(),config.useRespawnTracking(),config.pointsFactory(),
                    config.explosionFactory(),config.pointsAllocatedBeforeAnimal());
        }
        return config;
    }

    /**
     * Executes the standard badnik destruction sequence:
     * <ol>
     *   <li>Handle respawn tracking (mark remembered or remove from active spawns)</li>
     *   <li>Spawn explosion (inheriting the badnik's slot for ROM parity)</li>
     *   <li>Calculate and award chain score</li>
     *   <li>Optionally let the explosion routine allocate animal/points children</li>
     *   <li>Play explosion SFX</li>
     * </ol>
     *
     * @param x            current X position of the destroyed badnik
     * @param y            current Y position of the destroyed badnik
     * @param spawn        the badnik's original spawn data
     * @param badnikSlot   the SST slot index of the destroyed badnik, or -1 if unknown.
     *                     When &ge; 0, the explosion inherits this slot to match the ROM's
     *                     in-place obID change (see {@link ObjectManager#addDynamicObjectAtSlot}).
     * @param player       the player who destroyed the badnik (may be null)
     * @param services     injectable services handle
     * @param config       game-specific destruction configuration
     */
    public static void destroyBadnik(int x, int y, ObjectSpawn spawn, int badnikSlot,
            PlayableEntity player, ObjectServices services,
            DestructionConfig config) {
        destroyBadnik(x, y, spawn, badnikSlot, player, services, config, false);
    }

    public static void destroyBadnikPowered(int x, int y, ObjectSpawn spawn, int badnikSlot,
            PlayableEntity player, ObjectServices services,
            DestructionConfig config) {
        destroyBadnik(x, y, spawn, badnikSlot, player, services, config, true);
    }

    private static void destroyBadnik(int x, int y, ObjectSpawn spawn, int badnikSlot,
            PlayableEntity player, ObjectServices services,
            DestructionConfig config, boolean poweredAttack) {

        config=prepareBeforeLatch(config,services);
        if (services!=null && spawn!=null && !"openggf:creation".equals(spawn.objectKey())
                && com.openggf.level.AuthoredRules.settings(services.currentLevel())
                .value(com.openggf.game.modzone.ModLevelSettings.Rule.FINISH_ENEMIES)>0) {
            var manager=services.objectManager();
            if (manager!=null) CreationProgress.get(manager).complete(spawn,false,true).install(manager);
        }
        // --- Respawn tracking ---
        var objectManager = services != null ? services.objectManager() : null;
        if (objectManager != null) {
            if (config.useRespawnTracking() && spawn.respawnTracked()) {
                ObjectLifetimeOps.markSpawnRemembered(objectManager, spawn);
            } else {
                ObjectLifetimeOps.removeSpawnFromActive(objectManager, spawn);
            }
        }

        int pointsValue = awardBadnikScore(player, services, poweredAttack);

        // --- Spawn explosion ---
        // ROM parity: the ROM changes the badnik's obID to ExplosionItem (0x27)
        // in-place, keeping the same SST slot. We replicate this by spawning
        // the replacement explosion at the badnik's slot via addDynamicObjectAtSlot.
        ObjectRenderManager renderManager = services != null ? services.renderManager() : null;
        if (objectManager != null) {
            ObjectInstance explosion = config.explosionFactory() != null
                    ? config.explosionFactory().create(x, y, services, pointsValue)
                    : new ExplosionObjectInstance(
                            0x27,
                            x,
                            y,
                            renderManager,
                            config.animalFactory(),
                            config.pointsFactory(),
                            pointsValue,
                            config.pointsAllocatedBeforeAnimal());
            ObjectLifetimeOps.addReplacementAtTransferredSlot(objectManager, explosion, badnikSlot);
            var policies=com.openggf.game.mutators.NativeObjectPolicyAccess.port(services);
            if(policies!=null) policies.replacementSpawned(badnikSlot,explosion);
        }

        // --- Play explosion SFX ---
        if (services != null) {
            if(config.sound()!=null)config.sound().play(services);
            else if (config.sfxId() >= 0) services.playStockSfx(com.openggf.audio.GameSound.BADNIK_HIT, config.sfxId());
        }
    }

    static int awardBadnikScore(PlayableEntity player, ObjectServices services, boolean poweredAttack) {
        int pointsValue = 100;
        if (player != null) {
            var host = services != null ? services.gameModule() : null;
            var chain = host != null ? host.getGameService(com.openggf.game.internal.BadnikChainPolicy.class) : null;
            // Touch_KillEnemy (s2.asm:85514-85534) owns the S2 shared word.
            pointsValue = chain != null ? chain.incrementAndAward() : poweredAttack
                    ? PoweredBadnikScoring.incrementChain(player)
                    : player.incrementBadnikChain();
            if (services != null) {
                // AddPoints2 (s2.asm:87835-87842) selects the native attacker's
                // progress bank; ordinary team awards retain the shared bank.
                var roster = com.openggf.game.competition.NativeCompetitionRoster.from(services.worldSession());
                int slot = roster != null && player instanceof com.openggf.sprites.playable.AbstractPlayableSprite actor
                        ? roster.slotOf(actor) : -1;
                (slot >= 0 ? roster.gameState(slot) : services.gameState()).addScore(pointsValue);
            }
        }
        return pointsValue;
    }

    /**
     * Backward-compatible overload that allocates a new slot for the explosion.
     * Prefer the 7-arg variant with {@code badnikSlot} for ROM-accurate slot reuse.
     */
    public static void destroyBadnik(int x, int y, ObjectSpawn spawn,
            PlayableEntity player, ObjectServices services,
            DestructionConfig config) {
        destroyBadnik(x, y, spawn, -1, player, services, config);
    }
}
