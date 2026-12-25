package paradise;

import com.openggf.game.GameModule;
import com.openggf.game.patch.*;
import com.openggf.level.objects.mod.NativeSpringRecipe;
import com.openggf.level.objects.mod.NativeSprings;
import com.openggf.level.objects.mod.SpringSideEntry;
import com.openggf.mods.ModMessages;
import com.openggf.mods.code.GgfMod;
import com.openggf.mods.code.ModContext;
import java.util.List;
import java.util.Set;
import paradise.ui.GolfMessages;

/** ROM-backed Sonic 2 Mini Golf creator entry point. */
public final class PuttPuttParadiseMod implements GgfMod {
    @Override public void register(ModContext context) {
        ModMessages messages = context.messages();
        context.registerObject("up-spring", NativeSprings.factory(
                NativeSpringRecipe.up(SpringSideEntry.ROLLING_APPROACH_PRESERVE_MOMENTUM)));
        context.registerServiceBundle("golf", () -> {
            var mode = new paradise.GolfMode(messages);
            return com.openggf.game.GameServiceBundle.builder().service(paradise.GolfMode.class, mode)
                    .frameController("mode", mode).build();
        });
        context.decodedLevelPatch("course", com.openggf.level.LevelPatch.empty()
                .select(spawn -> spawn.objectId() == 0x0D || spawn.objectId() == 0x3E).remove()
                .select(spawn -> spawn.objectKey() == null && spawn.objectId() == 0x41
                        && ((spawn.subtype() >> 3) & 0xE) == 0).bind("up-spring"));
        context.registerGamePatch(new Patch(messages));
    }

    public static final class Patch implements GamePatch {
        private final ModMessages messages;

        public Patch() { this(GolfMessages.fallback()); }
        public Patch(ModMessages messages) { this.messages = messages == null ? GolfMessages.fallback() : messages; }

        @Override public String id() { return "putt-putt-paradise:golf"; }
        @Override public String displayName() { return messages.text("mod.name"); }
        @Override public String baseGameId() { return "s2"; }
        @Override public boolean activatesFor(GameplayLaunchRequest request) {
            return request.gameId().equals("s2")
                    && (request.mainCharacter().equals("sonic") || request.mainCharacter().equals("tails"));
        }
        @Override public Set<LogicalRom> romPrerequisites() { return Set.of(LogicalRom.S2); }
        @Override public List<String> providedMainCharacters() { return List.of(); }
        @Override public GameModule apply(GameModule base, PatchContext context) {
            return new GolfModule(base, context == null ? null : context.configService(), messages);
        }
    }
}
