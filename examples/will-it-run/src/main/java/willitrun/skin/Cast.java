// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.skin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Who plays whom. Each Doom monster is a badnik that fights the same way (the imp throws things, so it is Coconuts; the
 * demon charges, so it is Rhinobot), and each has a stand-in from every game. Pickups follow one rule: rings are health,
 * shield globes are weapons and monitors are their ammunition, emeralds are keys. The simulation still sees the original
 * monster, so sizes on screen are close to the size that can be hit.
 */
final class Cast {
    /** Frame letters: walking, attacking, hurt, dying. Anything after those is the messy death. */
    private record Part(String walk, String attack, String pain, String die) { }

    /**
     * One stand-in. Pictures face left. {@code front} and {@code back} are optional pictures for those views.
     * {@code hover} is the height of the middle above the floor, or 0 to stand on it.
     */
    private record Actor(String[] walk, String[] attack, String[] front, String[] back, double scale, int hover, String animal) { }

    private final Props props;
    private final Map<String, Part> parts = new HashMap<>();
    private final Map<String, List<Actor>> actors = new HashMap<>();
    private final Map<String, String[]> things = new HashMap<>();
    private final Map<String, Double> thingScale = new HashMap<>();

    Cast(Props props) {
        this.props = props;
        monsters();
        pickups();
        scenery();
        shots();
    }

    /** A replacement and the point it is placed by, measured from its top-left corner. */
    record Placed(Pic pic, int left, int top) { }

    private static String[] f(String sprite, int... frames) {
        String[] out = new String[frames.length];
        for (int i = 0; i < frames.length; i++) out[i] = sprite + ":" + frames[i];
        return out;
    }

    private static String[] s(String... specs) { return specs; }

    private void actor(String doom, String[] walk, String[] attack, String[] front, String[] back, double scale, int hover, String animal) {
        actors.computeIfAbsent(doom, d -> new ArrayList<>()).add(new Actor(walk, attack, front, back, scale, hover, animal));
    }

    private void actor(String doom, String[] walk, String[] attack, double scale, int hover, String animal) {
        actor(doom, walk, attack, null, null, scale, hover, animal);
    }

    /** Orbinaut's ball with its four spikes an eighth of a turn further round in every other picture. */
    private static String orbinaut(String ball, String spike, int far, boolean turned) {
        int d = turned ? far * 7 / 10 : far, o = turned ? d : 0;
        return ball + "+" + spike + "@" + d + "," + o + "+" + spike + "@" + -d + "," + -o + "+" + spike + "@" + -o + "," + d
                + "+" + spike + "@" + o + "," + -d;
    }

    private void monsters() {
        parts.put("POSS", new Part("ABCD", "EF", "G", "HIJKL"));
        parts.put("SPOS", new Part("ABCD", "EF", "G", "HIJKL"));
        parts.put("TROO", new Part("ABCD", "EFG", "H", "IJKLM"));
        parts.put("SARG", new Part("ABCD", "EFG", "H", "IJKLMN"));
        parts.put("HEAD", new Part("A", "BCD", "EF", "GHIJKL"));
        parts.put("SKUL", new Part("AB", "CD", "E", "FGHIJK"));
        parts.put("BOSS", new Part("ABCD", "EFG", "H", "IJKLMNO"));
        parts.put("BOS2", new Part("ABCD", "EFG", "H", "IJKLMNO"));
        parts.put("CYBR", new Part("ABCD", "EF", "G", "HIJKLMNOP"));
        parts.put("SPID", new Part("ABCDEF", "GH", "I", "JKLMNOPQRS"));
        parts.put("BSPI", new Part("ABCDEF", "GH", "I", "JKLMNOP"));
        parts.put("FATT", new Part("ABCDEF", "GHI", "J", "KLMNOPQRST"));
        parts.put("PAIN", new Part("ABC", "DEF", "G", "HIJKLM"));
        parts.put("SKEL", new Part("ABCDEF", "GHIJK", "L", "MNOPQ"));
        parts.put("CPOS", new Part("ABCD", "EF", "G", "HIJKLMN"));
        parts.put("VILE", new Part("ABCDEF", "GHIJKLMNOP", "Q", "RSTUVWXYZ"));
        parts.put("SSWV", new Part("ABCD", "EFG", "H", "IJKLM"));
        parts.put("PLAY", new Part("ABCD", "EF", "G", "HIJKLMN"));

        actor("POSS", f("s1:motobug", 0, 1, 2, 1), s("s1:motobug:0", "s1:motobug:0+s1:crabmeat:6@-22,2"), 1.35, 0, "flicky");
        actor("POSS", f("s2:spiny", 0, 1), s("s2:spiny:2", "s2:spiny:2+s2:spiny:6@0,-20"), 1.35, 0, "flicky");
        actor("POSS", f("s3k:snaleblaster", 0, 1), f("s3k:snaleblaster", 0, 1), 1.35, 0, "flicky");

        actor("SPOS", f("s1:crabmeat", 0, 1, 2, 3), s("s1:crabmeat:4", "s1:crabmeat:4+s1:crabmeat:6@-20,-14+s1:crabmeat:6@20,-14"), 1.35, 0, "pocky");
        actor("SPOS", f("s3k:blaster", 0, 1, 2, 1), s("s3k:blaster:0", "s3k:blaster:0+s3k:blaster:4@-18,-26"), 1.35, 0, "pocky");
        actor("SPOS", f("s2:shellcracker", 0, 1, 2, 1), f("s2:shellcracker", 0, 3), 1.2, 0, "pocky");

        actor("TROO", f("s2:coconuts", 0, 1, 2, 1), s("s2:coconuts:0", "s2:coconuts:1+s2:coconuts:3@-8,-14", "s2:coconuts:2"), 1.35, 0, "ricky");
        actor("TROO", f("s3k:monkeydude", 0, 1, 2, 1), s("s3k:monkeydude:0", "s3k:monkeydude:1+s3k:monkeydude:6@-14,-10", "s3k:monkeydude:2"), 1.6, 0, "ricky");
        actor("TROO", f("s1:newtron", 1, 2, 3, 2), f("s1:newtron", 1, 2, 3), 1.35, 0, "ricky");

        actor("SARG", f("s3k:rhinobot", 0, 1, 0, 1), f("s3k:rhinobot", 0, 1, 0), 1.5, 0, "picky");
        actor("SARG", f("s2:grounder", 2, 3, 4, 3), f("s2:grounder", 2, 3, 4), f("s2:grounder", 1, 1, 1, 1), null, 1.35, 0, "picky");
        actor("SARG", f("s1:yadrin", 0, 1, 2, 1), f("s1:yadrin", 0, 3, 5), 1.35, 0, "picky");

        String ball1 = orbinaut("s1:orbinaut:0", "s1:orbinaut:3", 19, false), ball2 = orbinaut("s1:orbinaut:0", "s1:orbinaut:3", 19, true);
        String mad1 = orbinaut("s1:orbinaut:2", "s1:orbinaut:3", 19, false), mad2 = orbinaut("s1:orbinaut:2", "s1:orbinaut:3", 19, true);
        actor("HEAD", s(ball1), s(ball2, mad1, mad2), 1.3, 28, "cucky");
        actor("HEAD", s(orbinaut("s3k:orbinaut:0", "s3k:orbinaut:1", 17, false)), s(orbinaut("s3k:orbinaut:0", "s3k:orbinaut:1", 17, true),
                orbinaut("s3k:orbinaut:0", "s3k:orbinaut:1", 20, false), orbinaut("s3k:orbinaut:0", "s3k:orbinaut:1", 24, true)), 1.4, 28, "cucky");
        actor("HEAD", f("s2:nebula", 0), f("s2:nebula", 1, 2, 3), 1.35, 28, "cucky");

        actor("SKUL", f("s1:buzzbomber", 0, 1), f("s1:buzzbomber", 2, 3), 1.2, 28, "flicky");
        actor("SKUL", f("s2:buzzer", 0, 0), f("s2:buzzer", 1, 2), 1.2, 28, "flicky");
        actor("SKUL", f("s3k:batbot", 0, 1), f("s3k:batbot", 2, 1), 1.2, 28, "flicky");

        for (String baron : s("BOSS", "BOS2")) {
            actor(baron, f("s3k:mecha", 0, 1, 0, 1), f("s3k:mecha", 6, 3, 4), f("s3k:mecha", 10, 10, 10, 10), null, 1.35, 0, "pecky");
            actor(baron, f("s2:silver", 0, 1, 2, 1), f("s2:silver", 6, 7, 8), f("s2:silver", 5, 5, 5, 5), null, 1.35, 0, "pocky");
            actor(baron, s("s1:eggman:0+s1:eggman:1"), s("s1:eggman:0+s1:eggman:3"), 1.2, 34, "pecky");
        }
        actor("CYBR", s("s3k:bigarm:0+s3k:ship:0@-6,-22"), s("s3k:bigarm:0+s3k:ship:3@-6,-22+s3k:bigarm:4@-34,8"), 1.5, 0, "rocky");
        actor("CYBR", s("s2:silver:0", "s2:silver:1", "s2:silver:2"), f("s2:silver", 6, 7), 2.2, 0, "tocky");
        actor("CYBR", s("s1:eggman:0+s1:eggman:1"), s("s1:eggman:0+s1:eggman:3"), 2, 55, "rocky");
        actor("SPID", s("s3k:aizmini:0"), s("s3k:aizmini:0+s3k:bossexplosion:1@-34,10", "s3k:aizmini:0+s3k:bossexplosion:2@-38,10"), 1.7, 52, "picky");
        actor("SPID", f("s2:turtloid", 0, 1), f("s2:turtloid", 1, 0), 2.2, 45, "tocky");
        actor("SPID", s("s1:eggman:0+s1:eggman:2"), s("s1:eggman:0+s1:eggman:4"), 2, 52, "picky");
        actor("CPOS", f("s3k:blaster", 0, 1, 2, 1), s("s3k:blaster:0+s3k:blaster:3@-18,-26", "s3k:blaster:0+s3k:blaster:4@-18,-26"), 1.4, 0, "rocky");
        actor("CPOS", f("s2:shellcracker", 0, 1, 2, 1), f("s2:shellcracker", 0, 3), 1.2, 0, "tocky");
        actor("CPOS", f("s1:yadrin", 0, 1, 2, 1), f("s1:yadrin", 3, 5), 1.35, 0, "rocky");
        actor("BSPI", f("s3k:technosqueek", 0, 1), f("s3k:technosqueek", 0, 1), 2, 0, "ricky");
        actor("BSPI", f("s2:crawl", 0, 1), f("s2:crawl", 1, 3), 1.4, 0, "pocky");
        actor("BSPI", f("s1:bomb", 0, 1, 2, 3), f("s1:bomb", 4, 5), 1.6, 0, "ricky");
        actor("FATT", f("s3k:cluckoid", 0, 1, 2, 1), f("s3k:cluckoid", 4, 6, 8), 1.6, 0, "cucky");
        actor("FATT", f("s2:turtloid", 0, 1), f("s2:turtloid", 1, 0, 1), 1.4, 28, "tocky");
        actor("FATT", f("s1:burrobot", 0, 1), f("s1:burrobot", 2, 3, 4), 1.6, 0, "cucky");
        actor("PAIN", f("s3k:turbospiker", 0, 1, 2), f("s3k:turbospiker", 0, 1, 2), 1.4, 28, "picky");
        actor("PAIN", f("s2:asteron", 0, 1), f("s2:asteron", 1, 0), 1.6, 28, "pocky");
        actor("PAIN", f("s1:bomb", 0, 1, 2), f("s1:bomb", 3, 4, 5), 1.6, 28, "picky");
        actor("SKEL", f("s2:slicer", 0, 1, 2, 1), f("s2:slicer", 0, 3, 4, 3, 4), 1.6, 0, "tocky");
        actor("SKEL", f("s3k:skorp", 0, 1, 2, 1), f("s3k:skorp", 0, 1, 2), 1.4, 0, "rocky");
        actor("SKEL", f("s1:newtron", 1, 2, 3, 2), f("s1:newtron", 1, 2, 3), 1.4, 0, "rocky");
        String robo = "s3k:eggrobo:2@20,-4+s3k:eggrobo:5@10,28+s3k:eggrobo:";
        actor("VILE", s(robo + 1, robo + 3), s(robo + 1 + "+s3k:eggrobo:7@-46,0", robo + 3), 1.2, 0, "pecky");
        actor("VILE", f("s2:silver", 0, 1, 2, 1), f("s2:silver", 6, 7, 8), 1.2, 0, "pocky");
        actor("VILE", f("s1:caterkiller", 0, 1), f("s1:caterkiller", 16, 17), 2, 0, "pecky");
        actor("SSWV", f("s1:crabmeat", 0, 1, 2, 3), f("s1:crabmeat", 4, 0, 4), 1.35, 0, "rocky");
        actor("SSWV", f("s3k:mushmeanie", 1, 2, 3), f("s3k:mushmeanie", 1, 2, 3), 1.5, 0, "rocky");
        actor("SSWV", f("s2:grounder", 2, 3, 4), f("s2:grounder", 2, 3, 4), 1.35, 0, "pocky");

        // Seen in the cast list. Frames face right.
        actor("PLAY", flip("s3k:sonic", 1, 3, 5, 7), flip("s3k:sonic", 151, 152), f("s3k:sonic", 88, 88, 88, 88), f("s3k:sonic", 91, 91, 91, 91), 1.2, 0, null);
        actor("PLAY", flip("s2:sonic", 13, 15, 17, 19), flip("s2:sonic", 61, 62), 1.2, 0, null);
        actor("PLAY", flip("s1:sonic", 6, 8, 9, 11), flip("s1:sonic", 46, 47), 1.2, 0, null);
    }

    private static String[] flip(String sprite, int... frames) {
        String[] out = f(sprite, frames);
        for (int i = 0; i < out.length; i++) out[i] = "!" + out[i];
        return out;
    }

    /** Choices for one sprite, or one frame of it: the first the player's ROMs have is used. */
    private void thing(String name, double scale, String... choices) {
        things.put(name, choices);
        thingScale.put(name, scale);
    }

    private void pickups() {
        String[] rings = {"s3k:ring", "s1:ring"};
        thing("BON1A", 1, "s3k:ring:0", "s1:ring:0", "s2:monitor:5");
        thing("BON1B", 1, "s3k:ring:1", "s1:ring:1", "s2:monitor:5");
        thing("BON1C", 1, "s3k:ring:2", "s1:ring:2", "s2:monitor:5");
        thing("BON1D", 1, "s3k:ring:3", "s1:ring:3", "s2:monitor:5");
        String[] three = new String[rings.length + 1];
        for (int i = 0; i < rings.length; i++) three[i] = rings[i] + ":0@0,-12+" + rings[i] + ":0@-9,0+" + rings[i] + ":0@9,0";
        three[rings.length] = "s2:monitor:5";
        thing("STIM", 1, three);
        thing("MEDI", 1, "s1:monitor:8", "s2:monitor:5", "s3k:monitor:4");
        thing("BON2", 0.6, "s3k:sphere:6", "s2:starpole:3", "s1:lamp:0");
        thing("ARM1", 1, "s2:monitor:7", "s1:monitor:6", "s3k:monitor:8");
        thing("ARM2", 1, "s1:monitor:6", "s2:monitor:8", "s3k:monitor:9");
        thing("SOUL", 1, "s3k:sphere:1", "s1:shield:5", "s2:shield:4");
        thing("MEGA", 1, "s3k:sphere:1+s3k:ring:4", "s1:shield:2", "s2:shield:2");
        thing("PINV", 1, "s3k:monitor:9", "s1:monitor:7", "s2:monitor:8");
        thing("PSTR", 1, "s3k:monitor:5", "s1:monitor:5", "s2:monitor:6");
        thing("PINS", 1, "s2:monitor:0", "s1:monitor:0", "s3k:monitor:0");
        thing("SUIT", 1, "s3k:monitor:8", "s1:monitor:10", "s2:monitor:7");
        thing("PMAP", 1, "s2:monitor:10", "s1:monitor:10", "s3k:monitor:0");
        thing("PVIS", 1, "s1:monitor:10", "s2:monitor:9", "s3k:monitor:9");
        thing("BPAK", 1, "s1:monitor:4", "s2:monitor:3", "s3k:lifemonitor:2");
        for (String key : s("BKEY", "BSKU")) thing(key, 1.6, "s3k:emeralds:3", "s1:emeralds:2", "s2:starpole:2");
        for (String key : s("YKEY", "YSKU")) thing(key, 1.6, "s3k:emeralds:1", "s1:emeralds:5", "s2:starpole:3");
        for (String key : s("RKEY", "RSKU")) thing(key, 1.6, "s3k:emeralds:5", "s1:emeralds:3", "s2:starpole:2");
        // Weapons are shields; what they use up comes in monitors.
        thing("SHOT", 0.8, "s3k:fire:4", "s2:shield:1", "s1:shield:1");
        thing("SGN2", 1, "s3k:fire:10", "s2:shield:0", "s1:shield:2");
        thing("MGUN", 0.8, "s3k:lightning:9", "s2:shield:2", "s1:shield:5");
        thing("LAUN", 0.9, "!s3k:sonic:150", "s2:sonic:65", "s1:sonic:50");
        thing("PLAS", 0.8, "s3k:bubble:9+s3k:sphere:6", "s2:shield:3", "s1:shield:5");
        thing("BFUG", 3, "s3k:emeralds:0", "s1:emeralds:1", "s2:starpole:3");
        thing("CSAW", 1, "s3k:monitor:5", "s1:monitor:5", "s2:monitor:6");
        thing("CLIP", 1.5, "s3k:ring:5", "s1:ring:5", "s2:starpole:3");
        thing("AMMO", 1, "s3k:monitor:7", "s2:monitor:8", "s1:monitor:7");
        thing("SHEL", 1, "s3k:bossexplosion:0", "s1:crabmeat:5", "s2:explosion:0");
        thing("SBOX", 1, "s3k:monitor:6", "s2:monitor:0", "s1:monitor:0");
        thing("ROCK", 0.4, "s3k:sonic:150", "s2:sonic:65", "s1:sonic:50");
        thing("BROK", 1, "s3k:monitor:10", "s1:monitor:9", "s2:monitor:10");
        thing("CELL", 0.6, "s3k:sphere:4", "s1:orbinaut:0", "s2:shield:4");
        thing("CELP", 1, "s3k:sphere:4+s3k:sphere:4@-14,4+s3k:sphere:4@14,4", "s1:monitor:6", "s2:monitor:7");
    }

    private void scenery() {
        // The barrel that explodes is the monitor nobody should open.
        thing("BAR1", 1.15, "s3k:monitor:3", "s1:monitor:3", "s2:monitor:4");
        thing("FCAN", 1.2, "s1:lamp:3", "s2:starpole:0", "s3k:starpost:0");
        String[] red = {"s1:lamp:3", "s2:starpole:0", "s3k:starpost:0"}, blue = {"s1:lamp:0", "s2:starpole:4", "s3k:starpost:4"};
        for (String lamp : s("COLU", "TRED", "SMRT", "CBRA", "TLMP", "TLP2", "CAND")) thing(lamp, 1.2, red);
        for (String lamp : s("TBLU", "SMBT", "TGRN", "SMGT", "ELEC", "CEYE", "FSKU")) thing(lamp, 1.2, blue);
        for (String sign : s("POL1", "POL2", "POL3", "POL4", "POL6", "COL1", "COL2", "COL3", "COL4", "COL5", "COL6"))
            thing(sign, 1.2, "s1:signpost:0", "s2:signpost:2", "s3k:signs:3");
        for (String hung : s("GOR1", "GOR2", "GOR3", "GOR4", "GOR5", "HDB1", "HDB2", "HDB3", "HDB4", "HDB5", "HDB6", "KEEN"))
            thing(hung, 1, "s3k:flicky:2", "s1:flicky:2", "s2:flicky:2");
        for (String mess : s("POL5", "POB1", "POB2", "BRS1")) thing(mess, 1, "s3k:monitor:11", "s1:monitor:11", "s2:monitor:11");
        for (String tree : s("TRE1", "TRE2", "SMIT", "SMT2")) thing(tree, 1.5, "s3k:bloominator:0", "s1:chopper:0", "s2:masher:0");
    }

    private void shots() {
        for (String shot : s("BAL1", "MANF")) {
            thing(shot + "A", 1.2, "s2:coconuts:3", "s3k:monkeydude:6", "s1:crabmeat:5");
            thing(shot + "B", 1.2, "!s2:coconuts:3", "!s3k:monkeydude:6", "s1:crabmeat:6");
        }
        thing("BAL2A", 1.4, "s1:orbinaut:3", "s3k:orbinaut:1", "s2:nebula:4");
        thing("BAL2B", 1.4, "!s1:orbinaut:3", "!s3k:orbinaut:1", "!s2:nebula:4");
        thing("BAL7A", 1.2, "s3k:bossexplosion:1", "s2:bossexplosion:1", "s1:explosion:0");
        thing("BAL7B", 1.2, "s3k:bossexplosion:2", "s2:bossexplosion:2", "s1:explosion:1");
        for (String flame : s("FATB", "FBXP", "FIRE", "SPAW")) thing(flame, 1.2, "s3k:bossexplosion:2", "s2:bossexplosion:2", "s1:explosion:1");
        thing("APLS", 0.7, "s3k:sphere:6", "s1:orbinaut:1", "s2:shield:4");
        thing("ARBL", 0.7, "s3k:sphere:6", "s1:orbinaut:1", "s2:shield:4");
        for (String cube : s("BOSFA", "BOSFB")) thing(cube, 1.2, "s1:bomb:0", "s2:nebula:4", "s3k:orbinaut:0");
        thing("PLSS", 0.7, "s3k:sphere:4", "s1:orbinaut:0", "s2:shield:4");
        thing("BFS1", 1.4, "s3k:sphere:0+s3k:ring:4", "s1:shield:5", "s2:shield:0");
        thing("MISLA", 0.7, "s3k:sonic:150", "s2:sonic:65", "s1:sonic:50");
        thing("PUFFA", 1, "s3k:ring:4", "s1:ring:4", "s2:explosion:0");
        thing("PUFFB", 1, "s3k:ring:5", "s1:ring:5", "s2:explosion:0");
        thing("PUFFC", 1, "s3k:ring:6", "s1:ring:6", "s2:explosion:3");
        thing("PUFFD", 1, "s3k:ring:7", "s1:ring:7", "s2:explosion:4");
        thing("BLUDA", 0.6, "s3k:bossexplosion:0", "s2:explosion:0", "s1:explosion:0");
        thing("BLUDB", 0.6, "s3k:explosion:2", "s2:explosion:2", "s1:explosion:3");
        thing("BLUDC", 0.6, "s3k:explosion:3", "s2:explosion:3", "s1:explosion:4");
    }

    private static boolean shot(String name) { return List.of("BAL1", "BAL2", "BAL7", "MANF", "MISL", "BOSF").contains(name); }

    /** Sprites that hang in the air by their middle instead of standing on the floor. */
    private static boolean centred(String name) {
        return name.length() > 3 && List.of("BAL1", "BAL2", "BAL7", "MANF", "FATB", "FBXP", "APLS", "APBX", "ARBL", "ARBX", "BOSF", "PLSS", "PLSE",
                "BFS1", "BFE1", "BFE2", "MISL", "PUFF", "BLUD").contains(name.substring(0, 4));
    }

    /** The replacement for a sprite lump such as TROOA2A8, or null to keep the WAD's. */
    Placed sprite(String lump) {
        if (lump.length() < 6) return null;
        String name = lump.substring(0, 4);
        char frame = lump.charAt(4), turn = lump.charAt(5);
        if (parts.containsKey(name)) return actor(name, frame, turn);
        String[] burst = burst(name);
        if (burst != null) {
            Pic pic = props.first(burst[Math.min(frame - 'A', burst.length - 1)].split("\\|"));
            return pic == null ? null : centred(name) ? centre(pic) : stand(pic.scaled(1.3));
        }
        String key = things.containsKey(name + frame) ? name + frame : name;
        // A shot flies in its first one or two frames and bursts in the rest.
        if (shot(name) && !things.containsKey(key)) return centre(boom(frame - (name.equals("MISL") ? 'B' : 'C')));
        if (!things.containsKey(key)) return null;
        Pic pic = props.first(things.get(key));
        if (pic == null) return null;
        pic = pic.scaled(thingScale.get(key)).trimmed();
        return centred(name) ? centre(pic) : stand(pic);
    }

    /** Effects that are a run of pictures: teleport flashes, bursts and the exploding monitor. */
    private static String[] burst(String name) {
        return switch (name) {
            case "TFOG", "IFOG" -> s("s3k:flash:0|s3k:ring:4|s1:flash:0|s2:shield:0", "s3k:flash:1|s1:flash:1|s2:shield:1", "s3k:flash:2|s1:flash:2|s2:shield:2",
                    "s3k:flash:3|s1:flash:3|s2:shield:3", "s3k:flash:2|s1:flash:4|s2:shield:4", "s3k:flash:1|s1:flash:5|s2:shield:3",
                    "s3k:flash:0|s1:flash:6|s2:shield:2", "s3k:ring:4|s1:ring:4|s2:shield:1", "s3k:ring:5|s1:ring:5|s2:shield:0", "s3k:ring:7|s1:ring:7|s2:explosion:4");
            case "BEXP" -> s("s3k:monitor:11|s1:monitor:11|s2:monitor:11", "s3k:bossexplosion:1|s2:bossexplosion:1|s1:explosion:0",
                    "s3k:bossexplosion:2|s2:bossexplosion:2|s1:explosion:1", "s3k:bossexplosion:3|s2:bossexplosion:4|s1:explosion:2",
                    "s3k:bossexplosion:4|s2:bossexplosion:5|s1:explosion:3");
            case "APBX", "ARBX", "PLSE", "BFE1", "BFE2" -> s("s3k:lightning:9|s2:shield:0|s1:explosion:0", "s3k:lightning:10|s2:shield:1|s1:explosion:1",
                    "s3k:ring:4|s2:explosion:2|s1:explosion:2", "s3k:ring:5|s2:explosion:3|s1:explosion:3", "s3k:ring:7|s2:explosion:4|s1:explosion:4");
            default -> null;
        };
    }

    private Pic boom(int step) {
        int at = Math.min(step, 3);
        return props.first("s3k:bossexplosion:" + (at + 1), "s2:bossexplosion:" + (at + 1), "s1:explosion:" + at).scaled(1.6);
    }

    private static Placed centre(Pic pic) { return new Placed(pic, pic.width() / 2, pic.height() / 2); }
    private static Placed stand(Pic pic) { return new Placed(pic, pic.width() / 2, pic.height()); }

    private Placed actor(String name, char frame, char turn) {
        Actor actor = null;
        for (Actor a : actors.get(name)) if (actor == null && props.get(a.walk[0]) != null && available(a)) actor = a;
        if (actor == null) return null;
        Part part = parts.get(name);
        int at = part.die.indexOf(frame);
        boolean mess = false;
        if (at < 0 && !part.walk.contains("" + frame) && !part.attack.contains("" + frame) && !part.pain.contains("" + frame)) {
            at = frame - part.die.charAt(part.die.length() - 1) - 1;
            mess = true;
        }
        if (name.equals("PLAY") && at >= 0) {
            // The first maps are strewn with dead marines. Sonic must not find himself there: they are fallen Egg Robos, or nothing.
            if (mess || at == part.die.length() - 1) {
                Pic robo = mess ? null : props.get("s3k:eggrobo:5@10,28+s3k:eggrobo:1");
                return stand(robo == null ? Pic.blank(1, 1) : robo.toppled());
            }
            Pic hurt = props.first("s3k:sonic:" + (at == 0 ? 141 : 169), "s2:sonic:" + (at < 3 ? 78 : 87), "s1:sonic:" + (at < 3 ? 85 : 62));
            return stand(hurt.scaled(actor.scale));
        }
        if (at >= 0) return dying(actor, at, mess ? 6 : part.die.length(), mess);

        String[] set = actor.walk;
        int index = Math.max(0, part.walk.indexOf(frame));
        if (part.attack.indexOf(frame) >= 0) {
            set = actor.attack;
            index = part.attack.indexOf(frame);
        } else if (turn == '1' && actor.front != null) set = actor.front;
        else if (turn == '5' && actor.back != null) set = actor.back;
        Pic pic = props.get(set[index % set.length]), first = props.get(actor.walk[0]);
        // Everybody stands on the feet of the first step, so that a stride can lift the body.
        int feet = first.height() - first.originY();
        int below = pic.height() - pic.originY();
        if (set != actor.walk || Math.abs(below - feet) > 4) feet = below;
        if (part.pain.indexOf(frame) >= 0) pic = flash(pic);
        if (turn >= '6' && turn <= '8') pic = pic.flipped();
        pic = pic.scaled(actor.scale);
        int bottom = actor.hover > 0 ? pic.height() / 2 + actor.hover : pic.originY() + (int) Math.round(feet * actor.scale);
        return new Placed(pic, Math.clamp(pic.originX(), 0, pic.width()), bottom);
    }

    private boolean available(Actor a) {
        for (String spec : a.attack) if (props.get(spec) == null) return false;
        return true;
    }

    /** The classic pop: a flash, smoke, and the animal that was inside. */
    private Placed dying(Actor actor, int step, int length, boolean big) {
        if (step >= length - 1) {
            Pic animal = props.first("s3k:" + actor.animal + ":2", "s1:" + actor.animal + ":2", "s2:" + actor.animal + ":2", "s2:flicky:2");
            return stand(animal.scaled(1.2));
        }
        int smoke = Math.min(4, step * 5 / Math.max(1, length - 1));
        Pic pop = big || actor.scale > 1.6 ? boom(smoke) : props.first("s3k:explosion:" + smoke, "s1:explosion:" + smoke, "s2:explosion:" + smoke).scaled(1.5);
        int middle = actor.hover > 0 ? actor.hover : 22;
        return new Placed(pop, pop.width() / 2, pop.height() / 2 + middle);
    }

    /** Hit bosses flash white in these games. */
    private static Pic flash(Pic pic) {
        int[] out = pic.argb().clone();
        for (int i = 0; i < out.length; i++) if (Pic.opaque(out[i])) out[i] = 0xff000000 | (out[i] >> 1 & 0x7f7f7f) + 0x7f7f7f;
        return new Pic(pic.width(), pic.height(), pic.originX(), pic.originY(), out);
    }

    /** Pictures every map uses, for choosing the palette. */
    List<Pic> pictures() {
        List<Pic> all = new ArrayList<>();
        for (String monster : s("POSS", "SPOS", "TROO", "SARG", "HEAD", "SKUL", "BOSS")) for (char frame : new char[] {'A', 'B'}) {
            Placed p = actor(monster, frame, '1');
            if (p != null) all.add(p.pic);
        }
        for (String[] choices : things.values()) {
            Pic pic = props.first(choices);
            if (pic != null) all.add(pic);
        }
        for (String spec : s("s3k:back:1", "s3k:fire:4", "s3k:lightning:9", "s3k:bossexplosion:2", "s3k:sonic:88", "s1:sonic:1", "s2:sonic:1", "s3k:signs:0", "s3k:signs:3",
                "s1:signpost:0", "s1:signpost:4", "s2:signpost:0", "s2:signpost:2", "s3k:flicky:2", "s3k:pocky:2", "s3k:ricky:2", "s3k:picky:2")) {
            Pic pic = props.get(spec);
            if (pic != null) all.add(pic);
        }
        return all;
    }
}
