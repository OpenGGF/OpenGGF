package com.openggf.net.protocol;

import openggf.racing.protocol.ControlCodec;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestControlCodec {
    @Test
    void directionalBoundariesRejectValidMessagesFromTheWrongPeer() {
        ControlJsonCodec codec = new ControlJsonCodec();
        assertThrows(ProtocolViolationException.class, () -> codec.decodeRoomClient(
                codec.encode(null, new ControlMessage.PlayerReady(0, true))));
        assertThrows(ProtocolViolationException.class, () -> codec.decodeRoomServer(
                codec.encode(null, new ControlMessage.SetReady(true))));
        assertThrows(ProtocolViolationException.class, () -> codec.decodeMasterClient(
                codec.encode(null, new ControlMessage.RoomRouteRetireNotice(
                        "room", "instance", "grant", 1, 1)), Protocol.MAX_MASTER_FRAME_BYTES));
        assertThrows(ProtocolViolationException.class, () -> codec.decodeMasterServer(
                codec.encode(null, new ControlMessage.RoomRouteRetire(
                        "room", "instance", "grant", 1)), Protocol.MAX_MASTER_FRAME_BYTES));
        assertThrows(ProtocolViolationException.class, () -> codec.decodeMasterServer(
                codec.encode(null, new ControlMessage.RoomActivate("room", "instance")),
                Protocol.MAX_MASTER_FRAME_BYTES));
        assertThrows(ProtocolViolationException.class, () -> codec.decodeMasterClient(
                codec.encode(null, new ControlMessage.RoomActivated("room", "instance", true)),
                Protocol.MAX_MASTER_FRAME_BYTES));
        assertInstanceOf(ControlMessage.RoomRouteRetire.class, codec.decodeMasterClient(
                codec.encode(null, new ControlMessage.RoomRouteRetire(
                        "room", "instance", "grant", 1)), Protocol.MAX_MASTER_FRAME_BYTES).message());
        assertInstanceOf(ControlMessage.RoomActivate.class, codec.decodeMasterClient(
                codec.encode(null, new ControlMessage.RoomActivate("room", "instance")),
                Protocol.MAX_MASTER_FRAME_BYTES).message());
    }

    @Test
    void protocolEightRejectsLegacyAuthorityAndLaunchShapes() {
        assertEquals(10, Protocol.VERSION);
        ControlJsonCodec codec = new ControlJsonCodec();
        String join = codec.encode(null, new ControlMessage.RoomJoinResult("room", "DIRECT",
                "127.0.0.1", 1234, "host", "build", null, "instance",
                RoomAccessPolicy.PUBLIC, 0, 0, 0, "grant", 1));
        assertThrows(ProtocolViolationException.class, () -> codec.decodeMasterServer(
                join.replace("\"grantReference\":\"grant\",", ""), Protocol.MAX_MASTER_FRAME_BYTES));
        String open = codec.encode(null, new ControlMessage.RelayGuestOpen(1, "room", "instance",
                "guest", "grant", 1, 1));
        assertThrows(ProtocolViolationException.class, () -> codec.decodeMasterServer(
                open.replace("\"registrationGeneration\":1,", ""),
                Protocol.MAX_MASTER_FRAME_BYTES));
        assertThrows(ProtocolViolationException.class, () -> codec.decodeRoomServer(
                codec.encode(null, new ControlMessage.RoundStart(
                        new ControlMessage.RoundConfig("s3k", 0, 0, 60, "OPEN", null),
                        1, 60_001))));
    }
    @Test
    void roundTripsHelloWithToken() {
        ControlMessage.Hello hello = new ControlMessage.Hello(
                Protocol.VERSION, "cHVia2V5", "Farrell", "0.6:cafe1234", "0E6.20E6", null, 0);
        String wire = ControlCodec.encode("tok123", hello);
        ControlCodec.DecodedControl back = ControlCodec.decode(wire);
        assertEquals("tok123", back.token());
        assertEquals(hello, back.message());
    }

    @Test
    void roundTripsNullTokenAndNestedRecords() {
        ControlMessage.JoinAccepted accepted = new ControlMessage.JoinAccepted(
                "tok", 2,
                new ControlMessage.RoomDescriptor("LAN Room", "s3k", 0, 0, "OPEN", null, 8, false),
                new ControlMessage.RoundSnapshot("LOBBY", null, 0L, 0L, List.of()));
        ControlCodec.DecodedControl back = ControlCodec.decode(ControlCodec.encode(null, accepted));
        assertNull(back.token());
        assertEquals(accepted, back.message());
        assertFalse(((ControlMessage.JoinAccepted) back.message()).room().verified());
    }

    @Test
    void roundTripsEveryMessageType() {
        ControlMessage.RoundConfig cfg =
                new ControlMessage.RoundConfig("s3k", 0, 0, 300, "LOCKED", "sonic");
        List<ControlMessage.StandingsRow> rows =
                List.of(new ControlMessage.StandingsRow(0, "A", "sonic", 3600, 1, "NONE"));
        List<ControlMessage> all = List.of(
                new ControlMessage.Hello(Protocol.VERSION, "a", "b", "c", "", null, 0),
                new ControlMessage.Welcome(Protocol.VERSION, "bm9uY2U=", "serverfp"),
                new ControlMessage.AuthProof("c2ln"),
                new ControlMessage.JoinRejected("room full"),
                new ControlMessage.Kick("protocol violation"),
                new ControlMessage.RoomState(
                        List.of(new ControlMessage.PlayerInfo(0, "fp", "A", "sonic", false))),
                new ControlMessage.PlayerUpsert(new ControlMessage.PlayerInfo(0, "fp", "A", "tails")),
                new ControlMessage.PlayerLeft(0),
                new ControlMessage.SelectCharacter("tails"),
                new ControlMessage.Chat("hi"),
                new ControlMessage.ChatBroadcast(0, "A", "hi"),
                new ControlMessage.Ping(12345L),
                new ControlMessage.Pong(12345L, 99999L),
                new ControlMessage.RoundConfigure(cfg),
                new ControlMessage.RoundStart(cfg, 1000L, 301000L),
                new ControlMessage.RoundEnd(rows),
                new ControlMessage.StandingsDelta(rows),
                new ControlMessage.AttemptStart(1),
                new ControlMessage.AttemptFinish(
                        1, 3600, 12, 3612, "ab".repeat(32), "cd".repeat(32), null),
                new ControlMessage.AttemptReset(1),
                new ControlMessage.TrackVote("s3k:0:0"),
                new ControlMessage.RecordingRequest(1, "ab".repeat(32), null));
        for (ControlMessage msg : all) {
            assertEquals(msg, ControlCodec.decode(ControlCodec.encode("t", msg)).message(),
                    "round-trip failed for " + msg.getClass().getSimpleName());
        }
    }

    @Test
    void rejectsMalformedMembershipUpdatesAndAmbiguousSnapshots() {
        for (ControlMessage message : List.of(
                new ControlMessage.PlayerUpsert(null),
                new ControlMessage.PlayerUpsert(new ControlMessage.PlayerInfo(-1, "fp", "A", "sonic")),
                new ControlMessage.PlayerUpsert(new ControlMessage.PlayerInfo(0, "fp", null, "sonic")),
                new ControlMessage.PlayerLeft(-1),
                new ControlMessage.PlayerLeft(Protocol.MAX_PLAYERS_RELAY),
                new ControlMessage.RoomState(List.of(
                        new ControlMessage.PlayerInfo(0, "a", "A", "sonic"),
                        new ControlMessage.PlayerInfo(0, "b", "B", "tails"))),
                new ControlMessage.RoomState(List.of(
                        new ControlMessage.PlayerInfo(0, "same", "A", "sonic"),
                        new ControlMessage.PlayerInfo(1, "same", "B", "tails"))))) {
            assertThrows(ProtocolViolationException.class,
                    () -> ControlCodec.decode(ControlCodec.encode(null, message)), message.toString());
        }
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(
                "{\"v\":" + Protocol.VERSION + ",\"token\":null,\"msg\":{\"type\":\"PlayerLeft\"}}"));
        String current = ControlCodec.encode(null, new ControlMessage.Ping(1));
        assertThrows(ProtocolViolationException.class,
                () -> ControlCodec.decode(current.replace("\"v\":" + Protocol.VERSION, "\"v\":2")));
    }

    @Test
    void rejectsOversizedText() {
        String big = "{\"v\":" + Protocol.VERSION + ",\"msg\":{\"type\":\"Chat\",\"text\":\""
                + "x".repeat(Protocol.MAX_CONTROL_BYTES) + "\"}}";
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(big));
    }

    @Test
    void rejectsUnknownTypeWrongVersionAndGarbage() {
        assertThrows(ProtocolViolationException.class,
                () -> ControlCodec.decode("{\"v\":" + Protocol.VERSION + ",\"msg\":{\"type\":\"Nope\"}}"));
        assertThrows(ProtocolViolationException.class,
                () -> ControlCodec.decode(
                        "{\"v\":1,\"msg\":{\"type\":\"Ping\",\"t0ClientMillis\":1}}"));
        assertThrows(ProtocolViolationException.class,
                () -> ControlCodec.decode("{\"v\":" + Protocol.VERSION + "}"));
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode("not json at all"));
    }

    @Test
    void rejectsUnknownEnvelopeAndMessageFields() {
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(
                "{\"v\":" + Protocol.VERSION + ",\"token\":null,\"futureField\":true,"
                        + "\"msg\":{\"type\":\"Ping\",\"t0ClientMillis\":7}}"));
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(
                "{\"v\":" + Protocol.VERSION + ",\"token\":null,\"msg\":{\"type\":\"Ping\","
                        + "\"t0ClientMillis\":7,\"futureField\":true}}"));
    }

    @Test
    void rejectsDuplicateSecuritySensitiveFields() {
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(
                "{\"v\":" + Protocol.VERSION + ",\"token\":\"first\",\"token\":\"second\","
                        + "\"msg\":{\"type\":\"Ping\",\"t0ClientMillis\":7}}"));
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(
                "{\"v\":" + Protocol.VERSION + ",\"token\":null,\"msg\":{\"type\":\"Ping\","
                        + "\"t0ClientMillis\":7,\"t0ClientMillis\":8}}"));
    }

    @Test
    void rejectsMissingOrNullRoomStatePlayers() {
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(
                "{\"v\":" + Protocol.VERSION + ",\"token\":null,\"msg\":{\"type\":\"RoomState\"}}"));
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(
                "{\"v\":" + Protocol.VERSION + ",\"token\":null,\"msg\":{\"type\":\"RoomState\",\"players\":null}}"));
    }

    @Test
    void rejectsInvalidRoundPhaseBeforeClientPump() {
        String wire = ControlCodec.encode(null, new ControlMessage.JoinAccepted(
                "tok", 0, null,
                new ControlMessage.RoundSnapshot("BOGUS", null, 0, 0, List.of())));
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(wire));
    }

    @Test
    void rejectsIncompleteNestedClientState() {
        String player = ControlCodec.encode(null, new ControlMessage.RoomState(
                List.of(new ControlMessage.PlayerInfo(0, "fp", null, "sonic"))));
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(player));

        String config = ControlCodec.encode(null, new ControlMessage.RoundStart(
                new ControlMessage.RoundConfig(null, 0, 0, 30, "OPEN", null), 0, 30_000));
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(config));

        String standings = ControlCodec.encode(null, new ControlMessage.StandingsDelta(
                List.of(new ControlMessage.StandingsRow(0, "A", null, 120, 1, "NONE"))));
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(standings));

        String token = ControlCodec.encode(null, new ControlMessage.JoinAccepted(
                null, 0, null, null));
        assertThrows(ProtocolViolationException.class, () -> ControlCodec.decode(token));
    }

    @Test
    void rejectsMalformedJoinMetadataButPreservesMasterAdmission() {
        String masterAdmission = ControlCodec.encode(null,
                new ControlMessage.JoinAccepted("master-token", -1, null, null));
        assertInstanceOf(ControlMessage.JoinAccepted.class,
                ControlCodec.decode(masterAdmission).message());
        assertThrows(ProtocolViolationException.class,
                () -> ControlCodec.decodeRoom(masterAdmission));

        String negativeRoomSlot = ControlCodec.encode(null,
                new ControlMessage.JoinAccepted("room-token", -2, null, null));
        assertThrows(ProtocolViolationException.class,
                () -> ControlCodec.decode(negativeRoomSlot));

        String missingRoom = ControlCodec.encode(null,
                new ControlMessage.JoinAccepted("room-token", 0, null, null));
        assertThrows(ProtocolViolationException.class,
                () -> ControlCodec.decode(missingRoom));

        String invalidSlot = ControlCodec.encode(null,
                new ControlMessage.JoinAccepted("room-token", Protocol.MAX_PLAYERS_RELAY,
                        new ControlMessage.RoomDescriptor("LAN Room", "s3k", 0, 0,
                                "OPEN", null, 8, false), null));
        assertThrows(ProtocolViolationException.class,
                () -> ControlCodec.decode(invalidSlot));

        String missingSnapshot = ControlCodec.encode(null,
                new ControlMessage.JoinAccepted("room-token", 0,
                        new ControlMessage.RoomDescriptor("LAN Room", "s3k", 0, 0,
                                "OPEN", null, 8, false), null));
        assertThrows(ProtocolViolationException.class,
                () -> ControlCodec.decode(missingSnapshot));
    }

    @Test
    void rejectsInvalidSemanticsAcrossRoomAndBrokerFamilies() {
        for (ControlMessage message : List.of(
                new ControlMessage.PlayerLook(Protocol.MAX_PLAYERS_RELAY, "00E.200E"),
                new ControlMessage.PlayerLook(0, null),
                new ControlMessage.PlayerReady(-1, true),
                new ControlMessage.ChatBroadcast(-1, "A", "hi"),
                new ControlMessage.RoundConfigure(null),
                new ControlMessage.RoundStart(
                        new ControlMessage.RoundConfig("s3k", 1000, 0, 30, "OPEN", null),
                        100, 30_100),
                new ControlMessage.RoomListResult(List.of(), -2, 0),
                new ControlMessage.Heartbeat("room", Protocol.MAX_PLAYERS_RELAY + 1))) {
            assertThrows(ProtocolViolationException.class,
                    () -> ControlCodec.decode(ControlCodec.encode(null, message)),
                    message.getClass().getSimpleName());
        }
    }

    @Test
    void rejectsIncompleteListedRoomAndBoundedRoundAuthorityAtDecode() {
        ControlJsonCodec codec = new ControlJsonCodec();
        ControlMessage.RoomDescriptor valid = new ControlMessage.RoomDescriptor(
                "Listed", "s3k", 0, 0, "OPEN", null, 8, false);
        for (ControlMessage.RoomCreate create : List.of(
                new ControlMessage.RoomCreate(new ControlMessage.RoomDescriptor(
                        "Listed", "s3k", -1, 0, "OPEN", null, 8, false),
                        "RELAY", 0, "build"),
                new ControlMessage.RoomCreate(valid, "DIRECT", 1234, "build",
                        List.of(), "ab".repeat(32)))) {
            assertThrows(ProtocolViolationException.class, () -> codec.decodeMasterClient(
                    codec.encode(null, create), Protocol.MAX_MASTER_FRAME_BYTES));
        }
        ControlMessage.RoomJoinResult missingDirectHost = new ControlMessage.RoomJoinResult(
                "room", "DIRECT", null, 1234, "host", "build", "ab".repeat(32),
                "instance", RoomAccessPolicy.PUBLIC, 0, 0, 0, "grant", 1);
        assertThrows(ProtocolViolationException.class, () -> codec.decodeMasterServer(
                codec.encode(null, missingDirectHost), Protocol.MAX_MASTER_FRAME_BYTES));
        ControlMessage.RoundConfigure unbounded = new ControlMessage.RoundConfigure(
                new ControlMessage.RoundConfig("s3k", 0, 0, Integer.MAX_VALUE, "OPEN", null));
        assertThrows(ProtocolViolationException.class, () -> codec.decodeRoomClient(
                codec.encode(null, unbounded)));
    }
}
