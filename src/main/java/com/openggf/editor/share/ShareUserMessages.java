package com.openggf.editor.share;

import com.openggf.game.GamePoses;
import com.openggf.i18n.LocaleView;
import com.openggf.i18n.UiMessages;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.util.Locale;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Translates common file, import, sprite, picture, and audio errors into localized creator-facing
 * sentences that tell the user what to do next, keeping raw technical details in the log only.
 */
public final class ShareUserMessages {
    private static final Logger LOG = Logger.getLogger(ShareUserMessages.class.getName());

    private ShareUserMessages() { }

    /** Typed failure capable of rendering a localized creator-facing message against any catalogue. */
    public interface LocalizableFailure {
        String userMessage(LocaleView messages);
    }

    /** Exception carrying a localized user-facing message that may be displayed directly. */
    public static class UserFacingIOException extends IOException implements LocalizableFailure {
        public UserFacingIOException(String userMessage) {
            super(Objects.requireNonNull(userMessage, "userMessage"));
        }

        public UserFacingIOException(String userMessage, Throwable cause) {
            super(Objects.requireNonNull(userMessage, "userMessage"), cause);
        }

        @Override
        public String userMessage(LocaleView messages) {
            return getMessage();
        }
    }

    /** Runtime wrapper carrying an already-localized message for Menu callbacks that cannot throw IOException. */
    public static final class UserFacingException extends IllegalStateException implements LocalizableFailure {
        private final LocalizableFailure delegate;

        public UserFacingException(String userMessage) {
            super(Objects.requireNonNull(userMessage, "userMessage"));
            this.delegate = null;
        }

        public UserFacingException(String userMessage, Throwable cause) {
            super(Objects.requireNonNull(userMessage, "userMessage"), cause);
            this.delegate = cause instanceof LocalizableFailure localizable ? localizable : null;
        }

        public UserFacingException(LocalizableFailure delegate, Throwable cause) {
            super(delegate.userMessage(UiMessages.current()), cause);
            this.delegate = Objects.requireNonNull(delegate, "delegate");
        }

        @Override
        public String userMessage(LocaleView messages) {
            return delegate != null ? delegate.userMessage(messages) : getMessage();
        }
    }

    /** Logs {@code failure} and returns a localized message safe to show on screen. */
    public static String toUserMessage(Throwable failure) {
        return toUserMessage(failure, UiMessages.current());
    }

    /** Logs {@code failure} and resolves a localized user message against {@code messages}. */
    public static String toUserMessage(Throwable failure, LocaleView messages) {
        Objects.requireNonNull(messages, "messages");
        if (failure == null) {
            return messages.text("share.error.unexpected");
        }
        LOG.log(Level.WARNING, "Creator share/import operation failed", failure);
        return classify(failure, messages);
    }

    /** Formats a known failure against {@code messages} without logging (for deterministic tests). */
    public static String classify(Throwable failure, LocaleView messages) {
        Objects.requireNonNull(messages, "messages");
        if (failure == null) {
            return messages.text("share.error.unexpected");
        }
        for (Throwable cur = failure; cur != null; cur = cur.getCause()) {
            if (cur instanceof GamePoses.Unavailable pose) return poseMessage(pose, messages);
            if (cur instanceof LocalizableFailure localizable) {
                return localizable.userMessage(messages);
            }
            if (cur instanceof NoSuchFileException || cur instanceof FileNotFoundException) {
                return messages.text("share.error.file_missing");
            }
            if (cur instanceof AccessDeniedException || cur instanceof SecurityException) {
                return messages.text("share.error.no_permission");
            }
            if (cur instanceof IOException io && isDiskFull(io)) {
                return messages.text("share.error.disk_full");
            }
        }
        return messages.text("share.error.unexpected");
    }

    private static String poseMessage(GamePoses.Unavailable error, LocaleView messages) {
        return switch (error.reason()) {
            case GAME -> messages.text("editor.pose.game", java.util.Map.of(
                    "game", LevelShareCheck.localizedGameName(error.expected(), messages)));
            case SOURCE -> messages.text("editor.pose.unavailable");
            case CHANGED -> messages.text("editor.pose.changed");
        };
    }

    /** Look through a failed level launch without exposing exception text or untrusted file data. */
    public static String poseMessage(Throwable failure, String fallback) {
        for (Throwable cur = failure; cur != null; cur = cur.getCause()) {
            if (cur instanceof GamePoses.Unavailable pose) return poseMessage(pose, UiMessages.current());
        }
        return fallback;
    }

    private static boolean isDiskFull(IOException io) {
        String msg = io.getMessage();
        if (msg == null) return false;
        String lower = msg.toLowerCase(Locale.ROOT);
        return lower.contains("no space left")
                || lower.contains("not enough space")
                || lower.contains("disk full")
                || lower.contains("enospc");
    }
}
