package com.openggf.game.sonic2.scroll;

import com.openggf.camera.Camera;
import com.openggf.data.Rom;
import com.openggf.game.GameServices;
import com.openggf.game.ScrollHandlerProvider;
import com.openggf.game.sonic2.DynamicHtz;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.render.PreparedRunwayBackground;
import com.openggf.level.scroll.ZoneScrollHandler;

import java.io.IOException;
import java.util.function.IntConsumer;
import java.util.logging.Logger;

/**
 * Scroll handler provider for Sonic 2.
 * Owns all 11 zone scroll handlers, the shared BackgroundCamera,
 * ParallaxTables, and DynamicHtz art streamer.
 *
 * <p>This is the single source of scroll behavior for Sonic 2.
 * ParallaxManager delegates to this provider without any game-specific
 * knowledge.
 */
public class Sonic2ScrollHandlerProvider implements ScrollHandlerProvider, PreparedRunwayBackground.ArrivalScroll {
    /** Link the handlers load() constructs without touching its ROM or resetting any live scroll. */
    public static void linkHostedEntryTypes() {
        com.openggf.level.resources.HostedEntryLinkage.prepare(
                SwScrlArz.class, SwScrlCnz.class, SwScrlCpz.class, SwScrlDez.class, SwScrlEhz.class,
                SwScrlHtz.class, SwScrlMcz.class, SwScrlMtz.class, SwScrlOoz.class, SwScrlScz.class,
                SwScrlWfz.class);
    }

    private static final Logger LOGGER = Logger.getLogger(Sonic2ScrollHandlerProvider.class.getName());

    private final boolean writesFinalTwoEhzLines;
    private final boolean detached;
    private final Sonic2Ripple ripple;

    public Sonic2ScrollHandlerProvider() {
        this(false);
    }

    public Sonic2ScrollHandlerProvider(boolean writesFinalTwoEhzLines) {
        this(writesFinalTwoEhzLines, Sonic2Ripple.live());
    }

    public Sonic2ScrollHandlerProvider(boolean writesFinalTwoEhzLines, Sonic2Ripple ripple) {
        this(writesFinalTwoEhzLines, false, ripple);
    }

    private Sonic2ScrollHandlerProvider(boolean writesFinalTwoEhzLines, boolean detached, Sonic2Ripple ripple) {
        this.ripple = ripple;
        this.writesFinalTwoEhzLines = writesFinalTwoEhzLines;
        this.detached = detached;
    }

    public static Sonic2ScrollHandlerProvider detached(Rom rom) throws IOException {
        var provider = new Sonic2ScrollHandlerProvider(false, true, new Sonic2Ripple());
        provider.load(rom);
        return provider;
    }

    private ParallaxTables tables;
    private boolean loaded = false;

    // Shared state
    private BackgroundCamera bgCamera;
    private DynamicHtz dynamicHtz;

    // Zone handlers
    private SwScrlArz arzHandler;
    private SwScrlCnz cnzHandler;
    private SwScrlCpz cpzHandler;
    private SwScrlDez dezHandler;
    private SwScrlEhz ehzHandler;
    private SwScrlHtz htzHandler;
    private SwScrlMcz mczHandler;
    private SwScrlMtz mtzHandler;
    private SwScrlOoz oozHandler;
    private SwScrlScz sczHandler;
    private SwScrlWfz wfzHandler;

    // Tracks which zone is currently initialized (to avoid redundant init)
    private int currentZone = -1;
    private int currentAct = -1;

    @Override
    public void load(Rom rom) throws IOException {
        // Each ParallaxManager loads once. A new owner can reuse the same module.
        loaded = false;
        currentZone = -1;
        currentAct = -1;
        try {
            tables = new ParallaxTables(rom);
            bgCamera = new BackgroundCamera();

            arzHandler = detached ? new SwScrlArz(tables, () -> false) : new SwScrlArz(tables);
            cnzHandler = new SwScrlCnz(tables, detached);
            cpzHandler = new SwScrlCpz(tables, ripple);
            dezHandler = new SwScrlDez(tables, bgCamera);
            ehzHandler = new SwScrlEhz(tables, writesFinalTwoEhzLines, ripple);
            htzHandler = new SwScrlHtz(tables, bgCamera, detached);
            mczHandler = detached ? new SwScrlMcz(tables, () -> false) : new SwScrlMcz(tables);
            mtzHandler = new SwScrlMtz(bgCamera);
            oozHandler = new SwScrlOoz(tables, detached);
            sczHandler = new SwScrlScz();
            wfzHandler = new SwScrlWfz(tables, bgCamera);

            if (!detached) {
                dynamicHtz = new DynamicHtz();
                dynamicHtz.init();
            }

            loaded = true;
            LOGGER.info("Sonic 2 scroll handlers loaded.");
        } catch (IOException e) {
            LOGGER.log(java.util.logging.Level.SEVERE, "Failed to load parallax data: " + e.getMessage(), e);
            throw e;
        }
    }

    @Override
    public ZoneScrollHandler getHandler(int zoneIndex) {
        if (!loaded) {
            return null;
        }

        return switch (zoneIndex) {
            case Sonic2ZoneConstants.ZONE_EHZ -> ehzHandler;
            case Sonic2ZoneConstants.ZONE_CPZ -> cpzHandler;
            case Sonic2ZoneConstants.ZONE_ARZ -> arzHandler;
            case Sonic2ZoneConstants.ZONE_CNZ -> cnzHandler;
            case Sonic2ZoneConstants.ZONE_HTZ -> htzHandler;
            case Sonic2ZoneConstants.ZONE_MCZ -> mczHandler;
            case Sonic2ZoneConstants.ZONE_OOZ -> oozHandler;
            case Sonic2ZoneConstants.ZONE_MTZ -> mtzHandler;
            case Sonic2ZoneConstants.ZONE_SCZ -> sczHandler;
            case Sonic2ZoneConstants.ZONE_WFZ -> wfzHandler;
            case Sonic2ZoneConstants.ZONE_DEZ -> dezHandler;
            default -> null;
        };
    }

    @Override
    public ZoneConstants getZoneConstants() {
        return Sonic2ZoneConstants.INSTANCE;
    }

    @Override
    public void initForZone(int zoneId, int actId, int cameraX, int cameraY) {
        if (zoneId == currentZone && actId == currentAct) {
            return;
        }
        currentZone = zoneId;
        currentAct = actId;

        // Initialize the shared background camera for all zones
        if (bgCamera != null) {
            bgCamera.init(zoneId, actId, cameraX, cameraY);
        }

        // Zone-specific handler initialization
        switch (zoneId) {
            case Sonic2ZoneConstants.ZONE_ARZ -> {
                if (arzHandler != null) {
                    arzHandler.init(actId, cameraX, cameraY);
                }
            }
            case Sonic2ZoneConstants.ZONE_CPZ -> {
                if (cpzHandler != null) {
                    cpzHandler.init(cameraX, cameraY);
                }
            }
            case Sonic2ZoneConstants.ZONE_HTZ -> {
                if (htzHandler != null) {
                    htzHandler.init();
                }
                if (dynamicHtz != null) {
                    dynamicHtz.reset();
                }
            }
            case Sonic2ZoneConstants.ZONE_OOZ -> {
                if (oozHandler != null) {
                    oozHandler.init(cameraX, cameraY);
                }
            }
            case Sonic2ZoneConstants.ZONE_SCZ -> {
                if (sczHandler != null) {
                    sczHandler.init();
                }
                // SCZ camera is driven by Tornado velocity, not player following.
                // Freeze camera to prevent normal updatePosition() from overriding.
                if (!detached) GameServices.camera().setFrozen(true);
            }
            default -> {
                // Other zones only need the bgCamera init (already done above)
            }
        }
    }

    @Override
    public void updateDynamicArt(Level level, int cameraX) {
        if (currentZone == Sonic2ZoneConstants.ZONE_HTZ
                && dynamicHtz != null && level != null && htzHandler != null) {
            dynamicHtz.update(level, cameraX, htzHandler);
        }
    }

    @Override
    public void prepareArrival(int zone, ScrollHandlerProvider source) {
        if (!detached) throw new IllegalStateException("Arrival projection requires a detached scroll provider");
        // InitCam_CPZ preserves the outgoing phase. Project the upcoming
        // service from a copy, even if the worker prepared the art much earlier.
        if (zone == Sonic2ZoneConstants.ZONE_CPZ && source instanceof Sonic2ScrollHandlerProvider live) {
            ripple.restore(live.ripple.capture());
        } else {
            ripple.clear();
        }
    }

    /** A preview owns its ROM art stream alongside its private scroll handler, if the zone streams tiles. */
    public IntConsumer prepareDetachedDynamicArt(Rom rom, int romZone, Pattern[] patterns)
            throws IOException {
        if (!detached) throw new IllegalStateException("Background preview requires a detached scroll provider");
        if (romZone != Sonic2ZoneConstants.ROM_ZONE_HTZ) return null;
        var art = DynamicHtz.fromRom(rom);
        return cameraX -> art.updateDetached(patterns, cameraX, htzHandler);
    }

    @Override
    public int getTornadoVelocityX() {
        return sczHandler != null ? sczHandler.getTornadoVelocityX() : 0;
    }

    @Override
    public int getTornadoVelocityY() {
        return sczHandler != null ? sczHandler.getTornadoVelocityY() : 0;
    }

    @Override
    public int getCameraBgXOffset() {
        return bgCamera != null ? bgCamera.getBgXPos() : 0;
    }

    /**
     * Returns the DEZ handler for use by the ending sequence.
     * The ending uses DEZ scroll with a custom BG vscroll value.
     *
     * @return the DEZ handler, or null if not loaded
     */
    public SwScrlDez getDezHandler() {
        return dezHandler;
    }

    /**
     * Returns the background camera for use by the ending sequence
     * and other S2-specific code that needs BG camera state.
     *
     * @return the background camera, or null if not loaded
     */
    public BackgroundCamera getBgCamera() {
        return bgCamera;
    }

    /**
     * Resets zone tracking state without destroying handler instances.
     * Used when re-entering a zone that needs fresh initialization.
     */
    @Override
    public void resetZoneState() {
        currentZone = -1;
        currentAct = -1;
        if (htzHandler != null) {
            htzHandler.init();
        }
        if (dynamicHtz != null) {
            dynamicHtz.reset();
        }
    }

    @Override
    public boolean updateForEnding(int[] horizScrollBuf, int zoneId, int actId,
                                    int frameCounter, short bgVscroll) {
        if (dezHandler == null) {
            return false;
        }
        // The ending supplies Camera_BG_Y_pos as a per-frame cutscene value.
        // Keep the gameplay-owned BackgroundCamera unchanged while exposing that
        // temporary ROM value to SwScrl_DEZ for this one update.
        int previousBgY = bgCamera != null ? bgCamera.getBgYPos() : 0;
        if (bgCamera != null) {
            bgCamera.setBgYPos(bgVscroll);
        }
        dezHandler.setVscrollFactorBG(bgVscroll);
        try {
            dezHandler.update(horizScrollBuf, 0, 0, frameCounter, actId);
        } finally {
            if (bgCamera != null) {
                bgCamera.setBgYPos(previousBgY);
            }
        }
        return true;
    }
}
