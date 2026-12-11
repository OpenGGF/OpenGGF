package starpost.realruins;

import com.openggf.game.modzone.ModPaletteClaim;
import com.openggf.game.modzone.ModZoneLevelData;
import com.openggf.level.objects.ObjectSpawn;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import starpost.realvalley.*;
import starpost.ruins.Chamber;

/** Generated S1 kit grid, encoded by the valley's exact art/collision encoder. */
public final class RuinsLevel {
    public static final int ORIGIN = 128;
    private RuinsLevel() {}
    public static EncodedValley encode(S1Terrain source, Chamber chamber) {
        return ValleyEncoder.encodeGrid(source, new ValleyEncoder.Spec(chamber.cells, 1, -1, -1, true), chamber.cols, chamber.rows);
    }
    public static ModZoneLevelData build(ModZoneLevelData placeholder, S1Terrain source, Chamber chamber) {
        return build(placeholder,source,chamber,null);
    }
    public static ModZoneLevelData build(ModZoneLevelData placeholder, S1Terrain source, Chamber chamber,RuinsSession session) {
        fitLava(source, chamber);
        var data = encode(source, chamber);
        List<ModPaletteClaim> claims = new ArrayList<>();
        for (int[] c : data.claims()) claims.add(new ModPaletteClaim(c[0], c[1], c[2]));
        if (session!=null) session.underwater(chamber.band==starpost.ruins.RuinsRules.LABYRINTH && chamber.waterY!=Chamber.NO_WATER
            ? underwater(source,placeholder.paletteLines(),data.claims(),session.art().art.s1.read(PAL_LZ_WATER,128)) : null);
        return new ModZoneLevelData(2, placeholder.zoneIndex(), 8, data.width(), data.height(),
                0, Math.max(0,chamber.width-320), 0, Math.max(0,data.height()*128-224),
                data.patterns(),data.chunks(),data.blocks(),data.foreground(),data.background(),
                data.heights(),data.widths(),data.angles(),data.primary(),data.secondary(),
                placeholder.paletteLines(),placeholder.hostMetadata(),claims,objects(chamber,session),List.of(),
                data.patternCount(),data.chunkCount(),data.blockCount());
    }
    /** Pal_LZWater: Labyrinth's four palette lines below the water line (sonic.lst). */
    static final int PAL_LZ_WATER=0x2460;

    /**
     * Labyrinth's underwater palette in the chamber's packed lines. The encoder moves Sonic 1's
     * colours to new cells, so each cell takes the Pal_LZWater word of the Sonic 1 colour it shows:
     * its own line and cell when that colour is still there, else the first cell with that colour.
     * Line 0 is Pal_LZWater's own player line. Colours Sonic 1 never used stay as they are.
     */
    static int[][] underwater(S1Terrain source, byte[][] placeholder, int[][] claims, byte[] water) {
        int[][] lines=new int[4][16];
        for (int line=0;line<4;line++) for (int c=0;c<16;c++) {
            int i=(line*16+c)*2;
            lines[line][c]=line==0?word(water,i):placeholder!=null && line<placeholder.length && placeholder[line]!=null
                && placeholder[line].length>=c*2+2?word(placeholder[line],c*2):0;
        }
        for (int[] claim : claims) lines[claim[0]][claim[1]]=claim[2];
        for (int line=1;line<4;line++) for (int c=0;c<16;c++) {
            int normal=lines[line][c], from=source.color(line,c)==normal?line*16+c:-1;
            for (int k=0;from<0 && k<64;k++) if (source.color(k/16,k%16)==normal) from=k;
            if (from>=0) lines[line][c]=word(water,from*2);
        }
        return lines;
    }
    private static int word(byte[] bytes,int i) { return (bytes[i]&0xFF)<<8|bytes[i+1]&0xFF; }

    /** Sonic 1's animated Marble Zone tiles: ArtTile_MZ_Animated_Magma ($2D2, 16) and _Lava ($2E2, 8). */
    static boolean lavaPattern(int pattern) { return pattern>=0x2D2 && pattern<0x2E2+8; }

    /** The pattern drawn at a chamber pixel, from the block and chunk words (chunk flips included). */
    static int patternAt(S1Terrain source, Chamber chamber, int x, int y) {
        if (x<0 || y<0 || x>=chamber.width || y>=chamber.height) return -1;
        int cell=chamber.cells[x/chamber.size+y/chamber.size*chamber.cols];
        if (cell<=0 || cell>=source.blocks().length) return -1;
        int word=source.blocks()[cell][(y%chamber.size/16)*16+x%chamber.size/16];
        int qx=(x%16)/8^((word>>10)&1), qy=(y%16)/8^((word>>11)&1);
        return source.chunks()[word&0x3FF][qy*2+qx]&0x7FF;
    }

    /** Each pool drawn as deep as the stock act draws its lava and magma tiles, and no deeper: the
     * kit-side guess ({@link Chamber#findLava}) can reach a floor far below across open air. */
    static void fitLava(S1Terrain source, Chamber chamber) {
        for (int i=0;i<chamber.lava.size();i++) {
            var pool=chamber.lava.get(i);
            int surface=pool.y()+10, depth=Integer.MAX_VALUE;
            for (int x=pool.x()+4;x<pool.x()+pool.w();x+=8) {
                int y=surface;
                while (lavaPattern(patternAt(source,chamber,x,y))) y+=8;
                depth=Math.min(depth,y-surface);
            }
            if (depth!=Integer.MAX_VALUE && depth>=16) chamber.lava.set(i,new Chamber.Lava(pool.x(),pool.y(),pool.w(),depth+10));
        }
    }

    public static List<ObjectSpawn> objects(Chamber chamber) { return objects(chamber,null); }
    private static List<ObjectSpawn> objects(Chamber chamber,RuinsSession session) {
        List<ObjectSpawn> spawns = new ArrayList<>();
        spawns.add(RuinsContent.spawn("ruins-controller", 0, chamber.entryX, ORIGIN+chamber.entryY));
        int i=0;
        for (var thing : chamber.things) {
            if(session!=null && session.taken(i)) { i++; continue; }
            int stock = switch (thing.type()) {
                case Chamber.SPRING -> 7; case Chamber.SPIKES -> 8;
                case Chamber.MONITOR -> thing.param()<0?1:0;
                case Chamber.BUBBLES -> 0x54;
                default -> 0;
            };
            if (stock != 0) {
                int subtype = stock==7?2:stock==1?1:stock==0x54?0x80:0; // S3K Obj_Monitor: subtype 1 = ten rings.
                int y=thing.y()+ORIGIN-(stock==7?8:stock==8?16:16);
                spawns.add(new ObjectSpawn(thing.x(),y,stock,subtype,0,false,y,i+1));
            } else {
                spawns.add(RuinsContent.spawn("ruins-thing", i,thing.x(),ORIGIN+thing.y()));
            }
            i++;
        }
        if (chamber.elevatorX>=0) {
            int y=ORIGIN+chamber.elevatorY-32;
            spawns.add(new ObjectSpawn(chamber.elevatorX,y,0x34,1,0,false,y,i+1));
        }
        spawns.sort(Comparator.comparingInt(ObjectSpawn::x));
        return spawns;
    }
}
