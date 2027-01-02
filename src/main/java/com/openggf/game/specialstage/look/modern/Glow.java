package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;

import java.io.IOException;
import java.util.List;

import static com.openggf.platform.gl.GL.*;

/** Draw the scene into a canvas. Alpha holds how much shines through into successively wider haloes. */
public final class Glow implements LookKit.Resource {
    private final ModernScene<?> scene;
    private final LookKit.Canvas canvas = new LookKit.Canvas(true);
    private final LookKit.Canvas[] small = new LookKit.Canvas[4];
    private final LookKit.Program glow, spread, finish;

    public Glow(ModernScene<?> scene) throws IOException {
        this.scene = scene;
        glow = new LookKit.Program("common/fullscreen.vert", "modern/glow.frag");
        spread = new LookKit.Program("common/fullscreen.vert", "modern/spread.frag");
        finish = new LookKit.Program("common/fullscreen.vert", "modern/finish.frag");
        for (int i = 0; i < small.length; i++) small[i] = new LookKit.Canvas(false);
        scene.rehearse(true, () -> {
            for (LookKit.Program each : List.of(glow, spread, finish)) {
                each.use();
                scene.screen.draw();
            }
        });
    }

    /** @param samples for every pixel: see {@link LookKit#samples} */
    public void begin(LookTarget target, int samples) {
        canvas.begin(target.width, target.height, samples);
        glClearColor(0, 0, 0, 0);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
    }

    public void finish(LookFrame frame, LookTarget target, LookTarget whole) {
        int picture = canvas.finish(), halo = bloom(target, picture);
        LookKit.begin(whole);
        finish.use().texture("uPicture", 0, picture).texture("uBloom", 1, halo).fade(frame);
        scene.screen.draw();
    }

    private int bloom(LookTarget target, int picture) {
        int w = target.width, h = target.height, from = picture;
        int[] textures = new int[small.length];
        glow.use();
        for (int i = 0; i < small.length; i++) {
            int nw = Math.max(1, i == 0 ? w / 4 : w / 2), nh = Math.max(1, i == 0 ? h / 4 : h / 2);
            small[i].begin(nw, nh);
            glow.texture("uPicture", 0, from).set("uStep", 1f / w, 1f / h, i == 0 ? 1 : 0, 1);
            scene.screen.draw();
            from = textures[i] = small[i].finish();
            w = nw;
            h = nh;
        }
        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ONE, GL_ONE);
        spread.use();
        for (int i = small.length - 2; i >= 0; i--) {
            spread.texture("uPicture", 0, textures[i + 1]).set("uStep", 0.5f / w, 0.5f / h, 0, 0.8f);
            w = Math.max(1, target.width / 4 >> i);
            h = Math.max(1, target.height / 4 >> i);
            small[i].resume();
            scene.screen.draw();
        }
        glDisable(GL_BLEND);
        return textures[0];
    }

    @Override public void close() {
        for (LookKit.Program each : List.of(glow, spread, finish)) each.close();
        for (LookKit.Canvas each : small) each.close();
        canvas.close();
    }
}
