package starpost.realtown;

import java.util.ArrayList;
import java.util.List;
import starpost.valley.Ground;

/** The ground neighbours walk, west to east, with a level log bridge over any bottomless pit.
 * The route follows the lowest walkable surface: it passes under ledges and through the loop
 * rather than over them, and climbs at most {@link #CLIMB} pixels a column. Bridges are Sonic 1
 * Green Hill bridges (Obj11): flat between the banks, at most sixteen logs. The same immutable
 * route locates villagers and the real solid bridge objects. */
public final class TownWalkRoute {
    public static final int STEP=16;
    /** Bri_Data_Y_Max has rows for up to sixteen logs. */
    public static final int MAX_LOGS=16;
    static final int CLIMB=12;
    /** A bridge: its first column, its log count and the deck surface both banks stand at. */
    public record Span(int first,int logs,int surface) {
        public int left() { return first*STEP; }
        public int centreX() { return left()+logs*STEP/2; }
    }
    private final int[] height;
    private final List<Span> spans=new ArrayList<>();
    public TownWalkRoute(Ground ground) {
        height=new int[ground.right()/STEP];
        int bottomless=ground.originY()+512, previous=-1;
        boolean[] pit=new boolean[height.length];
        for(int i=0;i<height.length;i++) {
            int x=i*STEP+STEP/2;
            int floor=ground.floorBelow(x,previous<0?ground.originY():Math.max(ground.originY(),previous-CLIMB));
            pit[i]=floor>=bottomless;
            height[i]=floor;
            if(!pit[i]) previous=floor;
        }
        for(int i=0;i<height.length;) {
            if(!pit[i]) { i++; continue; }
            int first=i; while(i<height.length && pit[i]) i++;
            int left=first>0?height[first-1]:-1, right=i<height.length?height[i]:-1;
            int surface=left<0?right:right<0?left:Math.min(left,right);
            // A pit wider than one bridge stays a pit; Sonic 1 never spans more than sixteen logs.
            if(surface<0 || i-first>MAX_LOGS) continue;
            spans.add(new Span(first,i-first,surface));
            for(int c=first;c<i;c++) height[c]=surface;
        }
    }
    public int floor(int x) { return height[Math.max(0,Math.min(height.length-1,x/STEP))]; }
    public List<Span> bridges() { return List.copyOf(spans); }
    public int size() { return height.length; }
    public int x(int i) { return i*STEP+STEP/2; }
}
