package com.openggf.mods.marketplace;

import com.openggf.mods.ModCatalogEntry;
import com.openggf.mods.catalogue.ModCatalogue.Screenshot;
import com.openggf.platform.image.PixelImage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One shelf over OpenGGF's own signed code mods and the reviewed data packs.
 * Except for {@link Transfer#cancel()} and its progress, everything here can block: call it off the render thread.
 * Changes take effect at the next title reload.
 */
public interface ModShelf {
    int COVER_WIDTH = 104, COVER_HEIGHT = 60, MAX_COVER_BYTES = 24 * 1024;

    /** What is stored on this device. Never uses the network. */
    Snapshot current() throws ShelfException;

    /** Fetches both lists. When offline, returns the stored lists with {@link Snapshot#offline()} set. */
    Snapshot refresh(Transfer transfer) throws ShelfException;

    /** Installs or updates to exactly the {@link Entry#offered()} version the player was shown. New mods start off. */
    Snapshot install(Entry shown, Transfer transfer) throws ShelfException;

    /** Installs each mod it can, one after another. Fails only when it got none of them. */
    Batch installAll(List<Entry> shown, Transfer transfer) throws ShelfException;

    /** @param failed why each of the others was left out, in the order they were asked for */
    record Batch(Snapshot snapshot, Map<String, ShelfException> failed) { }

    /**
     * Switches off exactly these mods, which the player was shown and declined, so that they are no longer missed.
     * Saves stay. Any other mod in {@link Snapshot#missing()} is offered when it can be.
     */
    Snapshot forgetMissing(List<Missing> shown) throws ShelfException;

    /** Remembers that the player read about these held-back mods. Their choices stay, for when they are offered. */
    Snapshot toldHeldBack(List<Missing> shown) throws ShelfException;

    /** Returns to {@link Entry#previous()}, without a download. */
    Snapshot rollback(Entry shown) throws ShelfException;

    /** Deletes the downloaded copies. Saves stay. */
    Snapshot remove(Entry shown) throws ShelfException;

    /** Installs an official download from a local file, after the same signature checks and without the network. */
    Batch importFile(Path file, Transfer transfer) throws ShelfException;

    /** A signed cover or screenshot, from the stored copy when there is one. */
    PixelImage screenshot(Screenshot screenshot, Transfer transfer) throws ShelfException;

    /** Local-only thumbnail for Installed. Never starts a download. */
    default PixelImage cachedCover(Screenshot shot, Transfer transfer) throws ShelfException { return null; }

    /** Installed copies which pass every check for this boot, for {@code EffectiveCatalogBuilder}. Offline. */
    List<ModCatalogEntry> launchable();

    enum Source { OPENGGF, REVIEWED_DATA }

    enum Kind { GAME, CHALLENGE, CHARACTER, CAMPAIGN, MUSIC, RESKIN }

    enum State {
        AVAILABLE,
        INSTALLED,
        UPDATE_AVAILABLE,
        /** Installed, but off until a version for this engine is published. */
        WAITING_FOR_UPDATE,
        WITHDRAWN,
        /** {@link Entry#needs()} is the lowest engine build. */
        NEEDS_NEWER_ENGINE,
        /** {@link Entry#needs()} is the signed reason this device is not supported. */
        NOT_ON_THIS_DEVICE,
        /** {@link Entry#needs()} is the stock game code. */
        NEEDS_GAME,
        /** {@link Entry#needs()} is the name and lowest version of a required mod which is neither installed nor on offer. */
        NEEDS_MOD,
        /** A mod the player added already has this ID. */
        ID_CONFLICT
    }

    record Version(String number, long bytes, String sha256) {
        public Version {
            Objects.requireNonNull(number, "number");
            Objects.requireNonNull(sha256, "sha256");
            if (bytes <= 0) throw new IllegalArgumentException("Invalid package size");
        }
    }

    /** A mod which must also be installed and switched on, and its lowest version. */
    record Requirement(String id, String version) {
        public Requirement {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(version, "version");
        }
    }

    /**
     * Names and text come from the signed list.
     *
     * @param cover     the {@value #COVER_WIDTH} x {@value #COVER_HEIGHT} card picture, or null. OpenGGF mods always have one.
     * @param offered   the version to get, or null when there is none for this device
     * @param installed the version in use: a stored one, or {@code builtIn}. Otherwise null.
     * @param previous  the version rollback would restore, or null
     * @param playable  whether the installed version can run now. An update may be needed first.
     * @param needs     see {@link State}, otherwise empty
     * @param requires  the other mods this version needs. They are never installed on their own.
     * @param whatsNew  one line of plain text about the listed version, or empty. Show it as written.
     * @param builtIn   the version inside the game, or null. It cannot be removed, and removing an update returns to it.
     */
    record Entry(String id, Source source, Kind kind, String name, String summary, List<String> authors,
                 String baseGame, Screenshot cover, List<Screenshot> screenshots, Version offered, Version installed,
                 Version previous, State state, boolean playable, String needs, List<Requirement> requires,
                 String whatsNew, Version builtIn) {
        /** A mod which needs no others and has nothing new to say. */
        public Entry(String id, Source source, Kind kind, String name, String summary, List<String> authors,
                     String baseGame, Screenshot cover, List<Screenshot> screenshots, Version offered, Version installed,
                     Version previous, State state, boolean playable, String needs) {
            this(id, source, kind, name, summary, authors, baseGame, cover, screenshots, offered, installed, previous,
                    state, playable, needs, List.of(), "", null);
        }

        /** Whether the game's own copy is in use, rather than a download. */
        public boolean usesBuiltIn() { return builtIn != null && builtIn.equals(installed); }

        public Entry {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(summary, "summary");
            authors = List.copyOf(authors);
            Objects.requireNonNull(baseGame, "baseGame");
            if (cover == null ? source == Source.OPENGGF : cover.width() != COVER_WIDTH
                    || cover.height() != COVER_HEIGHT || cover.size() > MAX_COVER_BYTES)
                throw new IllegalArgumentException("Invalid cover for " + id);
            screenshots = List.copyOf(screenshots);
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(needs, "needs");
            requires = List.copyOf(requires);
            Objects.requireNonNull(whatsNew, "whatsNew");
            boolean valid = switch (state) {
                case AVAILABLE -> offered != null && installed == null;
                case INSTALLED -> installed != null && playable;
                case UPDATE_AVAILABLE -> offered != null && installed != null;
                case WAITING_FOR_UPDATE -> installed != null && !playable;
                case WITHDRAWN -> !playable;
                case NEEDS_NEWER_ENGINE, NOT_ON_THIS_DEVICE, NEEDS_GAME, NEEDS_MOD -> !playable && !needs.isBlank();
                case ID_CONFLICT -> !playable;
            };
            if (!valid || playable && installed == null || previous != null && installed == null)
                throw new IllegalArgumentException("Inconsistent shelf entry " + id + ": " + state);
        }
    }

    /**
     * One entry per ID. When both lists carry an ID, only the OpenGGF mod is shown.
     *
     * @param expired whether new installs must wait for a fresh list. Installed mods stay playable.
     * @param feeds   the state of each list on its own. {@code offline} and {@code expired} hold only when no list can be used.
     * @param missing mods an older version of the game included, which the player has on but no longer has, in load order
     */
    record Snapshot(List<Entry> entries, boolean offline, boolean expired, List<Missing> missing, Map<Source, Feed> feeds) {
        public Snapshot(List<Entry> entries, boolean offline, boolean expired) { this(entries, offline, expired, List.of()); }

        public Snapshot(List<Entry> entries, boolean offline, boolean expired, List<Missing> missing) {
            this(entries, offline, expired, missing,
                    Map.of(Source.OPENGGF, new Feed(offline, expired), Source.REVIEWED_DATA, new Feed(offline, expired)));
        }

        public Snapshot {
            feeds = Map.copyOf(feeds);
            entries = List.copyOf(entries);
            missing = List.copyOf(missing);
            if (entries.stream().map(Entry::id).distinct().count() != entries.size())
                throw new IllegalArgumentException("Duplicate shelf ID");
        }

        /** A list which this build does not have counts as offline. */
        public Feed feed(Source source) { return feeds.getOrDefault(source, new Feed(true, false)); }
    }

    /** A local read alone says nothing about connectivity. Keep the last check separate from cache expiry. */
    enum Check { UNCHECKED, ONLINE, CONNECTION, TIMEOUT, TLS, REFUSED, EXPIRED, STORAGE, BUSY }

    record Feed(Check check, boolean expired) {
        public Feed(boolean offline, boolean expired) {
            this(offline ? Check.UNCHECKED : Check.ONLINE, expired);
        }

        public boolean offline() { return check != Check.ONLINE; }
        public boolean usable() { return !offline() && !expired; }
    }

    /**
     * The name comes from the game, because the player may be offline.
     *
     * @param heldBack whether we can't offer it yet, so that nobody is told to connect or import a file for it
     */
    record Missing(String id, String name, boolean heldBack) {
        public Missing(String id, String name) { this(id, name, false); }

        public Missing {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(name, "name");
        }
    }

    /** Progress and cancellation for one action, shared by the worker and the screen. */
    final class Transfer {
        private long done;
        private long total;
        private boolean cancelled;
        private boolean committed;
        private final Transfer whole;
        private final long before;

        public Transfer() { this(null, 0, 0); }

        private Transfer(Transfer whole, long before, long total) {
            this.whole = whole;
            this.before = before;
            this.total = total;
        }

        /** One step of a longer action. Cancelling the whole action stops at the end of a step which has committed. */
        public Transfer step(long before, long total) { return new Transfer(this, before, total); }

        /** Returns false when it is too late: the action will finish and its result must be used. */
        public synchronized boolean cancel() {
            if (committed) return false;
            return cancelled = true;
        }

        public synchronized long done() { return done; }

        /** Zero until the size is known. */
        public synchronized long total() { return total; }

        /** Worker only. */
        public synchronized void advance(long done, long total) throws ShelfException {
            requireActive();
            if (whole != null) whole.advance(before + done, this.total);
            else this.total = total;
            this.done = done;
        }

        /** Worker only: call immediately before changing stored state. */
        public synchronized void commit() throws ShelfException {
            requireActive();
            committed = true;
        }

        private synchronized void active() throws ShelfException { requireActive(); }

        private void requireActive() throws ShelfException {
            if (whole != null) whole.active();
            if (cancelled) throw new ShelfException(Failure.CANCELLED, "Cancelled");
        }
    }

    enum Failure {
        OFFLINE, LIST_EXPIRED, NOT_ENOUGH_SPACE, BAD_DOWNLOAD, WITHDRAWN,
        /** Another OpenGGF window is changing the installed mods, or Windows has the stored file open elsewhere. */
        BUSY,
        CANCELLED,
        /** The offer or installed copy is no longer the one shown. Reload and ask again. */
        CHANGED,
        /** The file is not an official download. */
        NOT_OFFICIAL,
        /** The mod cannot run here: engine, device, game or ID. */
        NOT_SUPPORTED,
        /** {@link ShelfException#needs()} is the required mod which is neither installed nor on offer. */
        NEEDS_MOD,
        STORAGE, UNKNOWN
    }

    /** The message is for the log. The screen supplies translated text for the {@link Failure}. */
    final class ShelfException extends IOException {
        private final Failure failure;
        private final long bytesNeeded;
        private final String needs;

        public ShelfException(Failure failure, String message) { this(failure, message, 0, null); }

        /** @param bytesNeeded extra free space required for {@link Failure#NOT_ENOUGH_SPACE}, otherwise zero */
        public ShelfException(Failure failure, String message, long bytesNeeded, Throwable cause) {
            this(failure, message, bytesNeeded, "", cause);
        }

        /** @param needs the name and lowest version of the missing mod */
        public ShelfException(String needs) { this(Failure.NEEDS_MOD, "Needs " + needs, 0, needs, null); }

        private ShelfException(Failure failure, String message, long bytesNeeded, String needs, Throwable cause) {
            super(message, cause);
            this.failure = Objects.requireNonNull(failure, "failure");
            this.bytesNeeded = bytesNeeded;
            this.needs = Objects.requireNonNull(needs, "needs");
        }

        public Failure failure() { return failure; }

        public long bytesNeeded() { return bytesNeeded; }

        /** Empty except for {@link Failure#NEEDS_MOD}. */
        public String needs() { return needs; }
    }
}
