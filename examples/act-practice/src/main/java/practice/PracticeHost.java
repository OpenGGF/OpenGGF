package practice;

import com.openggf.control.PhysicalGamepad;
import com.openggf.mods.ModMessages;
import com.openggf.mods.run.GhostPose;
import com.openggf.mods.run.PlayerPose;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.scene.SceneStorage;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.LevelOverlayCanvas;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Times the act from the first input to the completion signal, records the player's pose every
 * step, and replays the previous attempt as a ghost. The best time per game is kept in storage.
 */
public final class PracticeHost implements RunHost {
    private static final String COMPACT_EXTRA = " .:-_/+><=!?%[]()*, '&;@$#";
    private RunHandle handle;
    private boolean retryHeld;
    private SceneStorage storage;
    private ModMessages messages;
    private String game = "";
    private List<PlayerPose> previous = List.of();
    private final List<PlayerPose> current = new ArrayList<>();
    private int firstInputStep = -1;
    private int finishStep = -1;
    private int lastTimeFrames = -1;
    private int bestFrames = -1;
    private boolean saveEligible = true;
    private String saveNoticeId = "";
    private final java.util.Map<String, Integer> dirtyBests = new java.util.LinkedHashMap<>();
    private final java.util.Set<String> rejectedFiles = new java.util.HashSet<>();

    void prepare(String game, SceneStorage storage) {
        prepare(game, storage, null);
    }

    void prepare(String game, SceneStorage storage, ModMessages messages) {
        if (!this.game.equals(game)) {
            current.clear();
            previous = List.of();
        }
        this.game = game;
        this.storage = storage;
        this.messages = messages;
        try {
            var input = storage.read(bestFile());
            boolean present = input.isPresent() || storage.list().contains(bestFile());
            bestFrames = input.map(PracticeHost::parse).orElse(-1);
            saveEligible = !present || bestFrames >= 0;
        } catch (RuntimeException unreadable) { bestFrames = -1; saveEligible = false; }
        if (!saveEligible) rejectedFiles.add(bestFile()); else rejectedFiles.remove(bestFile());
        if (dirtyBests.containsKey(bestFile())) {
            int pending = dirtyBests.get(bestFile());
            bestFrames = bestFrames < 0 ? pending : Math.min(bestFrames, pending);
        }
        saveNoticeId = saveEligible ? "" : "save.preserved";
        retrySave();
    }

    void attach(RunHandle handle) {
        this.handle = handle;
        retryHeld = false;
    }

    @Override
    public void onLevelReady(RunLevelStart start) {
        if (!current.isEmpty()) {
            previous = List.copyOf(current);
        }
        current.clear();
        firstInputStep = -1;
        finishStep = -1;
    }

    @Override
    public boolean admitStep(RunInput input) {
        // The touch B and C discs report the south and east pad buttons.
        // One deliberate chord per retry, even across the reload.
        var physical = input.physicalInput();
        boolean chord = physical.buttonDown(Integer.MAX_VALUE, PhysicalGamepad.BUTTON_A)
                && physical.buttonDown(Integer.MAX_VALUE, PhysicalGamepad.BUTTON_B);
        boolean retry = chord && !retryHeld && !input.resumedAfterPause();
        retryHeld = chord;
        if (handle != null && (retry || input.keyPressed(SceneKeys.R))) {
            retrySave();
            handle.retry();
        }
        return true;
    }

    @Override
    public void afterStep(RunStep step) {
        if (step.ordinal() % 60 == 0) retrySave();
        if (finishStep >= 0) {
            return;
        }
        current.add(step.player());
        int index = current.size() - 1;
        if (firstInputStep < 0 && step.heldMask() != 0) {
            firstInputStep = index;
        }
        if (step.actComplete() && firstInputStep >= 0) {
            finishStep = index;
            lastTimeFrames = finishStep - firstInputStep;
            if (bestFrames < 0 || lastTimeFrames < bestFrames) {
                bestFrames = lastTimeFrames;
                if (saveEligible) dirtyBests.put(bestFile(), bestFrames);
                retrySave();
            }
        }
    }

    @Override
    public List<GhostPose> ghosts() {
        if (previous.isEmpty() || current.isEmpty()) {
            return List.of();
        }
        PlayerPose pose = previous.get(Math.min(current.size() - 1, previous.size() - 1));
        return List.of(new GhostPose("previous", "sonic", pose, t("ghost.last"), 1f));
    }

    @Override
    public void drawOverlay(LevelOverlayCanvas canvas) {
        int frames = finishStep >= 0 ? lastTimeFrames
                : firstInputStep >= 0 ? current.size() - 1 - firstInputStep : 0;
        String line = bestFrames >= 0
                ? t("hud.timer_best", Map.of("time", format(frames), "best", format(bestFrames)))
                : format(frames);
        String notice = persistenceNotice();
        if (!notice.isEmpty()) drawText(canvas, notice, 4, 16, 0xFFFFDA24);
        drawText(canvas, line, canvas.width() - 4 - measureText(canvas, line), 4, 0xFFFFFFFF);
    }

    private static void drawText(LevelOverlayCanvas canvas, String text, int x, int y, int argb) {
        if (fitsCompact(text)) {
            CompactFont.shadowed(canvas, text, x, y, 1, argb, 0xC0000000);
        } else {
            canvas.text(text, x, y, argb);
        }
    }

    private static int measureText(LevelOverlayCanvas canvas, String text) {
        return fitsCompact(text) ? CompactFont.width(text, 1) : canvas.textWidth(text);
    }

    private static boolean fitsCompact(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean asciiAlnum = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
            if (!asciiAlnum && COMPACT_EXTRA.indexOf(c) < 0) return false;
        }
        return true;
    }

    private String t(String id) {
        return messages != null ? messages.text(id) : id;
    }

    private String t(String id, Map<String, ?> args) {
        return messages != null ? messages.text(id, args) : id;
    }

    @Override
    public void onRunEnded(RunEndReason reason) {
        retrySave();
        handle = null;
    }

    void retrySave() {
        if (storage == null) return;
        var pending = dirtyBests.entrySet().iterator();
        while (pending.hasNext()) {
            var entry = pending.next();
            if (rejectedFiles.contains(entry.getKey())) continue;
            boolean written;
            try { written = storage.write(entry.getKey(), Integer.toString(entry.getValue())); }
            catch (RuntimeException unavailable) { written = false; }
            if (written) pending.remove();
        }
        if (!saveEligible) saveNoticeId = "save.preserved";
        else saveNoticeId = dirtyBests.isEmpty() ? "" : "save.retrying";
    }

    String persistenceNotice() { return saveNoticeId.isEmpty() ? "" : t(saveNoticeId); }
    String persistenceNoticeId() { return saveNoticeId; }

    /** The game the last practice run was prepared for, or empty. */
    String game() { return game; }

    /**
     * The best time saved for {@code game}, or -1 when there is none or it cannot be read; the menu
     * shows it before a run. Reading never writes, so a rejected file stays as it is.
     */
    static int storedBest(SceneStorage storage, String game) {
        if (storage == null) return -1;
        try {
            return storage.read("best-" + game + ".txt").map(PracticeHost::parse).orElse(-1);
        } catch (RuntimeException unreadable) {
            return -1;
        }
    }

    int lastTimeFrames() {
        return lastTimeFrames;
    }

    int bestFrames() {
        return bestFrames;
    }

    private String bestFile() {
        return "best-" + game + ".txt";
    }

    private static int parse(String text) {
        try {
            int value = Integer.parseInt(text.trim());
            return value >= 0 ? value : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    /**
     * Frames at 60 Hz as m:ss.cc, the form Time Attack uses. Every character is in the compact
     * overlay face (it has no double quote, which the older m'ss"cc form needed).
     */
    static String format(int frames) {
        if (frames < 0) {
            return "-:--.--";
        }
        int centis = frames * 100 / 60;
        return "%d:%02d.%02d".formatted(centis / 6000, centis / 100 % 60, centis % 100);
    }
}
