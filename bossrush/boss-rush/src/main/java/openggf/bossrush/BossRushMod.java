package openggf.bossrush;

import com.openggf.mods.code.GgfMod;
import com.openggf.mods.code.ModContext;

public final class BossRushMod implements GgfMod {
    @Override
    public void register(ModContext context) {
        context.registerTitleEntry("Boss Rush", BossRushScene::new);
    }
}
