package com.openggf.mods.mutators;

import com.openggf.control.InputHandler;
import com.openggf.game.GameId;
import com.openggf.game.MenuFeedback;
import com.openggf.game.mutators.MutatorSetupPage;
import com.openggf.graphics.PixelFont;

import java.util.Set;
import java.util.function.BooleanSupplier;

/** The Game Setup editor owns requests only. The next world admits them at launch. */
public final class MutatorSetup implements MutatorSetupPage {
    private final MutatorSettings settings;
    private final MutatorSessionState state;
    private final MutatorSupportProfile support;
    private MutatorConfigurationScreen screen;
    private boolean unsaved;

    public MutatorSetup(GameId game, MutatorCatalog catalog, BooleanSupplier donorActive) {
        support = CartridgeMutatorSupport.forGame(game, donorActive);
        settings = new MutatorSettings(game.code(), catalog.definitions());
        state = new MutatorSessionState(1, catalog.definitions(),
                support == null ? Set.of() : support.capabilities(0, 0),
                catalog.faults(), catalog.faults()::isOwnerAvailable, settings.requested());
        settings.attach(state);
    }

    @Override public long enabledCount() {
        return state.requested().values().stream().filter(MutatorSessionState.Configuration::enabled).count();
    }

    @Override public void open() {
        screen = new MutatorConfigurationScreen(this, state, support, cue -> MenuFeedback.emit(switch (cue) {
            case NAVIGATE -> MenuFeedback.Cue.NAVIGATE;
            case CONFIRM, START -> MenuFeedback.Cue.CONFIRM;
            case ERROR -> MenuFeedback.Cue.ERROR;
        }));
    }

    @Override public boolean isOpen() { return screen != null; }

    @Override public void update(InputHandler input) {
        screen.update(input);
        if (!screen.isActive()) screen = null;
    }

    @Override public void render(PixelFont font, int width) { screen.drawSetup(font, width); }

    String saveError() { return settings.error; }

    boolean save() {
        unsaved = !settings.save(state);
        return !unsaved;
    }

    boolean canLeave() { return !unsaved || save(); }

    @Override public void close() {
        screen = null;
        state.close();
    }
}
