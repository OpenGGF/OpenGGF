package sonicbros.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ControlsTest {
    @Test
    void padsWithoutASmallIndexUseThePlainName() {
        assertEquals("GAMEPAD 1", Controls.deviceName("PAD0"));
        assertEquals("GAMEPAD", Controls.deviceName("PAD" + Integer.MAX_VALUE));
        assertEquals("GAMEPAD", Controls.deviceName("PAD-1"));
    }
}
