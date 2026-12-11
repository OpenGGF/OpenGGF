package chaos;

import com.openggf.mods.*;
import java.util.*;

/** Behavioral checks for rarity, admission/rewind, rejected settings and actual sidegame input. */
public final class ChaosModelChecks {
    private static void check(boolean value,String message) { if(!value) throw new AssertionError(message); }
    private static final class Port implements ChaosSchedule.Admission {
        long id; final List<String> log=new ArrayList<>(); final Set<Long> alive=new HashSet<>();
        @Override public boolean eligible(ChaosCatalog.Effect effect,Map<String,Object> options) {return true;}
        @Override public long activate(ChaosCatalog.Effect effect,Map<String,Object> options,int duration) {
            alive.add(++id);log.add(effect.id()+":"+new TreeMap<>(options)+":"+duration);return id;
        }
        @Override public void cancel(long activation) {alive.remove(activation);log.add("cancel:"+activation);}
    }
    public static void emptyPoolPreservesRandomnessAndRarePoolCannotEscalate() {
        var catalogue=new ChaosCatalog();
        var empty=new ChaosSchedule(catalogue,new ChaosSettings(5,4,2,Set.of(),true,1),17,DecisionSource.local());
        long seed=empty.capture().random();Port port=new Port();
        for(int n=0;n<10000;n++) empty.presentation(port);
        check(seed==empty.capture().random() && port.id==0,"Empty pool consumed RNG or activated an effect");
        var rare=new ChaosSchedule(catalogue,new ChaosSettings(5,4,2,Set.of("gravity-roulette"),true,1),17,DecisionSource.local());
        for(int n=0;n<150000;n++) rare.presentation(port);
        check(port.id>0 && port.id<15,"Rare-only selection renormalized upwards or never ran");
    }
    public static void capturedScheduleReplaysChoicesAndExpiry() {
        var c=new ChaosCatalog();Port port=new Port();
        var schedule=new ChaosSchedule(c,new ChaosSettings(5,1,2,Set.of("moon-gravity","heavy-gravity","bobble-head"),true,1),77,DecisionSource.local());
        for(int n=0;n<1700;n++) schedule.presentation(port);
        var snapshot=schedule.capture();long id=port.id;Set<Long> alive=Set.copyOf(port.alive);
        port.log.clear();for(int n=0;n<8000;n++) schedule.presentation(port);
        var original=List.copyOf(port.log);var state=schedule.capture();
        schedule.restore(snapshot);port.id=id;port.alive.clear();port.alive.addAll(alive);port.log.clear();
        for(int n=0;n<8000;n++) schedule.presentation(port);
        check(original.equals(port.log),"Restored schedule changed configuration/order/expiry");
        check(state.equals(schedule.capture()),"Restored schedule changed its captured state");
        check(schedule.active().size()<=2,"Overlap exceeded the budget");
        schedule.edit(schedule.settings().enabled(false),port);
        check(schedule.active().isEmpty() && port.alive.isEmpty(),"Pause left an owned policy active");
        var grace=new ChaosSchedule(c,new ChaosSettings(30,4,2,Set.of("brake-check"),true,1),77,DecisionSource.local());
        grace.edit(grace.settings().interval(5),port);
        check(grace.countdown()==600,"Editing interval erased initial five-second grace");
    }
    /** Largest overlap a schedule reaches; every step must keep one lease per family and one nonvisual lease. */
    private static int peakOverlap(ChaosCatalog c,ChaosSchedule schedule,Port port,int presentations,Set<String> families) {
        int peak=0;
        for(int n=0;n<presentations;n++) {
            schedule.presentation(port);
            var active=schedule.active();
            var seen=new HashSet<String>();int nonVisual=0;
            for(var value:active) {
                var effect=c.effect(value.effect());
                check(seen.add(effect.family()),"Two leases shared the "+effect.family()+" family");
                if(effect.category()!=ChaosCatalog.Category.VISUAL)nonVisual++;
            }
            check(nonVisual<=1,"More than one nonvisual effect ran at once: "+active);
            check(active.size()<=schedule.settings().maxActive(),"Overlap exceeded MAX ACTIVE: "+active.size());
            if(active.size()>peak) {peak=active.size();families.clear();families.addAll(seen);}
        }
        return peak;
    }
    /** MAX ACTIVE 5 with a one-second interval piles five effects from five families on screen within seconds. */
    public static void maxActiveFiveStacksDistinctFamiliesAtOneSecond() {
        var c=new ChaosCatalog();Port port=new Port();
        var settings=ChaosSettings.defaults(c).enabled(true).interval(1).maxActive(5);
        var schedule=new ChaosSchedule(c,settings,91,DecisionSource.local());
        var families=new HashSet<String>();
        // Five seconds of grace, then one draw a second: the fifth draw lands at presentation 600.
        int peak=peakOverlap(c,schedule,port,600,families);
        check(peak==5 && families.size()==5,"MAX ACTIVE 5 at 1s reached "+peak+" effects from "+families);
        peak=Math.max(peak,peakOverlap(c,schedule,port,36000,families));
        check(peak==5,"MAX ACTIVE 5 lost its stack: "+peak);
        check(ChaosSettings.stepInterval(5,-1)==3 && ChaosSettings.stepInterval(3,-1)==2 && ChaosSettings.stepInterval(2,-1)==1
                && ChaosSettings.stepInterval(1,-1)==1 && ChaosSettings.stepInterval(3,1)==5 && ChaosSettings.stepInterval(5,1)==10
                && ChaosSettings.stepInterval(120,1)==120,"Interval steps are not 1,2,3,5,10..120");
    }
    /** Defaults keep the original pacing: a 30-second interval and at most two effects, even when draws come every second. */
    public static void defaultSettingsStillCapAtTwo() {
        var c=new ChaosCatalog();var defaults=ChaosSettings.defaults(c);
        check(defaults.maxActive()==2 && defaults.intervalSeconds()==30 && defaults.durationQuarters()==4,"Default pacing changed: "+defaults);
        var families=new HashSet<String>();
        int peak=peakOverlap(c,new ChaosSchedule(c,defaults.enabled(true),91,DecisionSource.local()),new Port(),36000,families);
        check(peak<=2,"Default settings exceeded two effects: "+peak);
        peak=peakOverlap(c,new ChaosSchedule(c,defaults.enabled(true).interval(1),91,DecisionSource.local()),new Port(),36000,families);
        check(peak==2,"Default MAX ACTIVE did not cap a one-second interval at two: "+peak);
        boolean rejected=false;
        try {defaults.maxActive(6);} catch(IllegalArgumentException expected) {rejected=true;}
        check(rejected,"MAX ACTIVE accepted six");
        rejected=false;
        try {defaults.interval(0);} catch(IllegalArgumentException expected) {rejected=true;}
        check(rejected,"Interval accepted zero seconds");
    }
    private static final class Storage implements ModStorage {
        final Map<String,String> files=new HashMap<>(); boolean writable=true;
        @Override public Optional<String> read(String name) {return Optional.ofNullable(files.get(name));}
        @Override public boolean write(String name,String text) {if(!writable)return false;files.put(name,text);return true;}
        @Override public Optional<byte[]> readBytes(String name) {return Optional.empty();}
        @Override public boolean writeBytes(String name,byte[] bytes) {return false;}
        @Override public boolean delete(String name) {return files.remove(name)!=null;}
        @Override public List<String> list() {return files.keySet().stream().sorted().toList();}
    }
    public static void settingsPreserveRejectedBytesAndRetryWithoutApplyingGameplay() {
        var c=new ChaosCatalog();var store=new Storage();var prefs=new ChaosPreferences(store,c);
        var wanted=ChaosSettings.defaults(c).enabled(true).interval(1).multiplier(3).maxActive(5).select("ring-pong",true,c);
        check(prefs.save(wanted),"Valid preference publication failed");
        check(new ChaosPreferences(store,c).saved().equals(wanted),"Preferences did not round trip");
        String original=store.files.get("settings.txt");store.writable=false;
        check(!prefs.save(wanted.interval(120)),"Failed storage publication was accepted");
        check(prefs.saved().equals(wanted) && store.files.get("settings.txt").equals(original),"Failure changed admitted settings or bytes");
        store.writable=true;check(prefs.save(wanted.interval(120)),"Retry did not publish");
        store.files.put("settings.txt","formatVersion=99\nprivate=keep-me\n");
        var future=new ChaosPreferences(store,c);check(!future.save(wanted),"Future settings overwritten without reset");
        check(store.files.get("settings.txt").contains("keep-me"),"Unknown user bytes were discarded");
        check(future.reset(),"Explicit reset could not replace rejected bytes");
        store.files.remove("settings-backup.txt");
        store.files.put("settings.txt",original+"interval=5\n");
        check(!new ChaosPreferences(store,c).save(wanted),"Ambiguous duplicate fields were accepted and overwritten");
        // A file written before MAX ACTIVE existed has no maxActive key: it loads with the default of 2.
        String legacy=original.lines().filter(line->!line.startsWith("maxActive=")).collect(java.util.stream.Collectors.joining("\n","","\n"));
        check(!legacy.contains("maxActive") && original.contains("maxActive=5"),"Fixture did not drop the maxActive key");
        var fresh=new Storage();fresh.files.put("settings.txt",legacy);var loaded=new ChaosPreferences(fresh,c);
        check(loaded.error().isEmpty() && loaded.saved().equals(wanted.maxActive(2)),"Pre-MAX ACTIVE settings did not load with 2: "+loaded.saved()+" "+loaded.error());
        for(String bad:new String[]{"maxActive=0","maxActive=6","maxActive=two","maxActive="}) {
            var broken=new Storage();broken.files.put("settings.txt",legacy+bad+"\n");
            var rejected=new ChaosPreferences(broken,c);
            check(!rejected.error().isEmpty() && rejected.saved().equals(ChaosSettings.defaults(c)),"Malformed "+bad+" was accepted");
        }
    }
    /** Every catalogue string uses CompactFont glyphs, and each description fits two 320-wide card lines. */
    public static void catalogueCopyIsGlyphSafeAndFitsTheDetailCard() {
        String allowed="ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 .:-_/+=><!?%[]()*,'&;";
        for(var effect:new ChaosCatalog().effects()) {
            for(String text:List.of(effect.name(),effect.description()))
                for(char c:text.toUpperCase(Locale.ROOT).toCharArray())check(allowed.indexOf(c)>=0,"Missing glyph '"+c+"' in "+effect.id());
            check(ChaosUi.wrap(effect.description(),300,3).size()<=2,"Description overflows the detail card: "+effect.id());
        }
    }
    public static void allSidegamesCaptureInputAndHaveBoundedCancellation() {
        var neutral=new ChaosSidegame.Input(false,false,false,false,0,false);
        for(var kind:ChaosSidegame.Kind.values()) {
            var game=new ChaosSidegame(kind,123);
            for(int n=0;n<60;n++) game.step(neutral);
            var snapshot=game.capture();
            var input=new ChaosSidegame.Input(true,false,false,false,1,false);
            for(int n=0;n<120;n++) game.step(input);
            var a=game.capture();game.restore(snapshot);
            for(int n=0;n<120;n++) game.step(input);
            var b=game.capture();
            check(a.age()==b.age() && a.score()==b.score() && a.random()==b.random()
                    && Arrays.equals(a.state(),b.state()) && Arrays.equals(a.board(),b.board()),"Sidegame replay changed: "+kind);
            var fresh=new ChaosSidegame(kind,9);fresh.step(new ChaosSidegame.Input(false,false,false,false,0,true));
            check(fresh.cancelled() && fresh.finished() && fresh.quietSeconds()==0,"Cancellation awarded or trapped player: "+kind);
            for(int n=0;n<1300;n++) game.step(neutral);
            check(game.finished() && game.age()<=1200,"Deadline failed for "+kind);
        }
        var snake=new ChaosSidegame(ChaosSidegame.Kind.SNAKE,1);int head=snake.capture().board()[0];
        for(int n=0;n<8;n++) snake.step(neutral);
        check(snake.capture().board()[0]==head+1,"Snake input/movement did not operate");
        var stack=new ChaosSidegame(ChaosSidegame.Kind.STACK,1);stack.step(new ChaosSidegame.Input(false,false,false,false,1,false));
        check(Arrays.stream(stack.capture().board()).anyMatch(v->v!=0),"Stack hard drop did not lock a real piece");
        var rhythm=new ChaosSidegame(ChaosSidegame.Kind.RHYTHM,2);
        for(int n=0;n<82;n++) rhythm.step(neutral);
        int lane=rhythm.capture().state()[0];rhythm.step(new ChaosSidegame.Input(false,false,false,false,1<<lane,false));
        check(rhythm.score()==1,"Rhythm hit did not score");
        var defence=new ChaosSidegame(ChaosSidegame.Kind.DEFENCE,8);
        for(int n=0;n<48;n++) defence.step(neutral);
        int occupied=-1;for(int i=0;i<24;i++) if(defence.capture().board()[i]>0) {occupied=i/8;break;}
        check(occupied>=0,"Defence never spawned an enemy");
        defence.step(new ChaosSidegame.Input(false,false,false,false,1<<occupied,false));
        for(int n=0;n<12;n++) defence.step(neutral);
        check(defence.score()==1,"Defender input failed to defeat the admitted enemy");
    }
}
