package com.openggf.game.internal;

import com.openggf.game.GameModule;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.workshop.WorkshopLaunch;

/** Supplies the frozen designs to presentation owners. Native type checks must
 * still see the same module (including any co-op or patch rules) as before. */
public final class CharacterPresentationModule extends DelegatingGameModule {
    private final WorkshopLaunch designs;

    public CharacterPresentationModule(GameModule module, WorkshopLaunch designs) {
        super(module, "engine:character-workshop");
        this.designs = designs;
    }

    @Override public <T> T getGameService(Class<T> type) {
        return type == WorkshopLaunch.class ? type.cast(designs) : super.getGameService(type);
    }

    public static GameModule gameplayModule(GameModule module) {
        return module instanceof CharacterPresentationModule presentation ? presentation.base() : module;
    }
}
