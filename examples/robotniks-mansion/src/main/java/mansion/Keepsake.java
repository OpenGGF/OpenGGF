package mansion;

/** The two drawings in the margin of the invitation. Hand-placed pixels,
 * packed into the gap below the dust. Neither needs a texture of its own. */
final class Keepsake {
    private Keepsake() { }

    static void ink(int[] sheet, int stride, int top) {
        String[] boy = {
                ".............nn..nn.............",
                "..........nnnrrnnrrnn...........",
                ".........nrroyyrrooornn.........",
                "........nrooyyyrrrooorrn........",
                ".......nroyyorrroorrrrrn........",
                "......nrroyorrnrrrooorrrn.......",
                "......nrrrnnnnnnnnnnnnrrn.......",
                ".....nnnnnggggnnnggggnnnnn......",
                "....nnnngywbbbgngywbbbggnnn.....",
                "....nnngywbbbbcgywbbbbcgshn.....",
                "....nnngybbbcvcgybbbcccgshn.....",
                "....nnnggbbccvgggbbccvggshn.....",
                "....nhnnggcccggsggcccggnhhn.....",
                "....nhhnnngggnfshngggnnhhn......",
                ".....nnnhffffwffwfffffnhn.......",
                ".......nhfffnffffnffffhn........",
                ".......nhfffnffffnffffhn........",
                "........nhffffshhffffhn.........",
                ".........nhhfffffffhhn..........",
                "........nnrrhhhhhhhrrnn.........",
                "......nngyrrroooorrrrygnn.......",
                ".....nrrnyggyrrrggggyynrrn......",
                "....norrnnrnnnyynnnrrbnrrn......",
                "....nrrnbbrbbbyybbbrrbnnrrn.....",
                "...nrrrnbbrbbygyybbrbbynoon.....",
                "..ngggynggbbbbyybbbbbbnyyygn....",
                "..nwvvwnbbybbbyybbbbbbnwwwvn....",
                "..nwwwwnbbbbbgyygbbbbbnvwwwn....",
                "...nvwnbbbbbbnyynbbbbbbnvwn.....",
                "....n.nbbbbbbnyynbbbbbbnnn......",
                "......nnnnnnnnnnnnnnnnnn........",
                ".......ncccvvn..nvvvccn.........",
                ".......noyyyrn..nroooorn........",
                "......nrooooon..nryyyyyrn.......",
                "......nggggggn..ngggggggn.......",
                ".......nnnnnn....nnnnnnn........"
        };
        String[] star = {
                ".........bb.......",
                "........byb.......",
                ".......byyb.......",
                ".......byyyb......",
                ".bbbbbbbyyybbbb...",
                ".byyyyyyyyyyyyybb.",
                "..bbyyyybbyyyybb..",
                "....byybbbbbyb....",
                ".....byyyyyyb.....",
                ".....byyyyyyyb....",
                "....byyybbbyyb....",
                "....bybb...byyb...",
                "...bbb......byyb..",
                ".............bb..."
        };
        for (int y = 0; y < boy.length; y++) {
            int row = (top + y) * stride;
            for (int x = 0; x < 32; x++) {
                char px = boy[y].charAt(x);
                sheet[row + x] = colour(px);
                if (y == 15 && px == 'n' && x > 8 && x < 19) px = 'f';
                if (y == 16 && (x == 11 || x == 16)) px = 'n';
                sheet[row + x + 32] = colour(px);
            }
        }
        for (int y = 0; y < star.length; y++)
            for (int x = 0; x < 18; x++) sheet[(top + y) * stride + 64 + x] = colour(star[y].charAt(x));
    }

    private static int colour(char c) {
        return switch (c) {
            case 'n' -> 0xff000024;
            case 'b' -> 0xff242492;
            case 'c' -> 0xff2492db;
            case 'v' -> 0xff92dbff;
            case 'w' -> 0xffffffff;
            case 'g' -> 0xffb66d00;
            case 'y' -> 0xffffdb49;
            case 'r' -> 0xffb62424;
            case 'o' -> 0xffff6d24;
            case 'f' -> 0xffffdb92;
            case 's' -> 0xffff9249;
            case 'h' -> 0xff922449;
            default -> 0;
        };
    }
}
