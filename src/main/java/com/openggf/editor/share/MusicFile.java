package com.openggf.editor.share;

import com.openggf.editor.share.ShareMenuFlow.AudioTiming;
import com.openggf.i18n.UiMessages;
import com.openggf.io.ModInputLimits;
import com.openggf.io.ModLimitExceededException;
import com.openggf.mods.PcmDecoder;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

/** A piece of music a creator brings along. */
final class MusicFile {
    private MusicFile() { }

    /** Reads a whole track to learn that it can be played, and how long it is. */
    static AudioTiming timing(Path file, String extension) {
        try {
            var limits = ModInputLimits.production();
            if (Files.size(file) > limits.maxAssetBytes())
                throw new ShareUserMessages.UserFacingException(UiMessages.text("share.error.audio_too_big"));
            var sound = new PcmDecoder().decode("audio/track" + extension, Files.readAllBytes(file), limits);
            return new AudioTiming(sound.sampleRate(), sound.frameCount());
        } catch (ModLimitExceededException tooLong) {
            throw new ShareUserMessages.UserFacingException(UiMessages.text("share.error.audio_too_big"), tooLong);
        } catch (NoSuchFileException | AccessDeniedException unreadable) {
            throw new ShareUserMessages.UserFacingException(ShareUserMessages.toUserMessage(unreadable), unreadable);
        } catch (IOException | IllegalArgumentException damaged) {
            throw new ShareUserMessages.UserFacingException(UiMessages.text("share.error.audio_damaged"), damaged);
        }
    }
}
