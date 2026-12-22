package tractor;

import com.openggf.game.CharacterPresentation.Image;
import com.openggf.game.CharacterPresentation.SignFrame;

/** The tractor passed the post. Give it the credit. */
final class FinishSign {
    private FinishSign() { }

    // Drawn at sign size. Leave the seat empty and the exhaust clear of the upper rim.
    private static final String BOARD =
            ".....................slwwwl....................." +
            ".....................dsllsd....................." +
            "..wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwww.." +
            ".wllllllllllllllllllllllllllllllllllllllllllllw." +
            "dlss########################################ssld" +
            "dls#yyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyy#sld" +
            "dll#yyyyy####yyyyyyyy##yyyyyyy######yyyyyyyy#lld" +
            "dll#yyyyy#pb#yyyyyyy#ls#yyyyyy#wlls#yyyyyyyy#lld" +
            "dsl#yyyyy#rb#yyyyyy#ld#yyyyyyyy####yyyyyyyyy#lsd" +
            "dsl#yyyyy#rb#####y#ls#yyyyyyyyy#ld#yyyyyyyyy#lsd" +
            "dsl#yyyyy##############yyyyyyyy#ls#yyyyyyyyy#lsd" +
            "dsl#yyy##wpppppppppprr##yyyyyyy#ls#yyyyyyyyy#lsd" +
            "dsl#yy#prrrrr#####rrrrrb#y##############yyyy#lsd" +
            "dsl#y#rrbbb##s##ls##bbbbb#wpppppppppprrb#yyy#lsd" +
            "dsl#y#b####l#dddddd#######rrrrrrrrrrrrbb#yyy#lsd" +
            "dsl#y##yy#sdddw##dd#l#bb#rrrrrrrrrrrrbb###yy#lsd" +
            "dsl#yyyy#lld##yyy##dds#b#rrrwyyrrrrrrbb#w#yy#lsd" +
            "dsl#yyyy##d#pyrrryp#d####rryyyyrrrrrbbb#y#yy#lsd" +
            "dsl#yyy#sd#yrbrrrbrp#ds##rrrrrrr#####bb###yy#lsd" +
            "dsl#yyy#ld#yrb#l#brp#dl##rbbbbb#sl#ls#b#ls#y#lsd" +
            "dsl#yyy##d#rrr#w#rrr###########ld###dl##dd#y#lsd" +
            "dsl#yyy#dd#brb###brb#dd####sd#sd#wyp#ds#ll#y#lsd" +
            "dsl#yyy#dd#brbrrrbrb#dd#dd#dd##d#rlr#d##dd#y#lsd" +
            "dsl#yyyy##d#bprrrpb#d#########dd##w##dd#ll#y#lsd" +
            "dsl#yyyy#ddd##bbb##ddd#yyyyyy#dd#r#r#dd###yy#lsd" +
            "dsl#yyyyy#dddd###dddd#yyyyyyy#dd#brb#dd#yyyy#lsd" +
            "dsl#yyyyyy##ddddddd##yyyyyyyyy#dd###dd#yyyyy#lsd" +
            "dsl#yyyyyyyy##ddd##yyyyyyyyyyyy##ddd##yyyyyy#lsd" +
            "dllwyyyyyyyyy#####yyyyyyyyyyyyyy#####yyyyyyywlld" +
            "dlslwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwlsld" +
            ".#ssssssssssssssssssssssssssssssssssssssssssss#." +
            "..############################################..";

    // Transparent, outline, tyre, steel, silver, white, shadow, paint, highlight, enamel.
    private static final String INKS = ".#dslwbrpy";

    static SignFrame portrait(String game) {
        // Use the stock character line, including each game's own signboard yellow.
        byte[] line = switch (game) {
            case "s1", "scd" -> new byte[]{0, 1, 9, 8, 7, 6, 13, 12, 10, 15};
            case "s2" -> new byte[]{0, 1, 9, 8, 7, 6, 13, 12, 10, 14};
            case "s3k" -> new byte[]{0, 15, 14, 13, 12, 1, 7, 6, 10, 9};
            default -> throw new IllegalArgumentException(game);
        };
        byte[] pixels = new byte[48 * 32];
        for (int i = 0; i < pixels.length; i++) pixels[i] = line[INKS.indexOf(BOARD.charAt(i))];
        return new SignFrame(new Image(48, 32, pixels), null);
    }
}
