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
        var lava=fitLava(source, chamber);
        if (session!=null) session.lava(lava);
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
    /** Marks an underwater player-line cell the host fills for the current character; the low
     * word keeps Pal_LZWater's colour for a host without authored water. */
    static final int PLAYER_CELL=0x10000;
    static boolean playerCell(int value) { return (value&PLAYER_CELL)!=0; }

    /**
     * Labyrinth's underwater palette in the chamber's packed lines. The encoder moves Sonic 1's
     * colours to new cells, so each cell takes the Pal_LZWater word of the Sonic 1 colour it shows:
     * its own line and cell when that colour is still there, else the first cell with that colour.
     * Line 0 belongs to the player, whose Sonic 3 &amp; Knuckles sprites do not use Sonic 1's player
     * colours: its unclaimed cells are {@link #PLAYER_CELL}, filled per character by
     * {@link RuinsWater} from the host's own underwater player line. Colours Sonic 1 never used
     * stay as they are.
     */
    static int[][] underwater(S1Terrain source, byte[][] placeholder, int[][] claims, byte[] water) {
        int[][] lines=new int[4][16];
        for (int line=0;line<4;line++) for (int c=0;c<16;c++) {
            lines[line][c]=line==0?PLAYER_CELL|word(water,c*2):placeholder!=null && line<placeholder.length && placeholder[line]!=null
                && placeholder[line].length>=c*2+2?word(placeholder[line],c*2):0;
        }
        for (int[] claim : claims) lines[claim[0]][claim[1]]=claim[2];
        for (int line=0;line<4;line++) for (int c=0;c<16;c++) {
            if (playerCell(lines[line][c])) continue;
            int normal=lines[line][c], from=source.color(line,c)==normal?line*16+c:-1;
            for (int k=0;from<0 && k<64;k++) if (source.color(k/16,k%16)==normal) from=k;
            if (from>=0) lines[line][c]=word(water,from*2);
        }
        return lines;
    }
    private static int word(byte[] bytes,int i) { return (bytes[i]&0xFF)<<8|bytes[i+1]&0xFF; }

    /** Sonic 1's animated Marble Zone tiles: ArtTile_MZ_Animated_Magma ($2D2, 16) and _Lava ($2E2, 8). */
    static final int MAGMA=0x2D2, SURFACE=0x2E2;
    static boolean lavaPattern(int pattern) { return pattern>=MAGMA && pattern<SURFACE+8; }

    /** The pattern word drawn at a chamber pixel, flips included (block flips applied), or -1. */
    static int tileWord(S1Terrain source, Chamber chamber, int x, int y) {
        if (x<0 || y<0 || x>=chamber.width || y>=chamber.height) return -1;
        return blockTile(source,chamber.cells[x/chamber.size+y/chamber.size*chamber.cols],x%chamber.size,y%chamber.size);
    }

    /** The pattern word at a pixel of a stock 256x256 block, flips included, or -1. */
    static int blockTile(S1Terrain source, int block, int x, int y) {
        if (block<=0 || block>=source.blocks().length) return -1;
        int word=source.blocks()[block][(y/16)*16+x/16];
        int fx=(word>>10)&1, fy=(word>>11)&1;
        int pattern=source.chunks()[word&0x3FF][((y%16)/8^fy)*2+((x%16)/8^fx)];
        return pattern^(fx<<11)^(fy<<12);
    }

    /** Each stock block's lava cells (8x8, row by row) for {@link starpost.ruins.RomKit#lava}. */
    public static java.util.BitSet[] lavaCells(S1Terrain source) {
        java.util.BitSet[] cells=new java.util.BitSet[source.blocks().length];
        for (int block=1;block<cells.length;block++) {
            cells[block]=new java.util.BitSet(1024);
            for (int y=0;y<256;y+=8) for (int x=0;x<256;x+=8)
                if (lavaPattern(blockTile(source,block,x,y)&0x7FF)) cells[block].set(y/8*32+x/8);
        }
        return cells;
    }

    /**
     * Marble Zone's lava, drawn where the stock act draws it: every 8x8 cell whose pattern is one
     * of the animated lava tiles. The kit draws those tiles at their blank first frame, so this is
     * where the lava's picture goes. Cells are merged into rectangles that show one stretch of the
     * same art: AniArt_MZ_Magma's 32x32 magma (16 tiles, four columns of four) or Art_MzLava1's
     * 32x16 surface (8 tiles, four columns of two), at the phase and flip the stock tiles give.
     * When generation knew the cells ({@link Chamber#lavaCells}), those decide; a filled pocket
     * shows magma at the art's own grid.
     */
    static List<LavaPiece> lavaPieces(S1Terrain source, Chamber chamber) {
        List<LavaPiece> done=new ArrayList<>(), open=new ArrayList<>();
        int tilesWide=chamber.width/8, tilesHigh=chamber.height/8;
        for (int ty=0;ty<tilesHigh;ty++) {
            List<LavaPiece> row=new ArrayList<>();
            LavaPiece run=null;
            for (int tx=0;tx<=tilesWide;tx++) {
                LavaPiece tile=tx<tilesWide?lavaTile(source,chamber,tx*8,ty*8):null;
                if (chamber.lavaCells!=null) tile=tx<tilesWide && chamber.lavaCells.get(ty*tilesWide+tx)
                    ? tile!=null?tile:new LavaPiece(tx*8,ty*8,8,8,false,0,0,false,false) : null;
                if (run!=null && tile!=null && run.sameArt(tile) && run.x()+run.w()==tile.x())
                    run=new LavaPiece(run.x(),run.y(),run.w()+8,8,run.surface(),run.ox(),run.oy(),run.flipX(),run.flipY());
                else { if (run!=null) row.add(run); run=tile; }
            }
            List<LavaPiece> next=new ArrayList<>();
            for (LavaPiece piece : row) {
                LavaPiece above=null;
                for (LavaPiece o : open) if (o.x()==piece.x() && o.w()==piece.w() && o.y()+o.h()==piece.y() && o.sameArt(piece)) above=o;
                if (above!=null) { open.remove(above); piece=new LavaPiece(above.x(),above.y(),above.w(),above.h()+8,above.surface(),above.ox(),above.oy(),above.flipX(),above.flipY()); }
                next.add(piece);
            }
            done.addAll(open);
            open=next;
        }
        done.addAll(open);
        return done;
    }

    private static LavaPiece lavaTile(S1Terrain source, Chamber chamber, int x, int y) {
        int word=tileWord(source,chamber,x,y), pattern=word&0x7FF;
        if (word<0 || !lavaPattern(pattern)) return null;
        boolean surface=pattern>=SURFACE, flipX=(word&0x800)!=0, flipY=(word&0x1000)!=0;
        int tall=surface?2:4, t=pattern-(surface?SURFACE:MAGMA), column=t/tall, line=t%tall;
        int ox=Math.floorMod(x-(flipX?3-column:column)*8,32), oy=Math.floorMod(y-(flipY?tall-1-line:line)*8,tall*8);
        return new LavaPiece(x,y,8,8,surface,ox,oy,flipX,flipY);
    }

    /**
     * The lava pieces a Marble Ruins chamber draws. A kit that knows the stock lava cells already
     * gave generation the same cells; without it, the cells replace the guessed pools here.
     */
    static List<LavaPiece> fitLava(S1Terrain source, Chamber chamber) {
        if (chamber.band!=starpost.ruins.RuinsRules.MARBLE) return List.of();
        List<LavaPiece> pieces=lavaPieces(source,chamber);
        if (pieces.isEmpty() || chamber.kit.knowsLava()) return pieces;
        chamber.lava.clear();
        for (LavaPiece piece : pieces) chamber.lava.add(new Chamber.Lava(piece.x(),piece.y(),piece.w(),piece.h()));
        return pieces;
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
