package com.openggf.editor.project;

import com.openggf.editor.stamp.ReadyPieces;
import com.openggf.editor.terrain.ExampleAct;
import com.openggf.editor.terrain.GroundKit;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.internal.ReadyMadePieces;
import com.openggf.game.internal.ReadyMadePieces.Place;
import com.openggf.game.modzone.ModZoneStockObjects;
import com.openggf.level.Level;
import com.openggf.level.LevelObjectArt;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * What the game's own acts have to teach a project made with their art: how the ground of its zone
 * fits together, and pieces of it that are ready to be placed.
 */
record ZoneLessons(Source source, ExampleAct example, CompletableFuture<GroundKit> ground, ReadyPieces pieces) {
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

    static List<Place> places(GameModule module, int zone, int act) {
        var shelf = module.getGameService(ReadyMadePieces.class);
        return shelf == null ? List.of() : shelf.places(zone, act);
    }

    /** Reads the acts that hold pieces for this one first: the project's own act has to be the one that stays loaded. */
    static Taught learn(GameModule module, Source source, Acts acts) throws IOException {
        List<Place> places = places(module, source.zone(), source.act());
        var pieces = new ReadyPieces.Collector(module, source.zone(), places);
        for (int act : places.stream().mapToInt(Place::act).filter(act -> act != source.act()).distinct().toArray()) pieces.read(act, art(module, acts.load(act)));
        Level own = acts.load(source.act()), art = art(module, own);
        pieces.read(source.act(), art);
        var example = new ExampleAct(art, ModZoneStockObjects.of(module)::groundMayUse);
        // Studied while the project opens, so that the ground brush is ready when it is picked up.
        return new Taught(own, new ZoneLessons(source, example, CompletableFuture.supplyAsync(() -> GroundKit.learn(example, module, source.zone(), source.act())), pieces.pieces()));
    }

    /** An act in the art its projects are made with, which is not always what it shows while it starts. */
    private static Level art(GameModule module, Level act) throws IOException {
        return LevelObjectArt.authoringLibrary(act, module.getObjectArtProvider());
    }
}
