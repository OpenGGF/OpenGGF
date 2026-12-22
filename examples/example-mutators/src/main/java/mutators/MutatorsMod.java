package mutators;

import com.openggf.game.*;
import com.openggf.game.patch.*;
import com.openggf.mods.ModMessages;
import com.openggf.mods.code.*;
import com.openggf.mods.mutators.*;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Boot preparation and per-launch presentation only; no globals or creator world mutation callback. */
public final class MutatorsMod implements GgfMod {
    @Override public void register(ModContext context) {
        ModMessages messages = context.messages();
        context.registerMutator(Gravity.definition());
        context.registerMutator(Ringfall.definition());
        context.registerMutator(BigHead.definition());
        context.registerMutator(Stealth.definition());
        context.registerMutator(NoPowerups.definition());
        context.registerMutator(LevelFilters.checkpoints());
        context.registerMutator(LevelFilters.rings());
        context.registerMutator(GameSpeed.definition());
        context.registerMutator(LevelFilters.specialStages());
        context.registerMutator(LevelFilters.bonusStages());
        context.registerMutator(ViolentExplosions.definition());
        context.registerMutator(HomingAttack.definition());
        context.registerMutator(BetaFlight.definition());
        context.registerMutator(StartingState.rings());
        context.registerMutator(StartingState.time());
        context.registerMutator(StartingState.score());
        context.registerMutator(StartingState.lives());
        context.registerMutator(HungryForRings.definition());
        for (String game : List.of("s1", "s2", "s3k", "scd")) context.registerGamePatch(new Patch(game, messages));
    }
    public static final class Patch implements GamePatch {
        private final NativeLabProfile profile;
        private final ModMessages messages;
        public Patch() { this("s2", null); }
        public Patch(String game) { this(game, null); }
        public Patch(String game, ModMessages messages) {
            this.messages = messages;
            this.profile = new NativeLabProfile(game, () -> false, messages);
        }
        @Override public String id() { return profile.patchId(); }
        @Override public String displayName() {
            return messages == null
                    ? "Mutator Lab / " + profile.gameTitle()
                    : messages.text("lab.patch.display_name", Map.of("game", profile.gameTitle()));
        }
        @Override public String baseGameId() { return profile.game(); }
        @Override public boolean activatesFor(GameplayLaunchRequest request) {
            return request.gameId().equals(profile.game()) && profile.supportsNativeCharacter(request.mainCharacter());
        }
        @Override public Set<LogicalRom> romPrerequisites() {
            return switch (profile.game()) {
                case "s1" -> Set.of(LogicalRom.S1);
                case "s2" -> Set.of(LogicalRom.S2);
                case "scd" -> Set.of(); // The native host opens and verifies the disc.
                default -> Set.of(LogicalRom.S3K);
            };
        }
        @Override public List<String> providedMainCharacters() { return List.of(); }
        @Override public GameModule apply(GameModule base, PatchContext context) { return new Module(base, context, messages); }
    }
    public static final class Module extends DelegatingGameModule {
        private MutatorConfigurationScreen screen;
        private final NativeLabProfile support;
        private final ModMessages messages;
        public Module(GameModule base, PatchContext context) { this(base, context, null); }
        public Module(GameModule base, PatchContext context, ModMessages messages) {
            super(base,new NativeLabProfile(base.getGameId().code()).patchId());
            this.messages = messages;
            var config = java.util.Objects.requireNonNull(context, "Patch context").configService();
            support = new NativeLabProfile(base.getGameId().code(), () -> config.getBoolean(
                    com.openggf.configuration.SonicConfiguration.CROSS_GAME_FEATURES_ENABLED), messages);
        }
        private MutatorConfigurationScreen screen() {
            if(screen==null) {
                String title = messages == null ? "MUTATOR LAB" : messages.text("lab.screen.title");
                if (title.length() > 28) title = title.substring(0, 28);
                screen=MutatorConfigurationScreen.forCurrentWorld(title,
                        super.getTitleScreenProvider(),support.cueId(MutatorConfigurationScreen.Cue.NAVIGATE),
                        support.cueId(MutatorConfigurationScreen.Cue.CONFIRM),
                        support.cueId(MutatorConfigurationScreen.Cue.START),support.cueId(MutatorConfigurationScreen.Cue.ERROR));
            }
            return screen;
        }
        @Override public TitleScreenProvider getTitleScreenProvider() { return screen(); }
        /** The Lab's Start opens a fresh challenge; it never selects a stock save slot. */
        @Override public DataSelectProvider getDataSelectProvider() { return null; }
        @Override public boolean suppressesLevelSelect() { return true; }
        @Override public <T> T getGameService(Class<T> type) {
            if(type==LevelInputOverlay.class) return type.cast(screen());
            if(type==MutatorSupportProfile.class) return type.cast(support);
            return super.getGameService(type);
        }
    }
}
