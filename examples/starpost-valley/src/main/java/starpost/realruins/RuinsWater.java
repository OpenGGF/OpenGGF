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
        Palette[] out=new Palette[4];
        for(int i=0;i<4;i++) {
            byte[] bytes=new byte[32];
            for(int c=0;c<16;c++) { bytes[c*2]=(byte)(lines[i][c]>>8); bytes[c*2+1]=(byte)lines[i][c]; }
            out[i]=new Palette(); out[i].fromSegaFormat(bytes);
        }
        return out;
    }
    public DynamicWaterHandler getDynamicHandler(int zone,int act,PlayerCharacter player) { return null; }
}
