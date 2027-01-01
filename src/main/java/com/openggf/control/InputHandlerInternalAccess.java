package com.openggf.control;

/** Host-only player edge bridge; these operations are not the creator InputHandler API. */
public final class InputHandlerInternalAccess {
    public static GamepadStateSource hostGamepads() {
        var source = com.openggf.platform.PlatformRuntime.hostOrDesktop().gamepads();
        return () -> {
            var samples = source.pollDevices();
            if (samples.isEmpty()) return java.util.List.of();
            var out = new java.util.ArrayList<GamepadStateSource.DeviceState>(samples.size());
            for (int i = 0, n = samples.size(); i < n; i++) {
                var sample = samples.get(i);
                out.add(GamepadStateSource.DeviceState.connected(
                        sample.id(), sample.name(), sample.buttons(), sample.axes()));
            }
            return java.util.List.copyOf(out);
        };
    }

    private InputHandlerInternalAccess() { }

    /** A seek or release retry spent this pass without admitting the player's buttons. */
    public static void finishRewindPass(InputHandler input) {
        input.update();
        if (input.coop != null) input.coop.afterRewind();
    }

    public static long acknowledgedFrames(InputHandler input) { return input.menuFrame; }

    public static void backPointerPress(InputHandler input) { input.latchPointerPress(WindowInputCodes.MOUSE_BUTTON_RIGHT); }

    /** Includes physical buttons without a Genesis mapping, without consuming scene events. */
    public static boolean menuPadPressed(InputHandler input) { return input.menuPadPressed(); }

    public static boolean touchPresentation(InputHandler input) {
        return input != null && input.usesTouchPresentation();
    }

    public static void noteTouch(InputHandler input) { input.noteTouchInput(); }

    public static void touchMenuPress(InputHandler input, int key) { input.latchTouchMenuKey(key); }

    public static String keyboardMenuLabel(InputHandler input, String label) {
        if (!input.usesControllerPresentation()) return label;
        if (label.equals(MenuInput.confirmLabel(input))) return "Enter";
        if (label.equals(MenuInput.backLabel(input))) return "Esc";
        if (label.equals(MenuInput.detailsLabel(input))) return "F1";
        if (label.equals(MenuInput.horizontalLabel(input))) return "←→";
        return label.equals("D-Pad U/D") ? "↑↓" : label;
    }

    /** Worker Start is a native pad edge. It never owns a host pause shortcut. */
    public static boolean exclusiveStartPressed(InputHandler input) {
        return input.exclusiveHeldInput != null && input.logical().player1().startPressed();
    }

    /** A DMA-only service retained the controller byte from the previous poll. */
    public static void retainExclusivePoll(InputHandler input) {
        if (input.exclusiveHeldInput != null) input.exclusiveHeldInput.retainUnpolledState();
    }

    /**
     * A run-to-completion input consumer on the window thread. Event collection must
     * finish before entry. Logical re-reads reuse its pad sample, while keyboard/text
     * claims and recorded publications still go through their existing owners.
     * Closing retires the sample; only the consumer's existing update() acknowledges
     * input. In particular setup deferrals and aborts do not invent an acknowledgment.
     */
    public static final class InputPass implements AutoCloseable {
        private final InputHandler input;
        LogicalInputSnapshot gamepad;
        // Recorded gameplay may strip live player presses, while physical text
        // menus retain the original sample until their actual owner acknowledges.
        LogicalInputSnapshot physicalGamepad;
        LogicalInputSnapshot coopRow;
        boolean coopSealed;
        int legacyJump = -1, legacyPause = -1;
        GamepadInputManager.LogicalHistory priorGamepad;
        RetainedGameplayInput carry;
        OrderedGameplayInput.Sample admission;
        final boolean hostControls;
        final boolean observationOnly;
        boolean previewGameplay;
        boolean acknowledged;
        private boolean closed;

        InputPass(InputHandler input, boolean hostControls, boolean observationOnly) {
            this.input = input;
            this.hostControls = hostControls;
            this.observationOnly = observationOnly;
        }

        /**
         * Ends the host scope before invoking the next owner. Only its first input
         * pass inherits this sample; deliberate pumps keep independent passes.
         * A deferral or exception retains the existing unacknowledged-pass policy.
         */
        public void handoff(Runnable nextOwner) {
            java.util.Objects.requireNonNull(nextOwner, "nextOwner");
            if (closed || acknowledged || !hostControls) {
                throw new IllegalStateException("Only an unacknowledged host pass can hand off input");
            }
            closed = true;
            input.handoffInputPass(this, nextOwner);
        }

        @Override public void close() {
            if (!closed) {
                closed = true;
                input.closeInputPass(this);
            }
        }
    }

    /** Host-internal scope, separate from creator API and from simulation admission. */
    public static InputPass openInputPass(InputHandler handler) {
        return handler.openInputPass(false);
    }

    /** Samples host controls without taking the pending gameplay-input bridge. */
    public static InputPass openHostInputPass(InputHandler handler) {
        return handler.openInputPass(true);
    }
    /** Zero-step host service acknowledges its own controls, leaving physical gameplay order pending. */
    public static InputPass openObservationInputPass(InputHandler handler) {
        return handler.openInputPass(false, true);
    }
    /** Retain the same ordered prefix without draining it on a zero-step presentation. */
    public static LogicalInputSnapshot previewGameplayInput(InputHandler handler) {
        return handler.previewGameplayInput();
    }
    /** Host discontinuity/whole-frame claim. Never changes replay or rewind state. */
    public static void discardOrderedGameplayInput(InputHandler handler) {
        if (handler != null) handler.discardOrderedGameplayInput();
    }
    /** Native menu compatibility binding, sharing the consuming logical sample. */
    public static boolean nativeMenuKeyPressed(InputHandler handler, int key) {
        return handler.nativeMenuKeyPressed(key);
    }
    public static TextInputSession textInput(InputHandler handler) { return handler.textInput; }
    public static TextInputSession.Lease captureKeyboardText(InputHandler handler, Object owner) {
        return handler.captureKeyboardText(owner);
    }
    /** Player 1's keyboard Start key, or -1 when there is no handler or binding. */
    public static int player1StartKey(InputHandler handler) {
        InputBindings bindings = handler == null ? null : handler.currentBindings();
        return bindings == null ? -1 : bindings.p1Start();
    }
    /** Player 1's Up control as presented for their last active input device. */
    public static java.util.Optional<String> player1UpLabel(InputHandler handler) {
        var key = ButtonPrompts.keyName(handler.currentBindings().p1Up());
        if (handler.playerControllerStyle(0) != null && (handler.playerUsesControllerPresentation(0) || key.isEmpty())) {
            return java.util.Optional.of("D-pad Up");
        }
        return key;
    }
    /** Player 1's input without the keyboard mapping: pads, or recorded input that owns the row. */
    public static PlayerInputState player1WithoutKeyboard(InputHandler handler) {
        LogicalInputSnapshot snapshot = handler == null ? null : handler.menuWithoutMappedKeyboard();
        return snapshot == null ? PlayerInputState.neutral() : snapshot.player1();
    }
    public static void prepareKeyboardTextConsumer(InputHandler handler, Object owner) {
        if (handler != null) handler.prepareKeyboardTextConsumer(owner);
    }
    public static void releaseKeyboardText(InputHandler handler, Object owner) {
        if (handler != null) handler.releaseKeyboardText(owner);
    }
    /** Temporarily publishes one controlled native row, restoring live/replay ownership even on failure. */
    public static <T> T withNativeInput(InputHandler handler, LogicalInputSnapshot snapshot,
            java.util.function.Supplier<T> row) {
        return handler.withNativeInput(snapshot, row);
    }
    public static void publishNativeStagePlayers(InputHandler handler, PlayerInputState p1, PlayerInputState p2) {
        handler.publishNativeStagePlayers(p1, p2);
    }
    /** Releases only the raw override this host owner actually published. */
    public static boolean clearLogicalOverrideIfSame(InputHandler handler, LogicalInputSnapshot expected) {
        return handler != null && handler.clearLogicalOverrideIfSame(expected);
    }
    public static void retainGameplayInput(InputHandler handler, PlayerInputState player1, PlayerInputState player2) {
        handler.retainGameplayInputForNextRefresh(player1, player2);
    }
    /**
     * While true, Genesis/menu mappings, debug shortcuts and rewind see a neutral pad; physical
     * pad state ({@link InputHandler#capturePhysicalInput()}) and prompt-family tracking remain.
     * The window-level editor HUD owns the pads this way.
     */
    public static void suppressGamepad(InputHandler handler, boolean suppressed) {
        if (handler != null) handler.setGamepadSuppressed(suppressed);
    }
    /**
     * A player's prompt label for one device: the bound key ({@code controller} false) or the physical
     * button on their assigned pad ({@code controller} true). Scenes name the device they track.
     */
    public static java.util.Optional<String> buttonLabel(InputHandler handler, int player,
                                                          ButtonPrompts.Button button, boolean controller) {
        if (handler == null) return java.util.Optional.empty();
        if (player != 0 && player != 1) throw new IllegalArgumentException("Player must be 0 or 1");
        java.util.Objects.requireNonNull(button, "button");
        return controller ? ButtonPrompts.padLabel(handler, player, button)
                : ButtonPrompts.keyLabel(handler, player, button);
    }
    public static void discardRetainedGameplayInput(InputHandler handler) {
        if (handler != null) handler.discardRetainedGameplayInput();
    }
}
