package chaos;

import java.util.*;

/** Player preferences are durable; the admitted copy belongs to captured run history. */
public record ChaosSettings(int intervalSeconds, int durationQuarters, int maxActive, Set<String> selected,
                            boolean enabled, long seed) {
    public static final int MIN_INTERVAL=1,MAX_INTERVAL=120,MIN_ACTIVE=1,MAX_ACTIVE=5;
    public ChaosSettings {
        if (intervalSeconds<MIN_INTERVAL || intervalSeconds>MAX_INTERVAL || durationQuarters<1 || durationQuarters>12)
            throw new IllegalArgumentException("Interval must be 1..120 seconds; duration must be 0.25..3 times");
        if (maxActive<MIN_ACTIVE || maxActive>MAX_ACTIVE) throw new IllegalArgumentException("Max active must be 1..5 effects");
        selected=Set.copyOf(selected);
        if(selected.size()>105) throw new IllegalArgumentException("Too many selected effects");
    }
    public static ChaosSettings defaults(ChaosCatalog catalogue) {
        return new ChaosSettings(30,4,2,catalogue.defaults(),false,0);
    }
    /**
     * The next menu interval step above or below {@code seconds}: 1, 2, 3, 5, 10, 15 ... 120. Any whole second in
     * 1..120 is valid in saved settings; an off-step value moves to the nearest step in that direction.
     */
    public static int stepInterval(int seconds,int direction) {
        if(direction>0) return seconds<3?seconds+1:seconds<5?5:Math.min(MAX_INTERVAL,(seconds/5+1)*5);
        if(direction<0) return seconds<=1?MIN_INTERVAL:seconds<=3?seconds-1:seconds<=5?3:(seconds-1)/5*5;
        return seconds;
    }
    public ChaosSettings validate(ChaosCatalog catalogue) {
        selected.forEach(catalogue::effect); return this;
    }
    public ChaosSettings select(String id,boolean include,ChaosCatalog catalogue) {
        catalogue.effect(id); var next=new LinkedHashSet<>(selected);
        if(include) next.add(id); else next.remove(id);
        return selection(next);
    }
    public ChaosSettings selection(Set<String> next) { return new ChaosSettings(intervalSeconds,durationQuarters,maxActive,next,enabled,seed); }
    public ChaosSettings interval(int seconds) { return new ChaosSettings(seconds,durationQuarters,maxActive,selected,enabled,seed); }
    public ChaosSettings multiplier(int quarters) { return new ChaosSettings(intervalSeconds,quarters,maxActive,selected,enabled,seed); }
    public ChaosSettings maxActive(int count) { return new ChaosSettings(intervalSeconds,durationQuarters,count,selected,enabled,seed); }
    public ChaosSettings enabled(boolean value) { return new ChaosSettings(intervalSeconds,durationQuarters,maxActive,selected,value,seed); }
}
