package tractor;

import com.openggf.mods.code.GgfMod;
import com.openggf.mods.code.ModContext;

public final class TractorFactorMod implements GgfMod {
    @Override public void register(ModContext context) {
        context.registerTitleEntry("Tractor Factor", TractorScene::new);
    }
}
