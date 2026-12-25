package starpost.realruins;

import com.openggf.game.*;
import com.openggf.data.Rom;
import com.openggf.level.Palette;
import starpost.ruins.Chamber;

/** The generated waterline drives the engine's real water movement, drowning countdown and
 * Labyrinth's underwater palette. Without the palette the widescreen water split drew a void. */
public final class RuinsWater implements WaterDataProvider {
    private final int line;
    private final RuinsSession session;
    public RuinsWater(RuinsSession session) { this.session=session; line=session.chamber()==null?Chamber.NO_WATER:session.chamber().waterY; }
    public boolean hasWater(int zone,int act,PlayerCharacter player) { return line!=Chamber.NO_WATER; }
    public int getStartingWaterLevel(int zone,int act) { return line+RuinsLevel.ORIGIN; }
    /** Labyrinth's own Pal_LZWater, packed like the chamber's lines ({@link RuinsLevel#underwater}). */
    public Palette[] getUnderwaterPalette(Rom rom,int zone,int act,PlayerCharacter player) {
        int[][] lines=session.underwater();
        if(lines==null) return null;
        PlayerCharacter character=farmer(player);
        Palette line0=hostPlayerLine(rom,character);
        // The chamber's own S3K sprites (monitor, Star Post, explosions) keep Sonic's dry line
        // whoever farms, so they take Sonic's wet line too.
        Palette scenery=character==PlayerCharacter.KNUCKLES?hostPlayerLine(rom,PlayerCharacter.SONIC_ALONE):line0;
        if(scenery!=null) {
            int[] rgb=new int[16];
            for(int c=0;c<16;c++) { var colour=scenery.getColor(c); rgb[c]=0xFF000000|(colour.r&0xFF)<<16|(colour.g&0xFF)<<8|colour.b&0xFF; }
            session.waterPlayerLine(rgb);
        }
        Palette[] out=new Palette[4];
        for(int i=0;i<4;i++) {
            byte[] bytes=new byte[32];
            for(int c=0;c<16;c++) { bytes[c*2]=(byte)(lines[i][c]>>8); bytes[c*2+1]=(byte)lines[i][c]; }
            out[i]=new Palette(); out[i].fromSegaFormat(bytes);
            if(i==0 && line0!=null) for(int c=0;c<16;c++)
                if(RuinsLevel.playerCell(lines[0][c])) out[0].setColor(c,line0.getColor(c));
        }
        return out;
    }
    /**
     * The character the chamber's player is. The act's team comes from the farmer, but the engine
     * asks with the session's configured character, so Knuckles would get Sonic's line.
     */
    private PlayerCharacter farmer(PlayerCharacter asked) {
        var game=session.game(); String farmer=game==null?null:game.farmer;
        if("knuckles".equals(farmer)) return PlayerCharacter.KNUCKLES;
        if("tails".equals(farmer)) return PlayerCharacter.TAILS_ALONE;
        if("sonic".equals(farmer)) return PlayerCharacter.SONIC_ALONE;
        return asked;
    }
    /** Pal_Sonic and Pal_LZSonWater: Sonic 1's player line above and below Labyrinth's water (sonic.lst). */
    static final int PAL_S1_SONIC=0x2380, PAL_S1_LZ_SONIC_WATER=0x2820;
    /** Pal_SonicTails: the player line the chamber keeps above the water (sonic3k.lst). */
    static final int PAL_S3K_SONIC_TAILS=0x0A8A3C;

    /**
     * The underwater player line for this character. Each colour of Sonic 3 &amp; Knuckles' player
     * line that is a shade of Sonic 1's (Sonic's blues, skin, shoes, gloves) turns the colour
     * Labyrinth turns that Sonic 1 cell (Pal_Sonic to Pal_LZSonWater), so Sonic matches Sonic 1's
     * Labyrinth. Colours Sonic 1's player never used (Tails' fur, the outline) and Knuckles' own
     * cells 2-4 take the host's authored-water player line: on Sonic 3 &amp; Knuckles, Hydrocity Act
     * 1's, with Pal_WaterKnux for Knuckles.
     */
    private Palette hostPlayerLine(Rom rom,PlayerCharacter player) {
        var host=session.hostWater();
        if(host==null || !host.supportsWater()) return null;
        Palette line;
        try {
            var water=host.create(com.openggf.game.modzone.ModLevelSettings.DEFAULT.withWaterHeight(0),rom).water();
            Palette[] lines=water==null?null:water.getUnderwaterPalette(rom,0,0,player);
            if(lines==null || lines.length==0 || lines[0]==null) return null;
            line=lines[0].deepCopy();
        } catch(java.io.IOException e) { return null; }
        var art=session.art();
        if(art==null) return line;
        byte[] dry=art.art.s3k.read(PAL_S3K_SONIC_TAILS,32), s1Dry=art.art.s1.read(PAL_S1_SONIC,32), s1Wet=art.art.s1.read(PAL_S1_LZ_SONIC_WATER,32);
        for(int c=0;c<16;c++) {
            if(player==PlayerCharacter.KNUCKLES && c>=2 && c<=4) continue;
            int colour=word(dry,c*2), best=-1, bestDistance=Integer.MAX_VALUE;
            for(int k=0;k<16;k++) {
                int distance=shade(colour,word(s1Dry,k*2));
                if(distance<bestDistance) { best=k; bestDistance=distance; }
            }
            if(best>=0) line.getColor(c).fromSegaFormat(s1Wet,best*2);
        }
        return line;
    }
    /**
     * How far apart two player colours are, in the VDP's 2-unit colour steps, when they are the
     * same shade of the same colour: every channel within one step and at most two steps in all
     * (Sonic 3 &amp; Knuckles redrew Sonic's blues one step from Sonic 1's: E66 against C66). Further
     * apart, or another colour (Tails' orange against Sonic 1's yellow), is no match.
     */
    private static int shade(int a,int b) {
        int total=0;
        for(int shift=0;shift<=8;shift+=4) {
            int d=Math.abs((a>>shift&0xE)-(b>>shift&0xE));
            if(d>2) return Integer.MAX_VALUE;
            total+=d;
        }
        return total<=4?total:Integer.MAX_VALUE;
    }
    private static int word(byte[] bytes,int i) { return (bytes[i]&0xFF)<<8|bytes[i+1]&0xFF;
    }
    public DynamicWaterHandler getDynamicHandler(int zone,int act,PlayerCharacter player) { return null; }
}
