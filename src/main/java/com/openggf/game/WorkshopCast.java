package com.openggf.game;

import com.openggf.game.coop.CoopLobby;
import com.openggf.game.workshop.CharacterLibrary;
import com.openggf.game.workshop.WorkshopLaunch;

import java.io.IOException;
import java.util.ArrayList;
import java.util.logging.Logger;

/** Read the private library once when the local join screen opens. */
final class WorkshopCast {
    private static final Logger LOG = Logger.getLogger(WorkshopCast.class.getName());

    private WorkshopCast() { }

    static CoopLobby open(GameId game, String title, CharacterLibrary library) {
        var stock = CoopLobby.stockChoices(game.code());
        var choices = new ArrayList<>(stock);
        try {
            for (var entry : library.list().entries()) {
                var design = entry.design();
                var key = design.moves().character();
                if (stock.stream().noneMatch(c -> key.equals(c.character()))) continue;
                try {
                    var seat = WorkshopLaunch.seat(design);
                    choices.add(new CoopLobby.Choice(key, design.name(), seat.look(), null));
                } catch (IOException tooLarge) {
                    LOG.warning("Cannot encode a saved character for local play");
                }
            }
        } catch (IOException | SecurityException unavailable) {
            LOG.warning("Cannot read the character library for local play");
        }
        return new CoopLobby(game, title, choices);
    }
}
