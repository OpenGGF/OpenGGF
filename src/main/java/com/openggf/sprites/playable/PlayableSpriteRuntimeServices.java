package com.openggf.sprites.playable;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.CanonicalAnimation;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameModule;
import com.openggf.game.GameRng;
import com.openggf.game.GameServices;
import com.openggf.game.GameStateManager;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.LevelState;
import com.openggf.game.competition.NativeCompetitionRoster;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSession;
import com.openggf.level.LevelManager;
import com.openggf.level.WaterSystem;
import com.openggf.physics.CollisionSystem;
import com.openggf.timer.TimerManager;
import com.openggf.sprites.managers.SpriteManager;

final class PlayableSpriteRuntimeServices {
        private PlayableSpriteRuntimeServices() {
        }

        private static NativeCompetitionRoster competitionRoster(AbstractPlayableSprite sprite) {
                LevelManager owner = levelOrNull(sprite);
                return owner != null ? NativeCompetitionRoster.from(owner.getWorldSession()) : null;
        }
        static Camera camera(AbstractPlayableSprite sprite) {
                NativeCompetitionRoster roster = competitionRoster(sprite);
                int slot = roster != null ? roster.slotOf(sprite) : -1;
                return slot >= 0 ? roster.camera(slot)
                                : sprite.runtimeServices != null ? sprite.runtimeServices.camera : GameServices.camera();
        }
        static LevelManager level(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.level : GameServices.level(); }
        static LevelManager levelOrNull(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.level : GameServices.levelOrNull(); }
        static GameModule currentOrBootstrapGameModule(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.module : GameServices.currentOrBootstrapGameModule(); }
        static CrossGameFeatureProvider crossGameFeatures(AbstractPlayableSprite sprite) {
                return CrossGameFeatureInternalAccess.artFor(GameServices.crossGameFeatures(), sprite);
        }
        /**
         * Level events belong to the active world session — nothing outside one
         * can have a boss fight running — so this deliberately does not fall
         * back to the bootstrap module.
         */
        static LevelEventProvider levelEventsOrNull(AbstractPlayableSprite sprite) {
                if (sprite.runtimeServices != null) {
                        var world = sprite.runtimeServices.world;
                        return world == null ? null : world.getWorldSession().getGameModule().getLevelEventProvider();
                }
                WorldSession world = SessionManager.getCurrentWorldSession();
                GameModule module = world != null ? world.getGameModule() : null;
                return module != null ? module.getLevelEventProvider() : null;
        }
        static boolean bossOwnsMusic(AbstractPlayableSprite sprite) {
                // Obj01_ChkInvin (S2) reads Current_Boss_ID; Sonic_ChkInvin (S3K)
                // reads Boss_flag. Boss objects publish that native ownership through
                // game state even when the event manager's encounter flag is clear.
                GameStateManager state = gameStateOrNull(sprite);
                if (state != null && state.getCurrentBossId() != 0) {
                        return true;
                }
                if (com.openggf.level.AuthoredRules.bossFight(levelOrNull(sprite))) return true;
                return levelEventsOrNull(sprite) instanceof com.openggf.game.AbstractLevelEventManager events
                                && events.isBossActive();
        }
        static LevelState levelState(LevelManager levelManager) {
                return levelManager != null ? levelManager.getLevelGamestate() : null;
        }
        static LevelState levelState(AbstractPlayableSprite sprite) {
                NativeCompetitionRoster roster = competitionRoster(sprite);
                int slot = roster != null ? roster.slotOf(sprite) : -1;
                return slot >= 0 ? roster.levelState(slot) : levelState(levelOrNull(sprite));
        }
        static int resolveAnimationId(GameModule module, CanonicalAnimation animation) {
                return module != null ? module.resolveAnimationId(animation) : -1;
        }
        static int translateAnimationId(AbstractPlayableSprite sprite, com.openggf.game.AnimationId animationId) {
                var donation = sprite.currentCrossGameFeatures();
                if (!wearsDonorArt(sprite, donation) || animationId.toCanonical() == null) {
                        return animationId.id();
                }
                int resolved = resolveAnimationId(sprite, animationId.toCanonical());
                return resolved >= 0 ? resolved : animationId.id();
        }
        /** Whether this player currently wears art supplied by the active cross-game donor. */
        private static boolean wearsDonorArt(AbstractPlayableSprite sprite,
                                             CrossGameFeatureProvider donation) {
                if (donation == null || !donation.isActive() || hostScriptOwnsArt(sprite)) {
                        return false;
                }
                var character = sprite.characterKey();
                // Mod/custom character sheets are bound to the host's numbering, never the donor's.
                return character != null && character.isBuiltin()
                        && CrossGameFeatureInternalAccess.suppliesCharacter(donation, character);
        }
        /** A named pose in the numbering of the art this player wears: a donor's while one dresses him. */
        static int resolveAnimationId(AbstractPlayableSprite sprite, CanonicalAnimation animation) {
                var donation = sprite.currentCrossGameFeatures();
                if (wearsDonorArt(sprite, donation)) {
                        var character = sprite.characterKey();
                        boolean sonic = com.openggf.game.CharacterKey.SONIC.equals(character);
                        int donated = sonic ? donation.resolveDonatedAnimation(animation)
                                        : CrossGameFeatureInternalAccess
                                                .resolveDonorAnimation(donation, character, animation);
                        var scripts = sprite.getAnimationSet();
                        // Sonic's rebuilt host scripts exist only once bound. The donor's own numbering for
                        // Tails and Knuckles also holds before binding, when a CPU controller caches its poses.
                        if (donated >= 0 && (scripts != null ? scripts.getScript(donated) != null : !sonic)) {
                                return donated;
                        }
                        // Never leak a host slot ID into donor art: fall back to the donor's own WAIT
                        // when the donor's bound animation set lacks the requested script.
                        if (scripts != null) {
                                int waitId = sonic ? donation.resolveDonatedAnimation(CanonicalAnimation.WAIT)
                                                : CrossGameFeatureInternalAccess
                                                        .resolveDonorAnimation(donation, character, CanonicalAnimation.WAIT);
                                if (waitId >= 0 && scripts.getScript(waitId) != null) {
                                        return waitId;
                                }
                                return -1;
                        }
                }
                return resolveCharacterAnimationId(sprite.currentGameModule(), sprite.characterKey(), animation);
        }

        private static int resolveCharacterAnimationId(GameModule module, com.openggf.game.CharacterKey character,
                                                       CanonicalAnimation animation) {
                if (module == null) return -1;
                if (character != null && character.isBuiltin()
                        && !com.openggf.game.CharacterKey.SONIC.equals(character)) {
                        var caps = module.getDonorCapabilities();
                        if (caps != null) {
                                var archetype = com.openggf.game.CharacterKey.TAILS.equals(character)
                                        ? com.openggf.game.PlayerCharacter.TAILS_ALONE
                                        : com.openggf.game.PlayerCharacter.KNUCKLES;
                                if (caps.getPlayableCharacters().contains(archetype)) {
                                        var vocab = caps.forPlayableCharacter(archetype);
                                        int id = vocab.resolveNativeId(animation);
                                        if (id >= 0) return id;
                                        var fallback = vocab.getAnimationFallbacks().get(animation);
                                        if (fallback != null && fallback != animation) {
                                                return vocab.resolveNativeId(fallback);
                                        }
                                        return -1;
                                }
                        }
                }
                return resolveAnimationId(module, animation);
        }
        /** A host script's temporary actor wears the host ROM's art even while a donor dresses the team. */
        private static boolean hostScriptOwnsArt(AbstractPlayableSprite sprite) {
                var sprites = sprite.currentSpriteManagerOrNull();
                return sprites != null
                                && com.openggf.sprites.managers.SpriteManagerInternalAccess.usesNativeScriptedArt(sprites, sprite);
        }
        static TimerManager timers(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.timers : GameServices.timers(); }
        static GameStateManager gameState(AbstractPlayableSprite sprite) {
                NativeCompetitionRoster roster = competitionRoster(sprite);
                int slot = roster != null ? roster.slotOf(sprite) : -1;
                return slot >= 0 ? roster.gameState(slot)
                                : sprite.runtimeServices != null ? sprite.runtimeServices.gameState : GameServices.gameState();
        }
        static GameStateManager gameStateOrNull(AbstractPlayableSprite sprite) {
                NativeCompetitionRoster roster = competitionRoster(sprite);
                int slot = roster != null ? roster.slotOf(sprite) : -1;
                return slot >= 0 ? roster.gameState(slot)
                                : sprite.runtimeServices != null ? sprite.runtimeServices.gameState : GameServices.gameStateOrNull();
        }
        static CollisionSystem collision(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.collision : GameServices.collision(); }
        static CollisionSystem collisionOrNull(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.collision : GameServices.collisionOrNull(); }
        static AudioManager audio(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.audio : GameServices.audio(); }
        static GameRng rng(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.rng : GameServices.rng(); }
        static GameRng rngOrNull(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.rng : GameServices.rngOrNull(); }
        static WaterSystem water(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.water : GameServices.water(); }
        static SpriteManager spritesOrNull(AbstractPlayableSprite sprite) { return sprite.runtimeServices != null ? sprite.runtimeServices.sprites : GameServices.spritesOrNull(); }
        static int gameplayFrameCounter(AbstractPlayableSprite sprite) {
                SpriteManager sprites = spritesOrNull(sprite);
                return sprites != null ? sprites.getFrameCounter() : 0;
        }
}
