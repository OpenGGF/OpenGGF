package com.openggf.editor.sprite;

import com.openggf.editor.project.EditorProjectDocument;
import com.openggf.level.objects.creation.CreationDefinition;
import com.openggf.level.objects.creation.CreationLibrary;
import com.openggf.level.objects.creation.LookSet;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Another look for a character or object the game already has. Its poses may fill several libraries;
 * to the creator they are one set of pictures with one undo history, because every library says by its
 * own pictures which chapter it belongs to.
 */
public final class SpriteStudioLook implements SpriteStudioSubject {
    private final Supplier<EditorProjectDocument> document;
    private final String key, title;
    private final List<EditorLooks.Chapter> chapters;
    /** What each chapter shows now; null until it is read (again). */
    private final CreationLibrary[] pages;
    private final Map<String, Integer> chapterOf = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();
    private LookSet.Look seen;
    private int open;

    SpriteStudioLook(Supplier<EditorProjectDocument> document, String title, List<EditorLooks.Subject> subjects) {
        this.document = document;
        this.title = title;
        key = subjects.getFirst().key();
        chapters = subjects.stream().map(subject -> EditorLooks.open(document, subject)).toList();
        pages = new CreationLibrary[chapters.size()];
        seen = document.get().looks().find(key);
        var poses = new ArrayList<CreationDefinition>();
        for (int i = 0; i < pages.length; i++) for (var pose : chapters.get(i).original().creations()) {
            chapterOf.put(pose.id(), i);
            poses.add(pose);
        }
        var used = new HashMap<String, Integer>();
        for (var pose : poses) {
            int number = used.merge(pose.name(), 1, Integer::sum);
            boolean alone = poses.stream().filter(other -> other.name().equals(pose.name())).count() == 1;
            names.put(pose.id(), alone ? pose.name() : EditorLooks.numbered(pose.name(), number));
        }
    }

    public String key() { return key; }
    @Override public String title() { return title; }
    @Override public boolean look() { return true; }
    @Override public CreationLibrary library() { return page(open); }

    /** Every set of poses, whichever chapter holds it. */
    public List<CreationDefinition> pictures() {
        var all = new ArrayList<CreationDefinition>();
        for (int i = 0; i < pages.length; i++) all.addAll(page(i).creations());
        return all;
    }

    /** What a set of poses is called; sets with the same name are numbered. */
    public String name(String id) { return names.get(id); }

    /** The set of poses as the game draws it. */
    public CreationDefinition original(String id) { return chapters.get(chapterOf.get(id)).original().find(id); }

    public boolean changed() { return document.get().looks().find(key) != null; }

    /** Whether one pose is drawn differently from the game's own. */
    public boolean changed(CreationDefinition picture, int frame) {
        return !picture.frames().get(frame).equals(original(picture.id()).frames().get(frame));
    }

    public boolean changed(CreationDefinition picture) {
        return !picture.frames().equals(original(picture.id()).frames());
    }

    /** The poses of {@code version} as they are now. */
    CreationLibrary present(CreationLibrary version) { return page(chapter(version)); }

    /** Makes the chapter with this set of poses the one {@link #library} gives. */
    void turnTo(String id) { open = chapterOf.get(id); }

    /** {@code edited} with one pose as the game draws it. */
    public CreationLibrary restored(CreationLibrary edited, String id, int frame) {
        return chapters.get(chapterOf.get(id)).restore(edited, id, frame);
    }

    /** What to publish to have the whole look as the game draws it. */
    public CreationLibrary restored(CreationLibrary edited) { return chapters.get(chapter(edited)).restore(edited, null, 0); }

    /** {@code edited} with every pose back on the level's own colours. */
    public CreationLibrary inLevelColors(CreationLibrary edited) {
        return new CreationLibrary(List.of(), edited.creations().stream().map(each -> new CreationDefinition(each.id(), each.name(), each.width(), each.height(),
                original(each.id()).palette(), each.frames(), each.animations(), each.hitbox(), each.behaviour())).toList());
    }

    private int chapter(CreationLibrary library) { return chapterOf.get(library.creations().getFirst().id()); }

    private CreationLibrary page(int chapter) {
        var now = document.get().looks().find(key);
        if (now != seen) { seen = now; Arrays.fill(pages, null); }
        if (pages[chapter] == null) pages[chapter] = chapters.get(chapter).library();
        return pages[chapter];
    }

    @Override public void publish(CreationLibrary edited) {
        int chapter = chapter(edited);
        var before = document.get().looks().find(key);
        chapters.get(chapter).publish(edited);
        seen = document.get().looks().find(key);
        // Colours, and putting everything back or undoing that, reach the poses of every chapter.
        if (before == null || seen == null || !java.util.Objects.equals(before.colors(), seen.colors())) Arrays.fill(pages, null);
        pages[chapter] = edited;
        open = chapter;
    }
}
