package com.openggf.android;

import com.openggf.platform.PlatformHost;

/** Offline builds have no network permission, feed key or additional crypto dependency. */
final class AndroidCatalogue {
    private AndroidCatalogue() { }
    static PlatformHost.CatalogueFeed configured() { return null; }
    static PlatformHost.MarketplaceFeed marketplace() { return null; }
}
