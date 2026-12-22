package starpost.people;

import java.util.Map;

/**
 * One instruction of a heart event's script. Positions are pixels from where the farmer stood
 * when the event began (east is positive), so a scene plays wherever it triggers.
 *
 * @param op         what to do
 * @param who        a villager id, {@code farmer}, or {@code narrator} (for {@link Op#SAY})
 * @param a          an x offset, a count, a duration, a direction or an id, by op
 * @param b          a second number (depth on the farm, walking speed in tenths of a pixel)
 * @param text       words to say, an item id, a flag, an emote or a pose, by op
 * @param pics       the picture version of a line (animals before the translator), or null
 * @param farmer     when set, the step plays only when this hero farms
 * @param messageKey optional catalogue key for {@link Op#SAY}
 * @param messageArgs optional ICU arguments for {@link Op#SAY}
 */
public record Step(Op op, String who, int a, int b, String text, String[] pics, String farmer,
                   String messageKey, Map<String, ?> messageArgs) {
    public Step(Op op, String who, int a, int b, String text, String[] pics, String farmer) {
        this(op, who, a, b, text, pics, farmer, null, null);
    }

    /** The instructions. Blocking ones wait to finish before the next step starts. */
    public enum Op {
        PLACE,
        WALK,
        MOVE,
        FACE,
        EMOTE,
        SAY,
        WAIT,
        GIVE,
        FLAG,
        MUSIC,
        SFX,
        POSE,
        HOP,
        LEAVE,
        FADE,
        TURN_FARMER
    }
}
