package com.openggf.android;

import android.content.Context;
import android.graphics.Matrix;
import android.os.Build;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import com.openggf.platform.text.Composition;
import com.openggf.platform.HostWindow;

final class GameView extends SurfaceView {
    private final AndroidSession session;
    private final InputMethodManager ime;
    private boolean editing;
    private GameInput connection;

    GameView(Context context, AndroidSession session) {
        super(context);
        this.session = session;
        ime = context.getSystemService(InputMethodManager.class);
        setFocusableInTouchMode(true);
        requestFocus();
    }

    boolean dispatchEngineKey(KeyEvent event) {
        int action = event.getAction();
        if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return false;
        boolean down = action == KeyEvent.ACTION_DOWN;
        int key = event.getKeyCode();
        if ((AndroidGamepads.button(key) >= 0 || key == KeyEvent.KEYCODE_BUTTON_L2 || key == KeyEvent.KEYCODE_BUTTON_R2)
                && AndroidGamepads.isController(event.getDevice())) {
            if (down && event.getRepeatCount() == 0) session.host.audioFocus.controlPressed();
            Runnable sample = session.gamepads.key(event.getDeviceId(), key, down);
            session.postEvent(events -> sample.run());
            return true;
        }
        int translated = AndroidKeys.translate(key);
        if (translated < 0) return false;
        int modifiers = AndroidKeys.modifiers(event);
        int keyAction = down ? event.getRepeatCount() == 0 ? 1 : 2 : 0;
        if (keyAction == 1 && !editing && !KeyEvent.isModifierKey(key)) session.host.audioFocus.controlPressed();
        int unicode = event.getUnicodeChar();
        boolean text = editing && down && !event.isCtrlPressed() && !event.isMetaPressed()
                && Character.isValidCodePoint(unicode) && unicode >= 32 && unicode != 127;
        session.postEvent(events -> {
            events.key(translated, keyAction, modifiers);
            if (text) events.character(unicode);
        });
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                    queueTouch(event, event.getActionIndex(), HostWindow.TouchAction.DOWN);
            case MotionEvent.ACTION_UP -> queueTouch(event, event.getActionIndex(), HostWindow.TouchAction.UP);
            case MotionEvent.ACTION_POINTER_UP -> {
                boolean canceled = Build.VERSION.SDK_INT >= 33 && (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0;
                queueTouch(event, event.getActionIndex(),
                        canceled ? HostWindow.TouchAction.CANCEL : HostWindow.TouchAction.UP);
            }
            case MotionEvent.ACTION_MOVE -> {
                for (int i = 0; i < event.getPointerCount(); i++)
                    queueTouch(event, i, HostWindow.TouchAction.MOVE);
            }
            case MotionEvent.ACTION_CANCEL -> {
                for (int i = 0; i < event.getPointerCount(); i++)
                    queueTouch(event, i, HostWindow.TouchAction.CANCEL);
            }
            default -> { return false; }
        }
        return true;
    }

    private void queueTouch(MotionEvent event, int index, HostWindow.TouchAction action) {
        int id = event.getPointerId(index);
        float x = event.getX(index), y = event.getY(index);
        // A control press queued before the unplug must not authorise speaker playback.
        var recover = action == HostWindow.TouchAction.DOWN ? session.host.audioFocus.recovery() : null;
        session.postEvent(events -> {
            if (events.touch(id, action, x, y) && recover != null) recover.run();
        });
    }

    boolean editing() { return editing; }

    void editText(boolean active) {
        if (editing == active) return;
        editing = active;
        connection = null;
        requestFocus();
        ime.restartInput(this);
        if (active) ime.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT);
        else ime.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    void resetComposition() {
        connection = null;
        ime.restartInput(this);
        session.postEvent(events -> events.composition(Composition.EMPTY));
    }

    @Override public boolean onCheckIsTextEditor() { return editing; }
    @Override public InputConnection onCreateInputConnection(EditorInfo info) {
        if (!editing) return null;
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        info.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE;
        info.initialSelStart = info.initialSelEnd = 0;
        connection = new GameInput();
        return connection;
    }

    void caret(float x, float y, float height) {
        if (connection == null || !connection.monitorCursor) return;
        var matrix = new Matrix();
        transformMatrixToGlobal(matrix);
        ime.updateCursorAnchorInfo(this, new CursorAnchorInfo.Builder().setMatrix(matrix)
                .setInsertionMarkerLocation(x, y, y + height, y + height, CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION)
                .build());
        if (connection.singleCursorUpdate) connection.monitorCursor = false;
    }

    private final class GameInput extends BaseInputConnection {
        private String composing = "";
        private boolean monitorCursor;
        private boolean singleCursorUpdate;

        GameInput() { super(GameView.this, true); }
        private boolean current() { return editing && connection == this; }

        @Override public boolean commitText(CharSequence text, int newCursorPosition) {
            if (!current()) return false;
            composing = "";
            int[] codepoints = text == null ? new int[0] : text.toString().codePoints().toArray();
            session.postEvent(events -> {
                events.composition(Composition.EMPTY);
                for (int cp : codepoints) events.character(cp);
            });
            return true;
        }

        @Override public boolean setComposingText(CharSequence text, int newCursorPosition) {
            if (!current()) return false;
            composing = text == null ? "" : text.toString();
            int[] codepoints = composing.codePoints().limit(Composition.MAX_CODEPOINTS + 1L).toArray();
            int caret = newCursorPosition > 0 ? codepoints.length + newCursorPosition - 1 : newCursorPosition;
            session.postEvent(events -> {
                try {
                    events.composition(Composition.fromCodepoints(codepoints, new int[] {codepoints.length}, -1, caret));
                } catch (IllegalArgumentException malformed) {
                    events.malformedComposition();
                }
            });
            return true;
        }

        @Override public boolean finishComposingText() {
            return current() && commitText(composing, 1);
        }

        @Override public boolean deleteSurroundingText(int before, int after) {
            if (!current()) return false;
            enqueueEditingKey(259, before);
            enqueueEditingKey(261, after);
            return true;
        }

        @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) {
            return deleteSurroundingText(before, after);
        }

        @Override public boolean sendKeyEvent(KeyEvent event) {
            return current() && dispatchEngineKey(event);
        }

        @Override public boolean performEditorAction(int action) {
            if (!current()) return false;
            enqueueEditingKey(257, 1);
            return true;
        }

        private void enqueueEditingKey(int key, int count) {
            session.postEvent(events -> {
                for (int i = 0; i < Math.min(count, Composition.MAX_CODEPOINTS); i++) {
                    events.key(key, 1, 0);
                    events.key(key, 0, 0);
                }
            });
        }

        @Override public boolean requestCursorUpdates(int mode) {
            singleCursorUpdate = (mode & InputConnection.CURSOR_UPDATE_MONITOR) == 0;
            monitorCursor = mode != 0;
            return true;
        }
    }
}
