package sonicbros.input;

import com.openggf.control.PhysicalGamepad;
import com.openggf.control.PhysicalInput;
import com.openggf.mods.scene.SceneContext;
import org.junit.jupiter.api.Test;
import sonicbros.sim.Pad;

import java.lang.reflect.Proxy;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ControlsTest {
    @Test void holdingThePictureOnlyShieldsTheTouchFighter() {
        var touch = new PhysicalGamepad(Integer.MAX_VALUE, "touch", new boolean[15], new float[6]);
        var physical = new PhysicalGamepad(0, "pad", new boolean[15], new float[6]);
        var input = new PhysicalInput(1, List.of(), List.of(touch, physical), List.of(), 0);
        var ctx = SceneContext.class.cast(Proxy.newProxyInstance(SceneContext.class.getClassLoader(),
                new Class<?>[]{SceneContext.class}, (proxy, method, args) -> input));
        var controls = new Controls();
        var device = "PAD" + touch.deviceId();
        controls.update(ctx, true);
        assertEquals(new Pad(Pad.SHIELD, Pad.SHIELD), controls.pad(device));
        assertEquals(Pad.none(), controls.pad("PAD0"));
        controls.update(ctx, true);
        assertEquals(new Pad(Pad.SHIELD, 0), controls.pad(device));
        controls.update(ctx, false);
        assertEquals(Pad.none(), controls.pad(device));
    }

    @Test void onlyAVacantMenuCanBeTakenOver() {
        var state = new java.util.concurrent.atomic.AtomicReference<PhysicalInput>();
        var type = SceneContext.class;
        var ctx = type.cast(Proxy.newProxyInstance(type.getClassLoader(),
                new Class<?>[]{type}, (proxy, method, args) -> state.get()));
        var controls = new Controls();
        var pad = new PhysicalGamepad(0, "pad", new boolean[15], new float[6]);
        state.set(new PhysicalInput(1, List.of(257),
                List.of(pad), List.of(), 0));
        controls.update(ctx, false);
        assertEquals("PAD0", controls.menuOwner("PAD0"));
        state.set(new PhysicalInput(2, List.of(),
                List.of(), List.of(), 0));
        controls.update(ctx, false);
        assertEquals("PAD0", controls.menuOwner("PAD0"));
        state.set(new PhysicalInput(3, List.of(257),
                List.of(), List.of(), 0));
        controls.update(ctx, false);
        String replacement = controls.menuOwner("PAD0");
        assertEquals(Controls.KEYS_ARROWS, replacement);
        assertEquals(true, controls.pressed(replacement, Pad.START));
    }

    @Test
    void padsWithoutASmallIndexUseThePlainName() {
        assertEquals("GAMEPAD 1", Controls.deviceName("PAD0"));
        assertEquals("GAMEPAD", Controls.deviceName("PAD" + Integer.MAX_VALUE));
        assertEquals("GAMEPAD", Controls.deviceName("PAD-1"));
    }
}
