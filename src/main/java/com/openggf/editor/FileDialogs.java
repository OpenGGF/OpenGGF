package com.openggf.editor;

import com.openggf.control.InputHandler;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * The computer's own windows for finding files, supplied by a desktop frontend (see
 * {@link EditorWindowChrome#fileDialogs()}). Without them, or when one cannot open, the editor's own pages do the
 * same work.
 */
public interface FileDialogs {
    enum Kind { OPEN, SAVE, FOLDER }

    /** Why no file came back. */
    enum None {
        /** The creator closed the window. */
        CANCELLED,
        /** The creator went back to the editor while the window was still open. */
        LEFT,
        /** The window could not open. */
        FAILED
    }

    interface Answer {
        /**
         * {@code replace} is true only for a file to save that was there when the creator chose it, so the window has
         * asked about it. Whoever writes the file must still refuse one that has appeared since.
         */
        void chosen(Path path, boolean replace);
        void none(None why);
    }

    /**
     * What is asked for. {@code folder} is where the window begins; when it is only the {@code usual} place, the
     * folder that such files came from or went to last goes before it. {@code files} names what is looked for, such as
     * "Editor projects", and {@code endings} are the file name endings without their dot; none means any file.
     */
    record Request(Kind kind, Path folder, boolean usual, String fileName, String files, List<String> endings) {
        public Request {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(folder, "folder");
            Objects.requireNonNull(fileName, "fileName");
            Objects.requireNonNull(files, "files");
            endings = List.copyOf(endings);
        }

        /** Begins at the file or folder a field names, or at the nearest folder above it that exists. */
        public static Request at(Kind kind, Path place, boolean usual, String files, List<String> endings) {
            Path full = place.toAbsolutePath().normalize();
            boolean folder = Files.isDirectory(full);
            Path begin = folder ? full : full.getParent();
            while (begin != null && !Files.isDirectory(begin)) begin = begin.getParent();
            if (begin == null) begin = full.getRoot();
            return new Request(kind, begin, usual, folder || full.getFileName() == null ? "" : full.getFileName().toString(), files, endings);
        }
    }

    /**
     * Opens a window; the answer comes at a later {@link #tick}. Returns false, and never answers, when no window can
     * be opened or one is open already.
     */
    boolean open(Request request, Answer answer);

    boolean waiting();

    /** Back to the editor, whatever happens to the window that is open. */
    void leave();

    /** One editor tick: passes the answer on. Returns whether the tick belongs to the open window. */
    boolean tick(InputHandler input);
}
