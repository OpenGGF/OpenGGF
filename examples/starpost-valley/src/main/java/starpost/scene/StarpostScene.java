package starpost.scene;

import com.openggf.mods.scene.DebuggableScene;
import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;
import com.openggf.mods.scene.SceneRomArt;
import starpost.art.Art;
import starpost.core.Catalog;
import starpost.ui.Text;

/**
 * Starpost Valley's startup scene. It needs the Sonic 3 &amp; Knuckles base game and the
 * player's Sonic 1 ROM (Green Hill); without Sonic 1 it explains what is missing instead.
 * Debug commands for the capture tool are documented on {@link Debug}.
 */
public final class StarpostScene implements ModScene, DebuggableScene {
    private Shell shell;
    private final starpost.realtown.TownSession town;
    private final starpost.realruins.RuinsSession ruins;
    private final starpost.realfest.ActivitySession activities;
    private Shell.ActivityLaunch activityLaunch;
    private Screen activityScreen;
    private void launchActivity(Shell.ActivityLaunch launch) {
        activityLaunch=launch; activityScreen=shell.screen(); actPlay=launch.play();
        returnToAct=false; returnToRuins=false;
        activities.prepare(shell,actPlay,town,launch.kind(),launch.seconds());
        shell.in.consume(); shell.music.parkForAct();
        int x=starpost.realfest.CourseLevel.start(launch.kind());
        shell.ctx.startAct(new com.openggf.mods.scene.ActLaunch(
            new com.openggf.game.ZoneKey.Mod("starpost-valley",launch.kind()),0,
            com.openggf.game.CharacterKey.parsePersisted(shell.game.farmer),java.util.List.of(),
            java.util.OptionalInt.of(x),java.util.OptionalInt.of(128),0,java.util.Map.of()));
    }
    private void resumeActivity(com.openggf.mods.scene.ActResult result) {
        if(activityLaunch==null) throw new IllegalStateException("No suspended activity");
        activities.finish(); var launch=activityLaunch; activityLaunch=null;
        shell.music.parkForAct(); shell.goNow(activityScreen);
        launch.done().accept(result);
        returnToAct=true; shell.in.consume();
    }
    private boolean returnToRuins;
    private int ruinNumber, ruinRings=-1;
    private PlayScreen actPlay;
    private boolean returnToAct;
    private int returnX, returnY, healthRings;

    private void launchTown(PlayScreen play) {
        boolean fresh = !returnToAct || actPlay != play;
        prepareTownAct();
        if (fresh) {
            returnX = starpost.realvalley.TownTerrain.entryX();
            returnY = starpost.realvalley.TownTerrain.entryY(town.layout(), shell.game.farmer);
            healthRings = 0;
        }
        returnToAct = false;
        shell.in.consume();
        shell.music.parkForAct();
        shell.ctx.startAct(new com.openggf.mods.scene.ActLaunch(
            new com.openggf.game.ZoneKey.Mod("starpost-valley", "valley"), 0,
            com.openggf.game.CharacterKey.parsePersisted(shell.game.farmer), java.util.List.of(),
            java.util.OptionalInt.of(returnX), java.util.OptionalInt.of(returnY), healthRings, java.util.Map.of()));
    }

    private void launchRuins(PlayScreen play,int number) {
        if(ruins==null) throw new IllegalStateException("No real Ruins session");
        if(town.game()!=shell.game) {
            starpost.realtown.TownBridge.prepare(town,shell,play);
            town.consumeHandBack();
        }
        boolean retain=returnToRuins && number==ruinNumber;
        actPlay=play;
        returnToAct=false; returnToRuins=false; ruinNumber=number;
        var art=new starpost.ruins.RuinsArt(shell.art, ruins::ticks);
        ruins.attachShell(shell);
        ruins.prepare(shell.game,town,art,number,retain);
        var chamber=ruins.chamber();
        if(ruinRings<0) { ruinRings=starpost.ruins.RuinsRules.carried(shell.game.rings); shell.game.rings-=ruinRings; }
        shell.in.consume(); shell.music.parkForAct();
        shell.ctx.audio().playMusic("s1",starpost.ruins.RuinsRules.music(chamber.band));
        int radius=shell.game.farmer.equals("tails") || shell.game.farmer.equals("knuckles")?15:19;
        shell.ctx.startAct(new com.openggf.mods.scene.ActLaunch(
            new com.openggf.game.ZoneKey.Mod("starpost-valley","ruins"),0,
            com.openggf.game.CharacterKey.parsePersisted(shell.game.farmer),java.util.List.of(),
            java.util.OptionalInt.of(chamber.entryX),java.util.OptionalInt.of(chamber.entryY+starpost.realruins.RuinsLevel.ORIGIN-radius),
            ruinRings,java.util.Map.of("ruins.chamber",Integer.toString(number))));
    }
    private void resumeRuins(com.openggf.mods.scene.ActResult result) {
        String target=ruins.finish(result.reason(),result.rings());
        shell.music.parkForAct(); shell.goNow(actPlay);
        if(result.reason()==com.openggf.game.ActExit.FAINTED || result.reason()==com.openggf.game.ActExit.TIME_UP) {
            ruinRings=-1; returnToAct=false; shell.endActDay(true); return;
        }
        if(target.equals("next") || target.equals("inventory")) {
            ruinRings=result.rings(); returnToRuins=true;
            if(target.equals("next")) ruinNumber=Math.min(40,ruinNumber+1);
            else shell.push(new InventoryMenu());
        } else {
            ruinRings=-1; returnToAct=true;
            if(target.equals("elevator")) actPlay.places.get("ruins").accept(shell);
        }
        shell.in.consume();
    }

    @Override public void resume(SceneContext context, com.openggf.mods.scene.ActResult result) {
        shell.flushPendingSaves();
        if (activities!=null && java.util.List.of("race","hunt","snowboard","lake").contains(result.destination().localName())) { resumeActivity(result); return; }
        if (result.destination().localName().equals("ruins")) { resumeRuins(result); return; }
        if (town == null || actPlay == null) throw new IllegalStateException("No suspended town act");
        town.consumeHandBack();
        healthRings = result.rings();
        var state = result.state();
        String place = state.getOrDefault("town.place", "farm_gate");
        returnX = Integer.parseInt(state.getOrDefault("town.returnX", Integer.toString(returnX)));
        returnY = Integer.parseInt(state.getOrDefault("town.returnY", Integer.toString(returnY)));
        starpost.realtown.TownBridge.resume(town, shell, actPlay,
            new starpost.realtown.TownSession.HandBack(place, state.get("town.event"), returnX, returnY));
        returnToAct = !place.equals("farm_gate") && !place.equals("time_up") && !place.equals("fainted")
            && (ruins == null || !ruins.active()); // A door handler may already have queued the Ruins act.
        shell.in.consume();
    }

    public StarpostScene() { this(null); }
    public StarpostScene(starpost.realtown.TownSession town) { this(town,null); }
    public StarpostScene(starpost.realtown.TownSession town,starpost.realruins.RuinsSession ruins) { this(town,ruins,null); }
    public StarpostScene(starpost.realtown.TownSession town,starpost.realruins.RuinsSession ruins,starpost.realfest.ActivitySession activities) {
        this.town=town; this.ruins=ruins; this.activities=activities;
    }

    /** E1 owner calls this immediately before SceneContext.startAct. */
    public starpost.realtown.TownSession prepareTownAct() {
        if (town == null || !(shell.screen() instanceof PlayScreen play))
            throw new IllegalStateException("Town launch requires the live play screen");
        actPlay = play;
        starpost.realtown.TownBridge.prepare(town, shell, play);
        return town;
    }

    /** E1 owner calls this after returning to the suspended scene, once per exit. */
    public void resumeTownAct() {
        if (town == null || actPlay == null) throw new IllegalStateException("No suspended town act");
        starpost.realtown.TownBridge.resume(town, shell, actPlay, town.consumeHandBack());
    }
    private String failure;
    private starpost.art.AssetFailures artFailures;
    public java.util.List<starpost.art.AssetFailures.Failure> failures() {
        return artFailures == null ? java.util.List.of() : artFailures.failures();
    }

    @Override
    public void enter(SceneContext ctx) {
        if (artFailures != null) throw new IllegalStateException("Scene was already entered");
        artFailures = new starpost.art.AssetFailures(ctx.ownerModId(), ctx::ticks);
        prepareArt(ctx);
    }

    private void prepareArt(SceneContext ctx) {
        var source = ctx.art(); // Context access remains outside expected asset-load catches.
        String owner = ctx.ownerModId();
        Art art = artFailures.load("scene:required-art", () -> {
            SceneRomArt s1 = starpost.art.AssetFailures.requireRom(source.rom("s1"), "s1");
            SceneRomArt s3k = starpost.art.AssetFailures.requireRom(source.rom(), "s3k");
            return new Art(s1, s3k, ctx::ticks, owner);
        });
        if (art == null) {
            var status = artFailures.failures().getLast();
            failure = status.kind() == starpost.art.AssetFailures.Kind.OPTIONAL_ROM_MISSING
                ? "scene.error.rom_missing"
                : "scene.error.art_failed";
            return;
        }
        failure = null;
        shell = new Shell(ctx, art, new Catalog());
        shell.activityAct = activities==null?null:this::launchActivity;
        shell.townAct = town == null ? null : this::launchTown;
        shell.ruinsAct = ruins == null ? null : this::launchRuins;
        shell.goNow(new TitleScreen());
    }

    @Override
    public void update(SceneContext ctx) {
        if (failure != null) {
            if (ctx.buttonPressed(SceneButtons.START)) {
                ctx.exitToGameTitle();
            } else {
                prepareArt(ctx);
            }
            return;
        }
        if (shell.screen() instanceof TitleScreen) {
            // A quit from an act's inventory abandons the suspended trip and its unbanked rings.
            returnToRuins = returnToAct = false;
            ruinRings = -1;
            actPlay = null;
        }
        if(returnToRuins && shell.screen()==actPlay && !shell.hasOverlay() && !shell.transitioning()) {
            launchRuins(actPlay,ruinNumber); return;
        }
        if (returnToAct && shell.screen() == actPlay && !shell.hasOverlay() && !shell.transitioning()) {
            launchTown(actPlay);
            return;
        }
        shell.update();
    }

    @Override
    public void draw(SceneContext ctx, SceneCanvas canvas) {
        if (failure != null) {
            var m = ctx.messages();
            canvas.clear(0x000000);
            Text.centred(canvas, m.text(failure), 96, Text.WHITE);
            Text.centred(canvas, m.text("scene.error.retry_hint"), 112, Text.GREY);
            Text.centred(canvas, m.text("scene.error.exit_hint"), 136, Text.GREY);
            return;
        }
        shell.draw(canvas);
    }

    @Override
    public void exit(SceneContext ctx) {
        try {
            if (shell != null) {
                try {
                    shell.flushPendingSaves();
                } finally {
                    try {
                        shell.music.close();
                    } finally {
                        if (shell.art != null) shell.art.close();
                    }
                }
            }
        } finally {
            if (artFailures != null) artFailures.close();
        }
    }

    @Override
    public boolean debugJump(String command) {
        if (shell == null) return false;
        if (command.equals("town enter")) {
            if (!(shell.screen() instanceof PlayScreen play)) return false;
            launchTown(play); return true;
        }
        return Debug.apply(shell, command);
    }
}
