package com.openggf.game.sonic2.titlecard;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import static org.mockito.Mockito.*;

class TestTitleRetry {
    @Test
    void titleRetry() throws Exception {
        var item=new TitleCardManager();
        var artLoaded = TitleCardManager.class.getDeclaredField("artLoaded");
        artLoaded.setAccessible(true);
        artLoaded.set(item, true);
        var lastLoadedZone = TitleCardManager.class.getDeclaredField("lastLoadedZone");
        lastLoadedZone.setAccessible(true);
        item.prepareLevelDisplayArt(3);
        assertEquals(-1,lastLoadedZone.getInt(item));
    }
}
