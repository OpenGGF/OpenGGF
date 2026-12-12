package starpost.realtown;

/** Sonic 1's bridge bend (Obj11 Bri_Bend, s1disasm _incObj/11 GHZ Bridge.asm) over its own
 * ROM tables: Bri_Data_Y_Max (17 rows by log count) and Bri_Data_Align (16 rows by the player's log). */
public record BridgeBend(byte[] yMax, byte[] align) {
    /** REV01 addresses of Bri_Data_Y_Max and Bri_Data_Align (sonic.lst). */
    public static final int Y_MAX=0x7D4A, ALIGN=0x7E5A;

    /** Log {@code i}'s drop in pixels: (weight+1) * max depression * sin(angle) >> 16. */
    public static int offset(BridgeBend bend,int logs,int playerLog,int i,int angle) {
        if(bend==null || angle<=0 || logs<1) return 0;
        int sine=(int)Math.round(Math.sin(Math.min(angle,0x40)*Math.PI/128)*256);
        int max=at(bend.yMax,Math.min(logs,16),Math.min(playerLog,15));
        int weight;
        if(i<=playerLog) weight=at(bend.align,Math.min(playerLog,15),i);
        else {
            int right=Math.min(logs-1-playerLog,15);
            weight=at(bend.align,right,Math.min(Math.max(logs-1-i,0),right));
        }
        return (int)(((long)(weight+1)*max*sine)>>16);
    }
    private static int at(byte[] table,int row,int column) {
        int index=row*16+column;
        return table==null || index>=table.length?0:Byte.toUnsignedInt(table[index]);
    }
}
