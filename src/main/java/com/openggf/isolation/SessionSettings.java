package com.openggf.isolation;

import com.openggf.configuration.SonicConfigurationService;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static com.openggf.configuration.SonicConfiguration.*;

/** Only the language selection and mix levels cross. Input mapping stays in the player. */
record SessionSettings(String language, int music, int effects, int hub) {
    static final SessionSettings DEFAULT = new SessionSettings("auto", 100, 100, 20);

    SessionSettings {
        if (language == null || !language.matches("[A-Za-z0-9_-]{1,32}")) language = "auto";
        music = level(music);
        effects = level(effects);
        hub = level(hub);
    }

    static SessionSettings from(SonicConfigurationService service) {
        return new SessionSettings(service.getString(UI_LANGUAGE), service.getInt(AUDIO_MUSIC_VOLUME),
                service.getInt(AUDIO_SFX_VOLUME), service.getInt(AUDIO_HUB_MUSIC_VOLUME));
    }

    void apply(SonicConfigurationService service) {
        service.setConfigValue(UI_LANGUAGE, language);
        service.setConfigValue(AUDIO_MUSIC_VOLUME, music);
        service.setConfigValue(AUDIO_SFX_VOLUME, effects);
        service.setConfigValue(AUDIO_HUB_MUSIC_VOLUME, hub);
    }

    void send(DataOutputStream out) throws IOException {
        out.writeByte(language.length());
        out.writeBytes(language);
        out.writeByte(music);
        out.writeByte(effects);
        out.writeByte(hub);
    }

    static SessionSettings read(DataInputStream in) throws IOException {
        byte[] code = new byte[SessionWire.bounded(in.readUnsignedByte(), 1, 32)];
        in.readFully(code);
        return new SessionSettings(new String(code, StandardCharsets.US_ASCII), in.readUnsignedByte(),
                in.readUnsignedByte(), in.readUnsignedByte());
    }

    private static int level(int value) { return Math.min(100, Math.max(value, 0)); }
}
