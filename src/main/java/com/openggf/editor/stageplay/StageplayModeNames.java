package com.openggf.editor.stageplay;

import com.openggf.i18n.UiMessages;
import com.openggf.stageplay.StageplayDocument.ActorKey;
import com.openggf.stageplay.StageplayDocument.Facing;
import com.openggf.stageplay.StageplayDocument.Interpolation;
import com.openggf.stageplay.StageplayDocument.ObjectMode;
import com.openggf.stageplay.StageplayDocument.PlayerMode;
import com.openggf.stageplay.StageplayDocument.PlayerModeKey;
import com.openggf.stageplay.StageplayDocument.PuppetCommand;
import com.openggf.stageplay.StageplayDocument.PuppetCommandKind;
import com.openggf.stageplay.StageplayDocument.PuppetTrack;
import com.openggf.stageplay.StageplayDocument.SceneChange;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Creator vocabulary for Stageplay performance modes and the player Live/Posed switch edits.
 *
 * <p>Every actor is Live (the game drives it) or Posed (hand-keyed); objects can also be Held
 * (frozen and moved). The saved names keep the v9 spelling ({@code FREE}, {@code PUPPET},
 * {@code POSE}, puppet tracks) so existing files load unchanged; only the labels differ.
 */
public final class StageplayModeNames {
    private StageplayModeNames() { }

    /** Player performance chosen in Actor properties: {@code LIVE} or {@code POSED}. */
    public static PlayerMode playerMode(String value) {
        return switch (value.strip().toUpperCase(Locale.ROOT)) {
            case "LIVE", "PUPPET" -> PlayerMode.LIVE;
            case "POSED", "POSER", "POSE" -> PlayerMode.POSED;
            default -> throw new IllegalArgumentException(
                    UiMessages.text("editor.stageplay_workspace.performance_must_be_puppet_or_poser_6akrq2"));
        };
    }

    /** Object performance: Live runs native code, Held is frozen and moved, Posed is hand-keyed. */
    public static ObjectMode objectMode(String value) {
        return switch (value.strip().toUpperCase(Locale.ROOT)) {
            case "LIVE", "FREE" -> ObjectMode.FREE;
            case "HELD", "PUPPET" -> ObjectMode.PUPPET;
            case "POSED", "POSE" -> ObjectMode.POSE;
            default -> throw new IllegalArgumentException(
                    UiMessages.text("editor.stageplay_object_authoring.mode_must_be_live_held_or_posed"));
        };
    }

    public static String objectName(ObjectMode mode) {
        return switch (mode) {
            case FREE -> "LIVE";
            case PUPPET -> "HELD";
            case POSE -> "POSED";
        };
    }

    /**
     * Stops simulation at {@code frame}: the player is shown from {@code posedKey} until the next hand-back.
     * Live actions inside the new Posed interval are removed and held actions end at the switch.
     */
    public static PuppetTrack switchToPosed(PuppetTrack track, int frame) {
        if (track.modeAt(frame) != PlayerMode.LIVE)
            throw new IllegalArgumentException(UiMessages.text("editor.stageplay_workspace.mode_switch_needs_live_player"));
        return withSwitch(track, frame, PlayerMode.POSED);
    }

    /** Native physics resumes at {@code frame} from the posed key's position with zero speed. */
    public static PuppetTrack handBack(PuppetTrack track, int frame) {
        if (track.modeAt(frame) != PlayerMode.POSED)
            throw new IllegalArgumentException(UiMessages.text("editor.stageplay_workspace.mode_switch_needs_posed_player"));
        return withSwitch(track, frame, PlayerMode.LIVE);
    }

    /** Removes the switch at {@code frame}; a following switch that no longer changes the mode goes too. */
    public static PuppetTrack removeSwitch(PuppetTrack track, int frame) {
        var modes = new ArrayList<>(track.modes());
        modes.removeIf(k -> k.frame() == frame);
        return prune(track.withModes(canonical(modes)));
    }

    public static boolean switchesAt(PuppetTrack track, int frame) {
        return track != null && track.modes().stream().anyMatch(k -> k.frame() == frame);
    }

    /** A hand-back key: native physics owns animation and scale, so only placement and facing remain. */
    public static ActorKey handBackKey(int frame, double x, double y, Facing facing, boolean visible) {
        return new ActorKey(frame, x, y, 0, -1, facing, visible, 1, Interpolation.HOLD);
    }

    private static PuppetTrack withSwitch(PuppetTrack track, int frame, PlayerMode mode) {
        var modes = new ArrayList<>(track.modes());
        modes.removeIf(k -> k.frame() == frame);
        modes.add(new PlayerModeKey(frame, mode));
        modes.sort(Comparator.comparingInt(PlayerModeKey::frame));
        return prune(track.withModes(canonical(modes)));
    }

    /** Switches must alternate from Live; a switch that repeats the current mode is redundant. */
    private static List<PlayerModeKey> canonical(List<PlayerModeKey> modes) {
        var result = new ArrayList<PlayerModeKey>();
        PlayerMode current = PlayerMode.LIVE;
        for (var key : modes) {
            if (key.mode() == current) continue;
            result.add(key); current = key.mode();
        }
        return result;
    }

    /** Actions cannot run while Posed; a held button is released at the switch. */
    private static PuppetTrack prune(PuppetTrack track) {
        var commands = new ArrayList<PuppetCommand>();
        for (var c : track.commands()) {
            if (track.modeAt(c.frame()) != PlayerMode.LIVE) continue;
            boolean held = c.kind() == PuppetCommandKind.JUMP || c.kind() == PuppetCommandKind.HOVER
                    || c.kind() == PuppetCommandKind.CROUCH || c.kind() == PuppetCommandKind.LOOK_UP;
            int end = c.frame() + c.holdFrames();
            if (held && track.nextSwitch(c.frame(), end) < end) {
                int hold = track.nextSwitch(c.frame(), end) - c.frame();
                if (hold < 1) continue;
                c = new PuppetCommand(c.id(), c.frame(), c.kind(), c.x(), c.y(), c.urgency(), hold, c.target(),
                        c.condition(), c.timeoutFrames(), c.motion());
            }
            commands.add(c);
        }
        return track.withCommands(commands);
    }

    /** Frames where native physics starts: scene entries and hand-backs. */
    static boolean liveEntry(PuppetTrack track, List<SceneChange> changes, int frame) {
        return frame == 0 || changes.stream().anyMatch(c -> c.frame() == frame)
                || track != null && track.handsBackAt(frame);
    }
}
