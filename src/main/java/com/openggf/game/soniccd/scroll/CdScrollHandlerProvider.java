package com.openggf.game.soniccd.scroll;

import com.openggf.data.Rom;
import com.openggf.game.ScrollHandlerProvider;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.game.soniccd.CdZone;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.zones.CdZones;
import com.openggf.level.scroll.ZoneScrollHandler;

import java.util.function.Supplier;

/** Scroll handlers per stage, supplied by each zone's fragment. */
public final class CdScrollHandlerProvider implements ScrollHandlerProvider {
    private final ZoneScrollHandler[] handlers = new ZoneScrollHandler[CdZone.values().length];
    private final Supplier<CdDiscDataSource> disc;
    private int act;

    public CdScrollHandlerProvider(Supplier<CdDiscDataSource> disc) {
        this.disc = disc;
    }

    private ZoneScrollHandler create(int zone, int act) {
        var source = disc.get();
        var variant = source == null ? CdReleaseVariant.USA : source.variant();
        return CdZones.fragment(CdZone.values()[zone]).createScrollHandler(SonicCdZoneRegistry.payload(zone, act), variant);
    }

    @Override
    public void load(Rom rom) {
        // Disc-backed: no cartridge data is needed.
    }

    @Override
    public void initForZone(int zoneId, int actId, int cameraX, int cameraY) {
        act = actId;
        if (zoneId >= 0 && zoneId < handlers.length) {
            handlers[zoneId] = create(zoneId, actId);
        }
    }

    @Override
    public ZoneScrollHandler getHandler(int zoneIndex) {
        if (zoneIndex < 0 || zoneIndex >= handlers.length) return null;
        if (handlers[zoneIndex] == null) {
            handlers[zoneIndex] = create(zoneIndex, act);
        }
        return handlers[zoneIndex];
    }

    @Override
    public ZoneConstants getZoneConstants() {
        return new ZoneConstants() {
            @Override public int getZoneCount() { return CdZone.values().length; }
            @Override public String getZoneName(int index) { return CdZone.values()[index].name(); }
        };
    }
}
