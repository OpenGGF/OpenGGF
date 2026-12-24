// Java version: OpenGGF contributors, 2026. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import com.openggf.mods.scene.RomSpriteRequest;
import com.openggf.mods.scene.RomSpriteRequest.Compression;
import com.openggf.mods.scene.RomSpriteRequest.DplcLayout;
import com.openggf.mods.scene.SceneArt;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneLevelKit;
import com.openggf.mods.scene.SceneRomArt;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import willitrun.skin.Pic;
import willitrun.skin.RomPictures;

/**
 * Reads the Sonic look's pictures out of the player's ROMs. Addresses are labels in each game's disassembly (art,
 * mappings, and for streamed sprites the DPLC list); the palette column is address:colours:first, joined with "+".
 */
final class RomArt implements RomPictures {
    private static final String S1 = """
            motobug     NEMESIS 37A2C 0 FE2C - OBJECT 0 0 ghz
            crabmeat    NEMESIS 35EB0 0 9DCE - OBJECT 0 0 ghz
            buzzbomber  NEMESIS 3639E 0 A0B4 - OBJECT 0 0 ghz
            chopper     NEMESIS 37016 0 B254 - OBJECT 0 0 ghz
            newtron     NEMESIS 37CB6 0 E5D0 - OBJECT 1 0 ghz
            burrobot    NEMESIS 3692C 0 B4E6 - OBJECT 0 0 ghz
            yadrin      NEMESIS 382D4 0 FFBA - OBJECT 1 0 mz
            bomb        NEMESIS 38C00 0 122FC - OBJECT 0 0 ghz
            orbinaut    NEMESIS 38E98 0 125B8 - OBJECT 0 0 ghz
            caterkiller NEMESIS 39076 0 1751A - OBJECT 1 0 mz
            pocky       NEMESIS 3B884 0 9AE4 - OBJECT 0 0 ghz
            cucky       NEMESIS 3B9DC 0 9AFC - OBJECT 0 0 ghz
            pecky       NEMESIS 3BB38 0 9AE4 - OBJECT 0 0 ghz
            rocky       NEMESIS 3BCB4 0 9AFC - OBJECT 0 0 ghz
            picky       NEMESIS 3BDD0 0 9B14 - OBJECT 0 0 ghz
            flicky      NEMESIS 3BF06 0 9AFC - OBJECT 0 0 ghz
            ricky       NEMESIS 3C040 0 9B14 - OBJECT 0 0 ghz
            ring        NEMESIS 39A0E 0 A610 - OBJECT 1 0 ghz
            monitor     NEMESIS 39B02 0 AC14 - OBJECT 0 0 ghz
            explosion   NEMESIS 39F62 0 9544 - OBJECT 0 0 ghz
            signpost    NEMESIS 3A9E8 0 F3C4 - OBJECT 0 0 ghz
            lamp        NEMESIS 3AE64 0 178A4 - OBJECT 0 0 ghz
            shield      NEMESIS 2C730 0 14B1A - OBJECT 0 0 ghz
            eggman      NEMESIS 5D0FC 0 184B8 - OBJECT 0 0 ghz
            emeralds    NEMESIS 5FB02 0 5788 - OBJECT 1 0 ghz
            flash       NEMESIS 3AF24 0 A6F6 - OBJECT 1 0 ghz
            """;
    private static final String S2 = """
            buzzer        NEMESIS 8316A 0 2D2EA - OBJECT 0 0 ehz
            masher        NEMESIS 839EA 0 2D442 - OBJECT 0 0 ehz
            coconuts      NEMESIS 8A87A 0 37D96 - OBJECT 0 0 ehz
            spiny         NEMESIS 8B430 0 38CCA - OBJECT 1 0 ehz
            grounder      NEMESIS 8970E 0 36CF0 - OBJECT 1 0 ehz
            shellcracker  NEMESIS 8B058 0 38314 - OBJECT 0 0 ehz
            slicer        NEMESIS 8AD80 0 385E2 - OBJECT 1 0 ehz
            asteron       NEMESIS 8B300 0 38A96 - OBJECT 0 0 ehz
            crawl         NEMESIS 901A4 0 3D450 - OBJECT 0 0 ehz
            nebula        NEMESIS 8A142 0 3789A - OBJECT 1 0 ehz
            turtloid      NEMESIS 8A362 0 37B62 - OBJECT 0 0 ehz
            flicky        NEMESIS 7EF60 0 11E1C - OBJECT 0 0 ehz
            pocky         NEMESIS 7FDD2 0 11EAC - OBJECT 0 0 ehz
            tocky         NEMESIS 7FADE 0 11E40 - OBJECT 0 0 ehz
            monitor       NEMESIS 79550 0 12D36 - OBJECT 0 0 ehz
            explosion     NEMESIS 7B592 0 21120 - OBJECT 0 0 ehz
            bossexplosion NEMESIS 84890 0 2D50A - OBJECT 0 0 ehz
            signpost      NEMESIS 79BDE 0 195BE - OBJECT 0 0 ehz
            starpole      NEMESIS 79A86 0 1F424 - OBJECT 0 0 ehz
            shield        NEMESIS 71D8E 0 1DBE4 - OBJECT 0 0 ehz
            silver        NEMESIS 8BE12 0 39E68 - OBJECT 1 0 ehz
            """;
    private static final String S3K = """
            rhinobot      UNCOMPRESSED     36732A AA0  3615A8 36156E OBJECT 1 0 aiz
            bloominator   KOSINSKI_MODULED 367DCA 0    3616C0 -      OBJECT 1 0 aiz
            monkeydude    KOSINSKI_MODULED 36800C 0    361776 -      OBJECT 1 0 aiz
            turbospiker   KOSINSKI_MODULED 36A968 0    361212 -      OBJECT 1 0 hcz
            batbot        KOSINSKI_MODULED 3703EC 0    361BD0 -      OBJECT 1 0 cnz
            blaster       KOSINSKI_MODULED 0DC6C2 0    08977C -      OBJECT 1 0 fbz
            technosqueek  KOSINSKI_MODULED 0DC9C4 0    089B78 -      OBJECT 1 0 fbz
            snaleblaster  KOSINSKI_MODULED 377996 0    360400 -      OBJECT 1 0 lbz
            orbinaut      KOSINSKI_MODULED 377D1A 0    3604A4 -      OBJECT 1 0 lbz
            mushmeanie    KOSINSKI_MODULED 166234 0    08DCF8 -      OBJECT 1 0 mhz
            cluckoid      UNCOMPRESSED     166A8A 1000 08E546 08E4B8 OBJECT 1 0 mhz
            skorp         KOSINSKI_MODULED 16ADC6 0    186C84 -      OBJECT 1 0 soz
            flicky        NEMESIS          1931D6 0    02CEBA -      OBJECT 0 0 aiz
            cucky         NEMESIS          193308 0    02CEBA -      OBJECT 0 0 aiz
            picky         NEMESIS          19308A 0    02CEF6 -      OBJECT 0 0 aiz
            rocky         NEMESIS          192F6E 0    02CF14 -      OBJECT 0 0 aiz
            ricky         NEMESIS          1935A8 0    02CED8 -      OBJECT 0 0 aiz
            pecky         NEMESIS          193456 0    02CF32 -      OBJECT 0 0 aiz
            pocky         NEMESIS          193706 0    02CF32 -      OBJECT 0 0 aiz
            mecha         UNCOMPRESSED     175A9E 56E0 1853AA 185852 OBJECT 1 0 mecha
            bigarm        KOSINSKI_MODULED 376874 0    364A96 -      OBJECT 1 0 bigarm
            ship          NEMESIS          0D771E 0    06820C -      OBJECT 0 0 lbz
            aizmini       NEMESIS          364BF2 0    3624D0 -      OBJECT 1 0 aizmini
            eggrobo       KOSINSKI_MODULED 17B17E 0    184F34 -      OBJECT 0 0 continue
            ring          NEMESIS          192AEE 0    01A99A -      OBJECT 1 0 aiz
            monitor       NEMESIS          190F4A 0    01DBA2 -      OBJECT 0 0 aiz
            lifemonitor   NEMESIS          190D34 0    01DBA2 -      OBJECT 0 784 aiz
            explosion     NEMESIS          19200A 0    01E758 -      OBJECT 0 0 aiz
            bossexplosion NEMESIS          0D73CE 0    083FFC -      OBJECT 0 0 aiz
            starpost      NEMESIS          192D2A 0    02D348 -      OBJECT 0 -8 aiz
            signs         UNCOMPRESSED     0DCC76 D00  083B9E 083B6C OBJECT 0 0 aiz
            emeralds      KOSINSKI_MODULED 387CA6 0    364562 -      OBJECT 3 0 emeralds
            sphere        NEMESIS          0AD904 0    00A464 -      OBJECT 2 0 stage
            back          UNCOMPRESSED     0AAA7C 1380 0ABDFC 0ABE14 PLAYER 0 0 stage
            flash         UNCOMPRESSED     0DAE66 5A0  061B28 061BFA OBJECT 1 0 aiz
            fire          UNCOMPRESSED     18C704 21A0 019AC6 019CE6 PLAYER 0 0 aiz
            lightning     UNCOMPRESSED     18E8A4 1040 019DC8 019EFA PLAYER 0 0 aiz
            bubble        UNCOMPRESSED     18F984 1140 019F82 01A076 PLAYER 0 0 aiz
            """;

    private final SceneArt art;
    private final Map<String, Map<String, String[]>> catalogue = new HashMap<>();
    private final Map<String, SceneSpriteSet> sets = new HashMap<>();
    private final Map<String, int[]> palettes = new HashMap<>();

    RomArt(SceneArt art) {
        this.art = art;
        catalogue.put("s1", rows(S1));
        catalogue.put("s2", rows(S2));
        catalogue.put("s3k", rows(S3K));
    }

    private static Map<String, String[]> rows(String table) {
        Map<String, String[]> rows = new HashMap<>();
        for (String line : table.strip().split("\n")) {
            String[] row = line.strip().split(" +");
            rows.put(row[0], row);
        }
        return rows;
    }

    /** Where a named palette lives: address, colours, first colour, for each part. */
    private static int[] parts(String palette) {
        return switch (palette) {
            case "ghz" -> new int[] {0x23A0, 16, 0, 0x23C0, 48, 16};
            case "mz" -> new int[] {0x23A0, 16, 0, 0x2500, 48, 16};
            case "ehz" -> new int[] {0x29E2, 32, 0};
            case "aiz" -> new int[] {0x0A8A3C, 16, 0, 0x0A8B7C, 48, 16};
            case "hcz" -> new int[] {0x0A8A3C, 16, 0, 0x0A8D9C, 48, 16};
            case "lbz" -> new int[] {0x0A8A3C, 16, 0, 0x0A929C, 48, 16};
            case "mhz" -> new int[] {0x0A8A3C, 16, 0, 0x0A943C, 48, 16};
            case "mecha" -> new int[] {0x0A8A3C, 16, 0, 0x0A973C, 48, 16, 0x07D850, 16, 16};
            case "bigarm" -> new int[] {0x0A8A3C, 16, 0, 0x0A929C, 48, 16, 0x0751AA, 16, 16};
            case "aizmini" -> new int[] {0x0A8A3C, 16, 0, 0x0A8BDC, 48, 16, 0x06917C, 16, 16};
            case "emeralds" -> new int[] {0x0A8A3C, 16, 0, 0x0A8B7C, 48, 16, 0x067AAA, 16, 48};
            case "continue" -> new int[] {0x05CBCA, 64, 0};
            case "stage" -> new int[] {0x00896E, 64, 0};
            default -> null;
        };
    }

    private int[] palette(SceneRomArt rom, String name) {
        return palettes.computeIfAbsent(rom.gameId() + name, k -> {
            int[] parts = parts(name), all = new int[64];
            // The rest are zones whose palette the level kit knows.
            if (parts == null) return rom.levelKit(name.equals("cnz") ? 3 : name.equals("fbz") ? 4 : 8, 0).palette();
            for (int i = 0; i < parts.length; i += 3) System.arraycopy(rom.palette(parts[i], parts[i + 1]), 0, all, parts[i + 2], parts[i + 1]);
            return all;
        });
    }

    @Override public List<String> games() {
        return List.of("s1", "s2", "s3k").stream().filter(g -> art.rom(g) != null).toList();
    }

    @Override public Pic sprite(String game, String key, int frame) {
        SceneRomArt rom = art.rom(game);
        if (rom == null) return null;
        SceneSpriteSet set = sets.computeIfAbsent(game + ":" + key, k -> key.equals("sonic") ? rom.character("sonic") : load(rom, key));
        SceneSprite s = set.frame(frame);
        return new Pic(s.width(), s.height(), s.originX(), s.originY(), s.image().pixels());
    }

    private SceneSpriteSet load(SceneRomArt rom, String key) {
        String[] r = catalogue.get(rom.gameId()).get(key);
        if (r == null) throw new IllegalArgumentException("No sprite " + rom.gameId() + ":" + key);
        RomSpriteRequest request = new RomSpriteRequest(hex(r[2]), Compression.valueOf(r[1]), hex(r[3]), hex(r[4]),
                r[5].equals("-") ? -1 : hex(r[5]), DplcLayout.valueOf(r[6]), Integer.parseInt(r[7]), Integer.parseInt(r[8]));
        // The animals' mapping tables run into each other.
        if (key.endsWith("cky")) request = request.withMappingFrameCount(3);
        return rom.sprites(request, palette(rom, r[9]));
    }

    private static int hex(String s) { return Integer.parseInt(s, 16); }

    @Override public Pic block(String game, int zone, int block) {
        SceneLevelKit kit = kit(game, zone);
        return kit == null ? null : pic(kit.blockImage(block));
    }

    @Override public Pic backdrop(String game, int zone) {
        SceneLevelKit kit = kit(game, zone);
        return kit == null ? null : pic(kit.backdrop().image());
    }

    private SceneLevelKit kit(String game, int zone) {
        SceneRomArt rom = art.rom(game);
        return rom == null ? null : rom.levelKit(zone, 0);
    }

    private static Pic pic(SceneImage image) { return new Pic(image.width(), image.height(), 0, 0, image.pixels()); }
}
