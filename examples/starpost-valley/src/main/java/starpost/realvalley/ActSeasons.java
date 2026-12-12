package starpost.realvalley;

import com.openggf.game.modzone.*;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.palette.PaletteWrite;
import com.openggf.game.render.*;
import com.openggf.level.Palette;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import starpost.art.Tone;
import starpost.core.Game;
import starpost.realtown.LevelPictureCanvas;
import starpost.scene.WorldWeather;

/** Seasons own only the encoder's terrain claims; characters, HUD and Ruins retain their palettes. */
public final class ActSeasons {
    private Game game;
    private boolean nightShade;
    private PaletteOwnershipRegistry registry;
    private final starpost.realtown.ActLayers layers = new starpost.realtown.ActLayers();
    private final Map<String,List<ModPaletteClaim>> sources = new HashMap<>();

    /** The admitted native director supplies its live dependency, never a global engine lookup. */
    public void bind(PaletteOwnershipRegistry registry, Game game) {
        this.registry = registry; this.game = game;
    }

    /** Darken this act with the farm's night shade (NightShade): the town and valley, not activities. */
    public void shadeAtNight(boolean shade) { nightShade = shade; }

    /** The admitted director's scenery and overlay for this act; cleared whenever a new act runtime starts. */
    public starpost.realtown.ActLayers layers() { return layers; }

    /** Load-time ROM colours, before any seasonal writes. Never sample the already tinted live palette. */
    public void remember(String zone, List<ModPaletteClaim> claims) {
        sources.put(zone, List.copyOf(claims));
    }

    public ModZoneRuntimeServices create(ModZoneRuntimeContext context) {
        List<ModPaletteClaim> claims = sources.getOrDefault(context.destination().localName(), List.of());
        registry = null; game = null; nightShade = false; layers.clear();
        var images = LevelPictureCanvas.cache();
        return ModZoneRuntimeServices.builder()
            .paletteAnimation(() -> {
                Game current = game;
                if (current != null && registry != null) submit(registry, claims, current);
            })
            // The aurora is sky: in front of the background, behind the terrain.
            .renderEffect(new SpecialRenderEffect() {
                public SpecialRenderEffectStage stage() { return SpecialRenderEffectStage.AFTER_BACKGROUND; }
                public void render(SpecialRenderEffectContext frame) {
                    Game current = game;
                    if (current == null) return;
                    WorldWeather.drawSky(current, frame.frameCounter(),
                        LevelPictureCanvas.level(frame.graphicsManager(), images));
                }
            })
            .renderEffect(layers.sceneryEffect())
            .renderEffect(new SpecialRenderEffect() {
                public SpecialRenderEffectStage stage() { return SpecialRenderEffectStage.AFTER_SPRITES; }
                public void render(SpecialRenderEffectContext frame) {
                    Game current = game;
                    if (current == null) return;
                    var canvas = LevelPictureCanvas.level(frame.graphicsManager(), images);
                    WorldWeather.drawWeather(current, frame.frameCounter(), canvas, canvas.worldX(), canvas.worldY());
                    // Night's partial fade: over terrain, sprites and weather, under the overlay's HUD.
                    int shade = nightShade ? starpost.core.NightShade.alpha(current.calendar) : 0;
                    if (shade > 0) canvas.fill(0, 0, canvas.width(), canvas.height(), shade << 24);
                }
            })
            // The director's HUD and dialogue, over the weather and every sprite.
            .renderEffect(layers.overlayEffect()).build();
    }

    /** Stateless per-frame derivation makes restored calendar/weather authoritative immediately. */
    public static void submit(PaletteOwnershipRegistry registry, List<ModPaletteClaim> claims, Game game) {
        Tone tone = new Tone(game.calendar.season());
        float dusk = starpost.core.Daylight.dusk(game.calendar), night = starpost.core.Daylight.night(game.calendar);
        for (ModPaletteClaim claim : claims) {
            int word = colour(claim.segaColor(), tone, dusk, night, game.raining);
            registry.submit(PaletteWrite.normal("starpost-valley:seasons", 20, claim.line(), claim.color(),
                new byte[] {(byte)(word >>> 8), (byte)word}));
        }
    }

    /** One palette word at a single light (0 day, 1 sunset, 2 night). */
    public static int colour(int source, Tone tone, int light, boolean rain) {
        return colour(source, tone, light == 1 ? 1 : 0, light == 2 ? 1 : 0, rain);
    }

    /**
     * Same nine-bit Tone palette map as the scene, under Daylight's weights: day, sunset and night
     * palettes mixed per entry and snapped to nine-bit colour; rainy daylight is dimmed.
     */
    public static int colour(int source, Tone tone, float dusk, float night, boolean rain) {
        Palette.Color color = new Palette.Color();
        color.fromSegaFormat(source);
        int rgb = tone.apply(0xFF000000 | (color.r & 255) << 16 | (color.g & 255) << 8 | color.b & 255);
        rgb = Tone.lit(rgb, dusk, night, rain);
        return Math.round((rgb >>> 16 & 255) * 7 / 255f) << 1
            | Math.round((rgb >>> 8 & 255) * 7 / 255f) << 5
            | Math.round((rgb & 255) * 7 / 255f) << 9;
    }
}
