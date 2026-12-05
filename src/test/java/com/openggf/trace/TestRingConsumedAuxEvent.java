package com.openggf.trace;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * S3K ring_consumed names the layout ring Test_Ring_Collisions took: $0604
 * on touch (loc_EAC6, sonic3k.asm:18546) or -1 on a Lightning attract
 * (18588). Strict advertised parsing accepts it as a typed event and rejects
 * any other kind.
 */
class TestRingConsumedAuxEvent {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void touchAndAttractParseAsTypedStrictEvents() {
        var touch = TraceEvent.parseJsonLine("{\"frame\":12,\"vfc\":300,\"event\":\"ring_consumed\","
                + "\"index\":5,\"x\":\"0x1234\",\"y\":\"0x0567\",\"kind\":\"touch\"}", MAPPER, true);
        assertEquals(new TraceEvent.RingConsumed(12, 5, (short) 0x1234, (short) 0x0567, false), touch);
        var attract = TraceEvent.parseJsonLine("{\"frame\":13,\"vfc\":301,\"event\":\"ring_consumed\","
                + "\"index\":7,\"x\":\"0x0100\",\"y\":\"0x0200\",\"kind\":\"attract\"}", MAPPER, true);
        assertEquals(new TraceEvent.RingConsumed(13, 7, (short) 0x0100, (short) 0x0200, true), attract);
    }

    @Test
    void anUnknownKindIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> TraceEvent.parseJsonLine(
                "{\"frame\":12,\"vfc\":300,\"event\":\"ring_consumed\",\"index\":5,"
                        + "\"x\":\"0x1234\",\"y\":\"0x0567\",\"kind\":\"sparkle\"}", MAPPER, true));
    }
}
