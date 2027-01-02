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
import com.openggf.sprites.art.UprightHangArt;
import com.openggf.sprites.render.PlayerResidentBanks;
import com.openggf.timer.TimerManager;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;

import java.util.OptionalInt;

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
        /** The level's music policy can preserve a fight even when the general boss flag has cleared. */
        static OptionalInt musicAfterInvincibility(AbstractPlayableSprite sprite, int levelMusic) {
                boolean bossActive = bossOwnsMusic(sprite);
                if (levelEventsOrNull(sprite) instanceof com.openggf.game.internal.PowerUpMusic music) {
                        return music.afterInvincibility(sprite, levelMusic, bossActive);
                }
                return bossActive ? OptionalInt.empty() : OptionalInt.of(levelMusic);
        }
        static LevelState levelState(LevelManager levelManager) {
                return levelManager != null ? levelManager.getLevelGamestate() : null;
        }
        static LevelState levelState(AbstractPlayableSprite sprite) {
                NativeCompetitionRoster roster = competitionRoster(sprite);
                int slot = roster != null ? roster.slotOf(sprite) : -1;
                if (slot >= 0) return roster.levelState(slot);
                var level = levelOrNull(sprite);
                var coop = level == null ? null : com.openggf.game.coop.CoopRoster.from(level.getWorldSession());
                return coop == null ? levelState(level) : coop.levelState(sprite, levelState(level));
        }
        static int resolveAnimationId(GameModule module, CanonicalAnimation animation) {
                return module != null ? module.resolveAnimationId(animation) : -1;
        }
        static int translateAnimationId(AbstractPlayableSprite sprite, com.openggf.game.AnimationId animationId) {
                var donation = sprite.currentCrossGameFeatures();
                if (!usesDonorNumbering(sprite, donation) || animationId.toCanonical() == null) {
                        return animationId.id();
                }
                int resolved = resolveAnimationId(sprite, animationId.toCanonical());
                return resolved >= 0 ? resolved : animationId.id();
        }
        /** Gameplay animation IDs and stored poses keep their numbering when a script lends host art. */
        private static boolean usesDonorNumbering(AbstractPlayableSprite sprite,
                                                  CrossGameFeatureProvider donation) {
                if (donation == null || !donation.isActive() || isNativeScriptedActor(sprite)) {
                        return false;
                }
                var character = sprite.characterKey();
                // Mod/custom character sheets are bound to the host's numbering, never the donor's.
                return character != null && character.isBuiltin()
                        && CrossGameFeatureInternalAccess.suppliesCharacter(donation, character);
        }
        /** Resolve the gameplay animation ID independently of temporary mapping art. */
        static int resolveAnimationId(AbstractPlayableSprite sprite, CanonicalAnimation animation) {
                var donation = sprite.currentCrossGameFeatures();
                if (usesDonorNumbering(sprite, donation)) {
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
        private static boolean isNativeScriptedActor(AbstractPlayableSprite sprite) {
                var sprites = sprite.currentSpriteManagerOrNull();
                return sprites != null
                                && SpriteManagerInternalAccess.usesNativeScriptedArt(sprites, sprite);
        }

        /**
         * Translates a host-numbered raw mapping frame (e.g. an S3K vine or gimmick pose) into the
         * nearest existing frame on a borrowed donor's sheet, without mutating gameplay mappingFrame.
         * Frame 0 (MS_Null / fr_Null) stays blank, and native / creator sheets pass through untouched.
         */
        static int resolveDrawnMappingFrame(AbstractPlayableSprite sprite, int requestedFrame) {
                if (requestedFrame == 0) {
                        return 0;
                }
                var donation = sprite.currentCrossGameFeatures();
                if (!usesDonorNumbering(sprite, donation)) {
                        return requestedFrame;
                }
                // The binding keeps the host sheet through the release pose, even
                // after donor scripts resume. Its literal mappings need no translation.
                var sprites = sprite.currentSpriteManagerOrNull();
                if (sprites != null && SpriteManagerInternalAccess.hasBorrowedNativePlayerArt(sprites, sprite)) {
                        return TailsCarryController.mappingOnPickup(sprite, requestedFrame);
                }
                var renderer = sprite.getSpriteRenderer();
                boolean missingOrEmpty = isFrameEmpty(renderer, requestedFrame);
                if (!sprite.objectMappingFrameControl && !missingOrEmpty) {
                        return scriptedGripFrame(sprite, donation, requestedFrame);
                }
                var pose = hostNativeFramePose(sprite, requestedFrame);
                if (pose != null) {
                        int hanging = uprightHangFrame(renderer, pose);
                        if (hanging > 0) {
                                return hanging;
                        }
                        // Horizontal twirl gimmicks (CNZ cylinder, HCZ column, LBZ cup, MGZ loop,
                        // DEZ teleporter) have a 5-frame horizontal float twirl in earlier donors.
                        CanonicalAnimation canonical = pose.key().startsWith("twist/")
                                ? CanonicalAnimation.FLOAT2
                                : pose.fallback();
                        int picked = pickScriptFrame(sprite, renderer, canonical, parsePoseStep(pose.key()));
                        if (picked > 0) {
                                return picked;
                        }
                } else if (!missingOrEmpty) {
                        return requestedFrame;
                }
                int waitFrame = pickScriptFrame(sprite, renderer, CanonicalAnimation.WAIT, 0);
                if (waitFrame > 0) {
                        return waitFrame;
                }
                int first = firstNonEmptyFrame(renderer);
                return first > 0 ? first : requestedFrame;
        }

        /** A raw frame a host object writes once: the same pose on the donor's sheet while one dresses this player. */
        static int hostPoseFrame(AbstractPlayableSprite sprite, int hostFrame) {
                if (!usesDonorNumbering(sprite, sprite.currentCrossGameFeatures())) {
                        return hostFrame;
                }
                var pose = hostNativeFramePose(sprite, hostFrame);
                if (pose == null) {
                        return hostFrame;
                }
                int frame = pickScriptFrame(sprite, sprite.getSpriteRenderer(), pose.fallback(), parsePoseStep(pose.key()));
                return frame > 0 ? frame : hostFrame;
        }

        /**
         * The pole uses the rebuilt HANG family. HANG2 falls back to the donor's original
         * script with the same pictures. Keep both animation numbers and the raw mapping
         * (also sampled by ghosts), and leave object-owned poses such as Tails carry alone.
         */
        private static int scriptedGripFrame(AbstractPlayableSprite sprite, CrossGameFeatureProvider donation,
                        int requestedFrame) {
                var renderer = sprite.getSpriteRenderer();
                if (renderer == null || sprite.isObjectMappingFrameControl()
                                || !com.openggf.game.CharacterKey.SONIC.equals(sprite.characterKey())) {
                        return requestedFrame;
                }
                var frames = PlayerResidentBanks.presentationArt(renderer).mappingFrames();
                if (UprightHangArt.hanging(frames, 0) < 0) return requestedFrame;
                // Sonic 2's sheet already hangs him from above.
                if (donation.resolveFamilyAnimation(CanonicalAnimation.HANG2) >= 0) return requestedFrame;
                int grip = donation.resolveDonatedAnimation(CanonicalAnimation.HANG2);
                var scripts = sprite.getAnimationSet();
                var script = scripts == null ? null : scripts.getScript(grip);
                int phase = script == null ? -1 : script.frames().indexOf(requestedFrame);
                if (phase < 0 || grip == donation.resolveDonatedAnimation(CanonicalAnimation.HANG)) {
                        return requestedFrame;
                }
                // A jump or a hit changes the animation after Animate has run. The last script
                // still owns the mapping until the next tick.
                if (sprite.getAnimationId() != grip && (sprite.getAnimationManager() == null
                                || sprite.getAnimationManager().captureRewindState().lastAnimationId() != grip)) {
                        return requestedFrame;
                }
                int ahead = handleIsAhead(sprite) ? UprightHangArt.hangingAhead(frames, phase) : -1;
                return ahead >= 0 ? ahead : UprightHangArt.hanging(frames, phase);
        }

        /** Whether the object holding this player reports its handle in front of him, not over his head. */
        private static boolean handleIsAhead(AbstractPlayableSprite sprite) {
                var level = sprite.isObjectControlled() ? sprite.currentLevelManagerIfAvailable() : null;
                if (level == null || level.getObjectManager() == null) return false;
                for (var object : level.getObjectManager().getActiveObjects()) {
                        if (object instanceof com.openggf.level.objects.observe.AttachmentSource source) {
                                var hold = source.attachmentOf(sprite);
                                if (hold.isPresent()) {
                                        int dx = (short) (hold.get().anchorX() - sprite.getCentreX());
                                        return sprite.getRenderHFlip() ? dx < 0 : dx > 0;
                                }
                        }
                }
                return false;
        }

        /** Poses held from above or below. A vertical pole keeps the donor's sideways grip. */
        private static int uprightHangFrame(com.openggf.sprites.render.PlayerSpriteRenderer renderer,
                        com.openggf.game.DonorCapabilities.NativeFramePose pose) {
                if (renderer == null || pose.fallback() != CanonicalAnimation.HANG) {
                        return -1;
                }
                var frames = com.openggf.sprites.render.PlayerResidentBanks.presentationArt(renderer).mappingFrames();
                int step = parsePoseStep(pose.key());
                return switch (pose.key().substring(0, pose.key().indexOf('/') + 1)) {
                        case "swing/" -> com.openggf.sprites.art.UprightHangArt.swinging(frames, step);
                        // $65-$67 cross the top of the belt or axle, hands down (byte_44572).
                        case "bar/" -> step >= 2 && step <= 4
                                        ? com.openggf.sprites.art.UprightHangArt.swinging(frames, 4)
                                        : com.openggf.sprites.art.UprightHangArt.hanging(frames, step);
                        case "hang/" -> pose.key().equals("hang/crane") ? -1
                                        : com.openggf.sprites.art.UprightHangArt.hanging(frames, step);
                        case "chain/", "bar-end/", "parachute/" ->
                                        com.openggf.sprites.art.UprightHangArt.hanging(frames, step);
                        default -> -1;
                };
        }

        private static com.openggf.game.DonorCapabilities.NativeFramePose hostNativeFramePose(
                        AbstractPlayableSprite sprite, int hostFrame) {
                GameModule host = sprite.currentGameModule();
                if (host == null) {
                        return null;
                }
                var caps = host.getDonorCapabilities();
                if (caps == null) {
                        return null;
                }
                var character = sprite.characterKey();
                if (com.openggf.game.CharacterKey.TAILS.equals(character)) {
                        caps = caps.forPlayableCharacter(com.openggf.game.PlayerCharacter.TAILS_ALONE);
                } else if (com.openggf.game.CharacterKey.KNUCKLES.equals(character)) {
                        caps = caps.forPlayableCharacter(com.openggf.game.PlayerCharacter.KNUCKLES);
                }
                return caps.getNativeFramePoses().get(hostFrame);
        }

        private static int parsePoseStep(String key) {
                int slash = key.lastIndexOf('/');
                if (slash < 0 || slash + 1 >= key.length()) {
                        return 0;
                }
                int value = 0;
                for (int i = slash + 1; i < key.length(); i++) {
                        char ch = key.charAt(i);
                        if (ch < '0' || ch > '9') {
                                return 0;
                        }
                        value = value * 10 + (ch - '0');
                }
                return value;
        }

        private static boolean isFrameEmpty(com.openggf.sprites.render.PlayerSpriteRenderer renderer, int frameIndex) {
                if (renderer == null) {
                        return false;
                }
                var frames = com.openggf.sprites.render.PlayerResidentBanks.presentationArt(renderer).mappingFrames();
                return frameIndex < 0 || frameIndex >= frames.size() || frames.get(frameIndex).pieces().isEmpty();
        }

        private static int pickScriptFrame(AbstractPlayableSprite sprite,
                        com.openggf.sprites.render.PlayerSpriteRenderer renderer,
                        CanonicalAnimation canonical, int step) {
                var scripts = sprite.getAnimationSet();
                if (scripts == null || canonical == null) {
                        return -1;
                }
                int animId = resolveAnimationId(sprite, canonical);
                if (animId < 0) {
                        return -1;
                }
                var script = scripts.getScript(animId);
                if (script == null) {
                        return -1;
                }
                var frames = script.frames();
                int count = 0;
                for (int i = 0; i < frames.size(); i++) {
                        int f = frames.get(i);
                        if (f > 0 && !isFrameEmpty(renderer, f)) {
                                count++;
                        }
                }
                if (count == 0) {
                        return -1;
                }
                int target = Math.floorMod(step, count);
                int seen = 0;
                for (int i = 0; i < frames.size(); i++) {
                        int f = frames.get(i);
                        if (f > 0 && !isFrameEmpty(renderer, f)) {
                                if (seen == target) {
                                        return f;
                                }
                                seen++;
                        }
                }
                return -1;
        }

        private static int firstNonEmptyFrame(com.openggf.sprites.render.PlayerSpriteRenderer renderer) {
                if (renderer == null) {
                        return -1;
                }
                var frames = com.openggf.sprites.render.PlayerResidentBanks.presentationArt(renderer).mappingFrames();
                for (int i = 1; i < frames.size(); i++) {
                        if (!frames.get(i).pieces().isEmpty()) {
                                return i;
                        }
                }
                return -1;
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
