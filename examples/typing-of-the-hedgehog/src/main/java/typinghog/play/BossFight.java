package typinghog.play;

import typinghog.core.TypingField;

/**
 * The act's boss as the typing layer sees it: its prompts, its hit pips and when it is beaten.
 * {@link GenuineBoss} drives the stock boss object of a forward rail's endpoint; {@link Boss}
 * draws a ROM-art puppet where no stock boss is live (selected sections, Boss Rush).
 */
interface BossFight {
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
