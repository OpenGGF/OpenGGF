package sitarhero.ui;

import com.openggf.mods.scene.SceneCanvas;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import sitarhero.controls.ControlSettings;
import sitarhero.model.Chart;
import sitarhero.model.ChartNote;
import sitarhero.model.RhythmSession;

/** Presentation checks compiled with the external example, like RhythmChecks. */
public final class UiChecks {
    public static void main(String[] args) {
        menuTextKeepsClausesAndSpellsPercent(); missFlashesTheMissedLanesTargets(); longLinesTakeNarrowLettersBeforeTheyAreCut();
        footersKeepTheKeysThatMatter(); splitCalloutsStayInTheirHalf();
        System.out.println("5 external UI checks passed");
    }

    /** The game's menu font has no semicolon or percent sign: hints keep their full stop. */
    private static void menuTextKeepsClausesAndSpellsPercent() {
        eq("TOUR EVERY INSTALLED GAME. MAIN ACTS OPEN THE NEXT WORLD",
                NativeType.menuText("Tour every installed game; main acts open the next world"));
        eq("RENDERING ROM MUSIC 42 PERCENT", NativeType.menuText("Rendering ROM music 42%"));
        eq("SONIC  SITAR", NativeType.menuText("Sonic / Sitar"));
    }

    /** A missed note's targets go dark for a moment; the other lanes and a later tick keep their colour. */
    private static void missFlashesTheMissedLanesTargets() {
        var session = new RhythmSession(new Chart(List.of(new ChartNote(1_000, 1_000, 2, false, -1, 0),
                new ChartNote(5_000, 5_000, 1, false, -1, 0)), 10_000, 500), false, 1_000);
        var view = new HighwayView();
        view.observe(session, 0);
        session.advance(1_200);
        eq(1, session.misses());
        view.observe(session, 10);
        List<int[]> targets = new ArrayList<>();
        var canvas = (SceneCanvas) Proxy.newProxyInstance(UiChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> {
                    if (method.getName().equals("fill") && (int) values[2] == 13 && (int) values[3] == 13)
                        targets.add(new int[] {(int) values[0], (int) values[4]});
                    return method.getReturnType() == int.class ? 0 : null;
                });
        view.draw(canvas, session, 1_200, 1_000, new ControlSettings(), false, 4, 0, 20, 200, 160, 11);
        eq(4, targets.size());
        eq(HighwayView.MISSED_TARGET, targets.get(1)[1]);
        for (int lane : new int[] {0, 2, 3}) yes(targets.get(lane)[1] != HighwayView.MISSED_TARGET, "only the missed lane goes dark");
        targets.clear();
        view.draw(canvas, session, 1_200, 1_000, new ControlSettings(), false, 4, 0, 20, 200, 160, 30);
        for (int[] target : targets) yes(target[1] != HighwayView.MISSED_TARGET, "the flash is brief");
    }

    /** The host draws 10 pixels a letter here and the narrow letters take about 6, so half as many again fit before a cut. */
    private static void longLinesTakeNarrowLettersBeforeTheyAreCut() {
        var latin = canvas(12);
        eq("\u00c9TAPE", SitarUi.fit(latin, "\u00c9TAPE", 50));
        String whole = SitarUi.fit(latin, "MUSICIEN PR\u00caT", 100);
        yes(NativeType.narrow(whole), "too wide for the usual letters: " + whole);
        eq("MUSICIEN PR\u00caT", NativeType.words(whole));
        yes(SitarUi.width(latin, whole) <= 100, "narrow letters fit");
        String cut = SitarUi.fit(latin, "MUSICIEN PR\u00caT", 50);
        yes(cut.endsWith("\u2026") && SitarUi.width(latin, cut) <= 50, "cut last: " + cut);
        // One row that needs narrow letters takes its neighbours with it.
        for (String row : SitarUi.fitRows(latin, List.of("\u00c9TAPE", "MUSICIEN PR\u00caT"), 100, false))
            yes(NativeType.narrow(row), "one face for rows that belong together: " + row);
        // Joined scripts have no narrow letters; a French mark never starts a line.
        yes(!NativeType.narrow(SitarUi.fit(canvas(20), "\u0646\u06cc\u0627 \u0631\u06cc\u06a9\u0627\u0631\u0688", 50)), "Urdu keeps the host's letters");
        eq(List.of("NOUVEAU", "RECORD !"), SitarMessages.wrapLines("NOUVEAU RECORD !", 140, text -> text.length() * 10, "fr"));
        eq(List.of("SONIC ON SITAR /", "EASY"), SitarMessages.wrapLines("SONIC ON SITAR / EASY", 170, text -> text.length() * 10, "en"));
    }

    /** A footer grows to three rows at most, and Enter's and Escape's hints are the last to go. */
    private static void footersKeepTheKeysThatMatter() {
        eq("ENTER / A: SELECT   ESC / B: BACK",
                SitarUi.keptHints("ENTER / A: SELECT / TAB: SETTINGS / ESC / B: BACK", 240, text -> text.length() * 6));
        int one = SitarUi.footerHeight(canvas(12), "SONIC / SITAR", "", "de"), two = SitarUi.footerHeight(canvas(12), "SONIC / SITAR", "ESC / B: ZUR\u00dcCK", "de");
        int most = SitarUi.footerHeight(canvas(12), "IP-ADRESSE:PORT / LAN ODER TCP-PORTFREIGABE",
                "TIPPEN / R\u00dcCKTASTE / ; F\u00dcR DOPPELPUNKT / ENTER: SPEICHERN", "de");
        yes(one < two && two < most && most <= 38, "footer heights " + one + ", " + two + ", " + most);
    }

    /**
     * In split play every callout band, number and word stays inside its player's half at 320 and
     * 400 wide, in the ROM's lettering and in the host's, for English, German and Hindi words.
     */
    private static void splitCalloutsStayInTheirHalf() {
        for (int width : new int[] {320, 400}) for (boolean rom : new boolean[] {true, false})
            for (String[] call : new String[][] {{"50", "NOTE STREAK"}, {"150", "NOTEN-SERIE"}, {"", "STAR POWER"},
                    {"", "STERNENKRAFT"}, {"100", "\u0928\u094b\u091f \u0938\u093f\u0932\u0938\u093f\u0932\u093e"}}) {
                int half = width / 2;
                // The split highways sit left of their half's middle; the performer takes the right.
                for (int[] side : new int[][] {{0, half - 1, 12 + (half - 84) / 2}, {half + 1, width, half + 12 + (half - 84) / 2}}) {
                    List<int[]> marks = new ArrayList<>();
                    SitarUi.callout(recording(width, rom, marks), call[0], call[1], side[2], 130, 1, false, side[0], side[1]);
                    yes(!marks.isEmpty(), "the callout draws");
                    for (int[] mark : marks)
                        yes(mark[0] >= side[0] && mark[0] + mark[1] <= side[1],
                                width + (rom ? " ROM " : " host ") + call[1] + " leaves its half: " + mark[0] + "+" + mark[1]);
                }
            }
    }

    /** A canvas recording each fill's and text's columns; {@code rom} answers the ROM lettering's probe. */
    private static SceneCanvas recording(int width, boolean rom, List<int[]> marks) {
        return (SceneCanvas) Proxy.newProxyInstance(UiChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> switch (method.getName()) {
                    case "width" -> width;
                    case "height" -> 224;
                    case "textHeight" -> 16;
                    case "textWidth" -> textWidth((String) values[0], rom);
                    case "fill" -> { marks.add(new int[] {(int) values[0], (int) values[2]}); yield null; }
                    case "text" -> { marks.add(new int[] {(int) values[1], textWidth((String) values[0], rom)}); yield null; }
                    default -> method.getReturnType() == int.class ? 0 : null;
                });
    }

    /** ROM title-card letters are 16 pixels, its digits 12 and its menu letters 8; host letters are 10. */
    private static int textWidth(String text, boolean rom) {
        if (text.equals(NativeType.PROBE)) return rom ? NativeType.NATIVE : 10;
        if (!text.isEmpty() && text.charAt(0) == NativeType.STYLE && text.length() > 2) {
            int per = text.charAt(1) == 'T' ? 16 : text.charAt(1) == 'D' ? 12 : 8;
            return (text.length() - 3) * per;
        }
        return text.length() * (rom ? 8 : 10);
    }

    /** A canvas without ROM lettering, whose own text is 10 pixels a letter and {@code height} high. */
    private static SceneCanvas canvas(int height) {
        return (SceneCanvas) Proxy.newProxyInstance(UiChecks.class.getClassLoader(), new Class<?>[] {SceneCanvas.class},
                (proxy, method, values) -> switch (method.getName()) {
                    case "width" -> 320;
                    case "textWidth" -> ((String) values[0]).length() * 10;
                    case "textHeight" -> height;
                    default -> method.getReturnType() == int.class ? 0 : null;
                });
    }

    private static void eq(Object expected, Object actual) {
        yes(expected.equals(actual), expected + " != " + actual);
    }
    private static void yes(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
