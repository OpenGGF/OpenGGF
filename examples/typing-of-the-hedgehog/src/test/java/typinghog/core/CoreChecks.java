package typinghog.core;

import java.util.List;

/** Behaviour checks for the engine-free typing core; run by the engine's TestTypingHedgehogCore. */
public final class CoreChecks {
    public static void main(String[] args) {
        promptForms(); lockingPrefersTheMostUrgentMatch(); errorsDoNotAdvanceOrSteal(); releaseAndHiddenTargets();
        phrasesNeedSpaces(); scoringChainsAndPopups(); speedCountsActiveRowsOnly(); tallyAndGrades();
        assistNeverStopsOnASpace(); multiplexInterruptParksAndResumes();
        perfectComboCarriesAcrossActsAndSurvivesHits();
        System.out.println("11 typing core checks passed");
    }

    private static void eq(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError(expected + " != " + actual);
    }
    private static void yes(boolean value, String what) { if (!value) throw new AssertionError(what); }

    /** An assist that would end before a space stops a letter earlier: a space cannot start a lock. */
    public static void assistNeverStopsOnASpace() {
        var field = new TypingField(false);
        int id = field.add(Prompt.of("the keyboard is mightier", false, false), 100);
        field.assist(id, 12);
        eq(11, field.target(id).progress());
        eq(TypingField.Kind.LOCK, field.type('d').kind());
        eq(id, field.locked());
    }

    public static void promptForms() {
        eq("dont panic", Prompt.of("Don't Panic!", false, false).typed());
        eq("Don't Panic!", Prompt.of("Don't Panic!", true, true).typed());
        eq("dont panic", Prompt.of("  Don't   Panic! ", false, false).typed());
        eq((int) 'd', Prompt.of("Don't", false, false).lead());
        try { Prompt.of("!!!", false, false); throw new AssertionError("empty typed form accepted"); }
        catch (IllegalArgumentException expected) { }
    }

    public static void lockingPrefersTheMostUrgentMatch() {
        var field = new TypingField(false);
        int far = field.add(Prompt.of("motobug", false, false), 300);
        int near = field.add(Prompt.of("moto", false, false), 40);
        var lock = field.type('m');
        eq(TypingField.Kind.LOCK, lock.kind());
        eq(near, lock.target());
        eq(List.of(TypingField.Kind.HIT, TypingField.Kind.HIT, TypingField.Kind.COMPLETE),
                field.type("oto").stream().map(TypingField.Event::kind).toList());
        eq(-1, field.locked());
        eq(TypingField.Kind.LOCK, field.type('M').kind());
        eq(far, field.locked());
    }

    public static void errorsDoNotAdvanceOrSteal() {
        var field = new TypingField(false);
        int ring = field.add(Prompt.of("ring", false, false), 100);
        field.add(Prompt.of("xeno", false, false), 10);
        field.type('r');
        var wrong = field.type('x');
        eq(TypingField.Kind.ERROR, wrong.kind());
        eq(ring, wrong.target());
        eq(1, field.target(ring).progress());
        eq(ring, field.locked());
        eq(TypingField.Kind.ERROR, new TypingField(false).type('q').kind());
    }

    public static void releaseAndHiddenTargets() {
        var field = new TypingField(false);
        int chopper = field.add(Prompt.of("chop", false, false), 50);
        field.type('c');
        eq(TypingField.Kind.RELEASE, field.release().kind());
        eq(-1, field.locked());
        eq(0, field.target(chopper).progress());
        field.setTypeable(chopper, false);
        eq(TypingField.Kind.ERROR, field.type('h').kind());
        var other = field.add(Prompt.of("crab", false, false), 70);
        yes(field.leadInUse('c'), "crab's lead is visible");
        field.setTypeable(chopper, true);
        field.remove(other);
        eq(TypingField.Kind.LOCK, field.type('c').kind());
        eq(chopper, field.locked());
    }

    public static void phrasesNeedSpaces() {
        var field = new TypingField(false);
        int taunt = field.add(Prompt.of("Gotta go!", false, false), 10);
        eq(TypingField.Kind.IGNORED, field.type(' ').kind());
        field.type("gotta");
        eq(TypingField.Kind.ERROR, field.type('g').kind());
        eq(TypingField.Kind.HIT, field.type(' ').kind());
        eq(TypingField.Kind.COMPLETE, field.type("go").getLast().kind());
        yes(field.target(taunt) == null, "completed phrase leaves the field");
    }

    public static void scoringChainsAndPopups() {
        var card = new Scorecard();
        Prompt word = Prompt.of("ring", false, false);
        eq(20, Scorecard.tierPoints(word));
        eq(150, Scorecard.tierPoints(Prompt.of("spin dash", false, false)));
        eq(100, Scorecard.popupValue(0));
        eq(200, Scorecard.popupValue(1));
        eq(500, Scorecard.popupValue(2));
        eq(1000, Scorecard.popupValue(9));
        int first = card.kill(word);
        for (int i = 0; i < 7; i++) card.kill(word);
        int ninth = card.kill(word);
        eq(20, first);
        eq(40, ninth);
        eq(9, card.bestChain());
        card.error();
        eq(0, card.chain());
        card.kill(word);
        card.hitTaken();
        eq(0, card.chain());
        eq(9, card.bestChain());
        eq(4.0, Scorecard.multiplier(1000));
    }

    public static void speedCountsActiveRowsOnly() {
        var card = new Scorecard();
        for (int i = 0; i < 300; i++) card.keystroke();
        eq(0.0, card.wpm());
        for (int i = 0; i < 3600; i++) card.activeRow();
        eq(60.0, card.wpm());
        card.error();
        yes(Math.abs(card.accuracy() - 300 / 301.0) < 1e-9, "accuracy");
    }

    public static void tallyAndGrades() {
        eq("S", Scorecard.grade(80, 1.0, 0));
        eq("A", Scorecard.grade(80, 1.0, 1));
        eq("E", Scorecard.grade(10, 0.8, 3));
        var card = new Scorecard();
        Prompt word = Prompt.of("ring", false, false);
        for (int i = 0; i < 250; i++) card.keystroke();
        for (int i = 0; i < 3600; i++) card.activeRow();
        card.kill(word);
        var tally = card.tally(12);
        eq(5_000L, tally.speedBonus());
        eq(10_000L, tally.accuracyBonus());
        eq(1_200L, tally.ringBonus());
        eq(5_000L, tally.perfectBonus());
        eq("B", tally.grade());
    }

    /** Interrupt targets park the locked phrase, lose ties to it, and resume on complete/release/remove. */
    public static void multiplexInterruptParksAndResumes() {
        // 1. Park and resume on interrupt completion.
        var field = new TypingField(false);
        int phrase = field.add(Prompt.of("spin attack", false, false), 100);
        int dodge = field.addInterrupt(Prompt.of("duck", false, false), 60);
        field.type("spin");
        eq(phrase, field.locked());
        eq(4, field.target(phrase).progress());
        var lockDodge = field.type('d');
        eq(TypingField.Kind.LOCK, lockDodge.kind());
        eq(dodge, lockDodge.target());
        eq(dodge, field.locked());
        eq(phrase, field.parked());
        eq(4, field.target(phrase).progress());
        var doneDodge = field.type("uck").getLast();
        eq(TypingField.Kind.COMPLETE, doneDodge.kind());
        eq(dodge, doneDodge.target());
        yes(doneDodge.perfect(), "clean dodge completes as perfect");
        eq(phrase, field.locked());
        eq(-1, field.parked());
        eq(4, field.target(phrase).progress());
        var donePhrase = field.type(" attack").getLast();
        eq(TypingField.Kind.COMPLETE, donePhrase.kind());
        eq(phrase, donePhrase.target());
        yes(donePhrase.perfect(), "clean resumed phrase completes as perfect");

        // 2. Tie between locked prompt's next expected char and interrupt lead: locked prompt wins.
        var tieField = new TypingField(false);
        int lockedPhrase = tieField.add(Prompt.of("spin attack", false, false), 100);
        int tieDodge = tieField.addInterrupt(Prompt.of("pass", false, false), 10);
        tieField.type('s');
        var tieHit = tieField.type('p');
        eq(TypingField.Kind.HIT, tieHit.kind());
        eq(lockedPhrase, tieHit.target());
        eq(lockedPhrase, tieField.locked());
        eq(-1, tieField.parked());
        eq(2, tieField.target(lockedPhrase).progress());
        eq(0, tieField.target(tieDodge).progress());

        // 3. Backspace on interrupt abandons it and resumes parked phrase without resetting parked progress.
        var bsField = new TypingField(false);
        int bsPhrase = bsField.add(Prompt.of("spin attack", false, false), 100);
        int bsDodge = bsField.addInterrupt(Prompt.of("duck", false, false), 60);
        bsField.type("spin");
        bsField.type("du");
        eq(bsDodge, bsField.locked());
        eq(bsPhrase, bsField.parked());
        var rel = bsField.release();
        eq(TypingField.Kind.RELEASE, rel.kind());
        eq(bsDodge, rel.target());
        eq(0, bsField.target(bsDodge).progress());
        eq(bsPhrase, bsField.locked());
        eq(-1, bsField.parked());
        eq(4, bsField.target(bsPhrase).progress());
        var afterBs = bsField.type(" attack").getLast();
        eq(TypingField.Kind.COMPLETE, afterBs.kind());
        yes(!afterBs.perfect(), "backspace disqualifies resumed phrase from perfect");

        // 4. Interrupt removed mid-typing automatically re-locks parked phrase at saved progress.
        var remField = new TypingField(false);
        int remPhrase = remField.add(Prompt.of("spin attack", false, false), 100);
        int remDodge = remField.addInterrupt(Prompt.of("duck", false, false), 60);
        remField.type("spin");
        remField.type("du");
        remField.remove(remDodge);
        eq(remPhrase, remField.locked());
        eq(-1, remField.parked());
        eq(4, remField.target(remPhrase).progress());
        eq(TypingField.Kind.HIT, remField.type(' ').kind());
        eq(5, remField.target(remPhrase).progress());
    }

    /** Perfect combo carries across acts, awards every tenth word, survives hits, breaks on errors. */
    public static void perfectComboCarriesAcrossActsAndSurvivesHits() {
        var act1 = new Scorecard();
        Prompt word = Prompt.of("ring", false, false);
        for (int i = 0; i < 8; i++) {
            act1.kill(word);
            eq(0, act1.perfectWord());
        }
        eq(8, act1.perfectCombo());
        eq(8, act1.bestPerfectCombo());

        // Taking a hit breaks chain, NOT perfect combo.
        act1.hitTaken();
        eq(0, act1.chain());
        eq(8, act1.perfectCombo());

        // Carry live combo across the act boundary into act 2.
        var act2 = new Scorecard(act1.perfectCombo());
        eq(8, act2.perfectCombo());
        eq(0, act2.bestPerfectCombo());
        eq(0, act2.perfectWord()); // 9
        eq(9, act2.perfectCombo());
        eq(9, act2.bestPerfectCombo());
        long beforeTier = act2.score();
        int bonus = act2.perfectWord(); // 10 -> PERFECT x10
        eq(500, bonus);
        eq(beforeTier + 500, act2.score());
        eq(10, act2.perfectCombo());
        eq(10, act2.bestPerfectCombo());

        // A typing error breaks perfect combo, preserving act best.
        act2.error();
        eq(0, act2.perfectCombo());
        eq(10, act2.bestPerfectCombo());

        // Completing a word that had an error mid-word is NOT perfect.
        var field = new TypingField(false);
        field.add(word, 100);
        field.type("ri");
        eq(TypingField.Kind.ERROR, field.type('x').kind());
        var done = field.type("ng").getLast();
        eq(TypingField.Kind.COMPLETE, done.kind());
        yes(!done.perfect(), "word with mid-word error is not perfect");
    }
}
