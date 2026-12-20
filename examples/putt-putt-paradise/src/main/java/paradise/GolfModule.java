package paradise;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModule;
import com.openggf.game.LevelEventProvider;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.level.Level;
import com.openggf.mods.ModMessages;
import paradise.ui.GolfMenu;
import paradise.ui.GolfMessages;

/** Leaves level geometry, objects, art and collision sourced from the S2 ROM. */
public final class GolfModule extends DelegatingGameModule {
    private final SonicConfigurationService config;
    private final ModMessages messages;
    private GolfMenu menu;

    public GolfModule(GameModule base) {
        this(base, null, GolfMessages.fallback());
    }

    public GolfModule(GameModule base, SonicConfigurationService config) {
        this(base, config, GolfMessages.fallback());
    }

    public GolfModule(GameModule base, SonicConfigurationService config, ModMessages messages) {
        super(base, "putt-putt-paradise:golf");
        this.config = config;
        this.messages = messages == null ? GolfMessages.fallback() : messages;
    }

    private GolfMode mode() {
        return java.util.Objects.requireNonNull(base().getGameService(GolfMode.class), "registered golf mode");
    }

    @Override public String requiredDisplayAspect() {
        return menu == null || menu.getSelection() == null ? null : menu.getSelection().viewport().configName();
    }
    @Override public boolean supportsSidekick() { return false; }
    @Override public boolean suppressesLevelSelect() { return true; }
    @Override public TitleScreenProvider getTitleScreenProvider() {
        if (menu == null) menu = GolfMenu.create(selection -> {
            if (config != null) {
                config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, selection.playerOne().code());
                config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            }
            mode().configure(selection);
        }, new paradise.ui.GolfTitleArt(), GolfSounds::menu, messages);
        return menu;
    }
    @Override public Level transformDecodedLevel(Level original) {
        if (original.getZoneIndex() != 0) throw new IllegalArgumentException("Golf supports Emerald Hill only");
        // S2 Object Index: Obj0D signpost and Obj3E egg prison are the ROM end markers.
        // Their placement coordinates define the gate; no camera/boss-derived guess is used.
        var endpoint = original.getObjects().stream().filter(s -> s.objectId() == 0x0D || s.objectId() == 0x3E)
                .max(java.util.Comparator.comparingInt(com.openggf.level.objects.ObjectSpawn::x)).orElseThrow(
                        () -> new IllegalStateException("ROM course has no end marker"));
        mode().finishGate(endpoint.x(), endpoint.y());
        return super.transformDecodedLevel(original);
    }

    private final LevelEventProvider courseEvents = new LevelEventProvider() {
        @Override public void initLevel(int zone, int act) { }
        @Override public void update() { }
    };
    @Override public LevelEventProvider getLevelEventProvider() { return courseEvents; }
}
