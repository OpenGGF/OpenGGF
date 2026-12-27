package sonicbros.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ControlsTest {
    @Test void onlyAVacantMenuCanBeTakenOver() {
        var state = new java.util.concurrent.atomic.AtomicReference<com.openggf.control.PhysicalInput>();
        var type = com.openggf.mods.scene.SceneContext.class;
        var ctx = type.cast(java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(),
                new Class<?>[]{type}, (proxy, method, args) -> state.get()));
        var controls = new Controls();
        var pad = new com.openggf.control.PhysicalGamepad(0, "pad", new boolean[15], new float[6]);
        state.set(new com.openggf.control.PhysicalInput(1, java.util.List.of(257),
                java.util.List.of(pad), java.util.List.of(), 0));
        controls.update(ctx);
        assertEquals("PAD0", controls.menuOwner("PAD0"));
        state.set(new com.openggf.control.PhysicalInput(2, java.util.List.of(),
                java.util.List.of(), java.util.List.of(), 0));
        controls.update(ctx);
        assertEquals("PAD0", controls.menuOwner("PAD0"));
        state.set(new com.openggf.control.PhysicalInput(3, java.util.List.of(257),
                java.util.List.of(), java.util.List.of(), 0));
        controls.update(ctx);
        String replacement = controls.menuOwner("PAD0");
        assertEquals(Controls.KEYS_ARROWS, replacement);
        assertEquals(true, controls.pressed(replacement, sonicbros.sim.Pad.START));
    }

    @Test
    void padsWithoutASmallIndexUseThePlainName() {
        assertEquals("GAMEPAD 1", Controls.deviceName("PAD0"));
        assertEquals("GAMEPAD", Controls.deviceName("PAD" + Integer.MAX_VALUE));
        assertEquals("GAMEPAD", Controls.deviceName("PAD-1"));
    }
}
