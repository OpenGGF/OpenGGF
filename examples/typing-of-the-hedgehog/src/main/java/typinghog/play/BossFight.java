package typinghog.play;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import typinghog.core.Prompt;
import typinghog.core.TypingField;

/**
 * The act's boss as the typing layer sees it: its prompts, its hit pips and when it is beaten.
 * {@link GenuineBoss} drives the stock boss object of a forward rail's endpoint; {@link Boss}
 * draws a ROM-art puppet where no stock boss is live (selected sections, Boss Rush).
 */
interface BossFight {
    /** Short (3–5 letter) dodge words, space-separated (literal constant for the mod validator). */
    String DODGE_WORDS = "duck hop jump leap dash clear vault evade skip bound flip roll tuck zip";

    /**
     * Picks a short (3–5 letter) dodge word whose lead avoids the locked/parked prompt's next
     * expected character and leads already in use when possible. {@code preferred} may be a single
     * word or a space-separated preferred pool (e.g. stock bosses' 3-letter pool).
     */
    static String pickDodgeWord(TypingField field, SplittableRandom random, String preferred, boolean capitals) {
        int lockedNext = field.expectedChar();
        int parkedNext = field.parkedExpectedChar();
        if (preferred != null && !preferred.isEmpty()) {
            List<String> prefClean = new ArrayList<>();
            for (String word : preferred.split(" ")) {
                if (word.isEmpty()) continue;
                int lead = Prompt.of(word, capitals, false).lead();
                if (lead != lockedNext && lead != parkedNext && !field.leadInUse(lead)) prefClean.add(word);
            }
            if (!prefClean.isEmpty()) return prefClean.get(random.nextInt(prefClean.size()));
        }
        String[] words = DODGE_WORDS.split(" ");
        List<String> clean = new ArrayList<>();
        List<String> avoidNext = new ArrayList<>();
        for (String word : words) {
            int lead = Prompt.of(word, capitals, false).lead();
            if (lead == lockedNext || lead == parkedNext) continue;
            avoidNext.add(word);
            if (!field.leadInUse(lead)) clean.add(word);
        }
        List<String> pool = !clean.isEmpty() ? clean : !avoidNext.isEmpty() ? avoidNext : List.of(words);
        return pool.get(random.nextInt(pool.size()));
    }

    void advance(Course course, Encounter encounter);
    void onKey(Course course, TypingField.Event event);
    void onComplete(Course course, Encounter encounter, int target);

    /** Beaten, and its defeat presentation is over: the tally may start. */
    boolean defeated();
    boolean owns(int target);
    /** The prompt a demo typist should prefer (a dodge, else the quiz's right answer), or -1. */
    int correctTarget();
    /** The open dodge word, or -1: the demo typist types it at reflex speed. */
    default int dodgeTarget() { return -1; }
    /** Prompts currently shown (empty while closed). */
    int[] openTargets();
    String question();
    int targetX(int target, int ordinal, int total);
    int targetBottom(int target, int ordinal, int total);
    int windowRows();
    int hitCount();
    int hits();
}
