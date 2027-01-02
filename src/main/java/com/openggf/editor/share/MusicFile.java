package com.openggf.editor.share;

import com.openggf.editor.project.EditorCampaignResources;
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

/** Read and check the recordings a creator brings along. */
final class MusicFile {
    private MusicFile() { }

    /** Keep the one-shot limits even when a track of the same name has already passed validation. */
    static byte[] readEffect(Path file, String extension) throws IOException {
        var limits = ModInputLimits.production();
        byte[] bytes = EditorCampaignResources.read(file.getParent(), file.getFileName().toString(),
                limits.maxAssetBytes(), "audio");
        new PcmDecoder().decodeSfx("audio/clip" + extension, bytes, limits);
        return bytes;
    }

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
