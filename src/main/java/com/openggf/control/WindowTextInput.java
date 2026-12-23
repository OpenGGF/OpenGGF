package com.openggf.control;

import com.openggf.platform.text.Composition;
import com.openggf.platform.HostWindow;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import static com.openggf.control.WindowInputCodes.*;

/** Batches window input through the shared text lease before dispatching ordinary keys. */
public final class WindowTextInput implements AutoCloseable {
    public interface Filters {
        boolean key(int key, int action, int mods);
        boolean character(int codepoint);
        default boolean preedit(Composition composition) { return true; }
    }
    private sealed interface Event permits Key, CharacterEvent { }
    private record Key(int code, int action, int mods) implements Event { }
    private record CharacterEvent(int codepoint) implements Event { }
    private final InputHandler input;
    private final TextInputSession session;
    private final Filters filters;
    private final List<Event> events = new ArrayList<>();

    public WindowTextInput(InputHandler input, Filters filters) {
        this.input = Objects.requireNonNull(input);
        this.session = InputHandlerInternalAccess.textInput(input);
        this.filters = Objects.requireNonNull(filters);
    }

    public void attach(HostWindow.TextInput nativeHost) { session.attach(nativeHost); }

    public void key(int code, int action, int mods) {
        if (action == RELEASE || session.windowFocused()) events.add(new Key(code, action, mods));
    }
    public void character(int cp) {
        if (session.acceptsCommit()) events.add(new CharacterEvent(cp));
    }
    public void preedit(Composition composition) {
        if (session.ownsPreedit() || filters.preedit(composition)) session.preedit(composition);
    }
    public void focus(boolean focused) {
        // GLFW does not synthesize a second release if the first arrived before focus loss.
        if (!focused) events.removeIf(event -> !(event instanceof Key key && key.action() == RELEASE));
        session.focus(focused);
    }
    public void endEvents() {
        List<Event> batch = List.copyOf(events);
        events.clear();
        try {
            for (Event event : batch) {
                switch (event) {
                    case Key key -> {
                        if (session.key(key.code(), key.action())) {
                            boolean allowed = filters.key(key.code(), key.action(), key.mods());
                            if (allowed || key.action() == RELEASE) input.handleKeyEvent(key.code(), key.action());
                        }
                    }
                    case CharacterEvent character -> {
                        if (session.acceptsCommit() && filters.character(character.codepoint()))
                            MenuInput.handleCharEvent(input, character.codepoint());
                    }
                }
            }
        } finally { events.clear(); session.endEvents(); }
    }

    public void malformedPreedit() { session.malformedPreedit(); }
    @Override public void close() { session.detach(); events.clear(); }
}
