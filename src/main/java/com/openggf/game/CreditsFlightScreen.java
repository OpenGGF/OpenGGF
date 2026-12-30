package com.openggf.game;

import com.openggf.control.HubMenuInput;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.control.PlayerInputState;
import com.openggf.graphics.PixelFont;
import com.openggf.graphics.TexturedQuadRenderer;
import com.openggf.graphics.TitleScreenArt;

import java.util.ArrayDeque;

import static com.openggf.game.CreditsFlightRenderer.Action;

/** Hub-owned input and clock. Reading the roster suspends the flight in place. */
final class CreditsFlightScreen {
    private static final long SECOND = 1_000_000_000L;
    private final CreditsFlightRenderer renderer = new CreditsFlightRenderer();
    private final CreditsFlight flight;
    private final MasterTitleScreen.AudioSink audio;
    private final ArrayDeque<Integer> dashes = new ArrayDeque<>();
    private long lastNanos, remainder;
    private boolean waitForRelease = true;
    private MenuDetailsScreen reader;

    CreditsFlightScreen(int width, MasterTitleScreen.AudioSink audio) {
        flight = new CreditsFlight(width, renderer.widths());
        this.audio = audio;
    }

    boolean reading() { return reader != null; }
    CreditsFlight flight() { return flight; }
    void resize(int width) { flight.resize(width); }

    /** True returns to the same Extras row. Back wins over any simultaneous dash. */
    boolean update(InputHandler input, MasterTitlePointer pointer, long now) {
        long elapsed = now - lastNanos;
        lastNanos = now;
        if (waitForRelease) {
            waitForRelease = HubMenuInput.controlsHeld(input);
            return false;
        }
        PlayerInputState player = input.logical().player1();
        boolean back = MenuInput.back(input) || player.actionPressed(PlayerInputState.Action.C)
                || pointer != null && pointer.backClick();
        if (reader != null) {
            var mouse = pointer == null ? MenuInput.Pointer.none() : new MenuInput.Pointer(
                    pointer.x(), pointer.y(), true, pointer.click(), pointer.backClick(), pointer.wheel());
            if (back || reader.update(input, mouse)) {
                if (back) MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
                reader = null;
                waitForRelease = true;
            }
            return false;
        }
        Action click = CreditsFlightRenderer.click(input, flight, pointer);
        if (back || click == Action.BACK) {
            MenuFeedback.emit(MenuFeedback.Cue.CANCEL);
            return true;
        }
        if (MenuInput.details(input) || click == Action.READ) {
            reader = new MenuDetailsScreen(HubCredits.content(), flight.width());
            dashes.clear();
            waitForRelease = true;
            MenuFeedback.emit(MenuFeedback.Cue.CONFIRM);
            return false;
        }
        // Logical directions are continuous. MenuInput.up/down are repeat pulses.
        int held = player.heldMask();
        if (input.menuAcceptExcludingBackAction() || MenuInput.accept(input) || click == Action.DASH) {
            dashes.addLast(held);
        }
        // A 50 Hz host sometimes owes two ticks. A short pass can owe none,
        // so retain each edge with its direction until exactly one step takes it.
        // Bound catch-up after a suspended window or a long host stall.
        remainder += Math.clamp(elapsed, 0L, SECOND / 4) * CreditsFlight.HZ;
        while (remainder >= SECOND) {
            remainder -= SECOND;
            Integer dash = dashes.pollFirst();
            int before = flight.stashed();
            flight.step(dash == null ? held : dash, dash != null);
            if (dash != null) audio.play(MasterTitleScreen.AudioCue.DASH);
            if (flight.stashed() != before) audio.play(MasterTitleScreen.AudioCue.STASH);
        }
        return false;
    }

    void draw(InputHandler input, TitleScreenArt art, TexturedQuadRenderer quads, PixelFont font) {
        if (reader != null) reader.render(font, flight.width());
        else renderer.draw(flight, input, art, quads, font);
    }
}
