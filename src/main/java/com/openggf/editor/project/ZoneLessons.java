package com.openggf.editor.project;

import com.openggf.editor.terrain.ExampleAct;
import com.openggf.editor.terrain.GroundKit;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.modzone.ModZoneStockObjects;
import com.openggf.level.Level;
import com.openggf.level.LevelObjectArt;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/** What the game's own act has to teach a project made with its art: how the ground of its zone fits together. */
record ZoneLessons(Source source, ExampleAct example, CompletableFuture<GroundKit> ground) {
    /** The act the art of a project comes from. */
    record Source(GameId game, int zone, int act) { }

    interface Acts { Level load(int act) throws IOException; }

    /** Whether they hold for a project: another release of the game may draw the same act with other tiles. */
    boolean about(EditorProjectDocument project) {
        var made = project.metadata();
        return source.equals(new Source(made.gameId(), made.sourceZone(), made.sourceAct())) && example.drawnLike(project.level());
    }

    /** The act a project takes its art from, with what was learned on the way to it. */
    record Taught(Level level, ZoneLessons lessons) { }

    static Taught learn(GameModule module, Source source, Acts acts) throws IOException {
        Level own = acts.load(source.act());
        // An act in the art its projects are made with, which is not always what it shows while it starts.
        var example = new ExampleAct(LevelObjectArt.authoringLibrary(own, module.getObjectArtProvider()), ModZoneStockObjects.of(module)::groundMayUse);
        // Studied while the project opens, so that the ground brush is ready when it is picked up.
        return new Taught(own, new ZoneLessons(source, example, CompletableFuture.supplyAsync(() -> GroundKit.learn(example))));
    }
}
