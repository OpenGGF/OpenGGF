package com.openggf.editor.project;

import com.openggf.editor.share.ShareUserMessages;
import com.openggf.i18n.UiMessages;

import java.nio.file.Path;
import java.util.Map;

/** A project file holds something its editor has not seen, so it was left as it is. */
public final class ProjectChangedException extends ShareUserMessages.UserFacingIOException {
    public ProjectChangedException(Path file) {
        super(UiMessages.text("editor.welcome.save.changed", Map.of("file", String.valueOf(file.getFileName()))));
    }
}
