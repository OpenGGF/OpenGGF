package chaos;

import com.openggf.mods.ModMessages;
import com.openggf.mods.ModStorage;
import com.openggf.mods.state.*;
import java.util.*;

/** Bounded owner-local preferences. Retry writes never rerun an activation or reward. */
public final class ChaosPreferences {
    private enum ErrorKind { NONE, LOAD_UNAVAILABLE, SAVE_FAILED }
    private final ChaosCatalog catalogue;
    private final ModMessages messages;
    private final ModSaveSlot<ChaosSettings> slot;
    private ChaosSettings saved;
    private ErrorKind errorKind=ErrorKind.NONE;
    private String errorDetail="";
    public ChaosPreferences(ModStorage storage,ChaosCatalog catalogue) {this(storage,catalogue,null);}
    public ChaosPreferences(ModStorage storage,ChaosCatalog catalogue,ModMessages messages) {
        this.catalogue=catalogue;this.messages=messages;
        saved=ChaosSettings.defaults(catalogue);
        slot=new ModSaveSlot<>(storage,"settings.txt","settings-backup.txt",new ModSaveCodec<ChaosSettings>() {
            @Override public String encode(ChaosSettings settings) {
                settings.validate(catalogue);
                String selected=String.join(",",catalogue.effects().stream().map(ChaosCatalog.Effect::id)
                        .filter(settings.selected()::contains).toList());
                return VersionedSettings.empty(1).with("interval",Integer.toString(settings.intervalSeconds()))
                        .with("durationQuarters",Integer.toString(settings.durationQuarters()))
                        .with("maxActive",Integer.toString(settings.maxActive()))
                        .with("selected",selected).with("enabled",Boolean.toString(settings.enabled()))
                        .with("seed",Long.toString(settings.seed())).serialize();
            }
            @Override public ModSaveLoadResult<ChaosSettings> decode(String text) {
                try {
                    var seen=new HashSet<String>();
                    for(String line:text.split("\\R")) {
                        int equal=line.indexOf('=');
                        if(equal>0 && !seen.add(line.substring(0,equal).trim()))
                            return ModSaveLoadResult.rejected(ModSaveLoadResult.Status.CORRUPT);
                    }
                    var document=VersionedSettings.parse(text);
                    if(document.version()!=1) return ModSaveLoadResult.rejected(ModSaveLoadResult.Status.INCOMPATIBLE);
                    var values=document.entries();
                    // maxActive is optional: files written before MAX ACTIVE existed load with the default of 2.
                    var required=Set.of("formatVersion","interval","durationQuarters","selected","enabled","seed");
                    var keys=new HashSet<>(values.keySet());keys.remove("maxActive");
                    if(!keys.equals(required)) return ModSaveLoadResult.rejected(ModSaveLoadResult.Status.CORRUPT);
                    String enabled=values.get("enabled");
                    if(!enabled.equals("true") && !enabled.equals("false")) throw new IllegalArgumentException("Invalid toggle");
                    String ids=values.get("selected");
                    List<String> selected=ids.isEmpty()?List.of():List.of(ids.split(",",-1));
                    if(new HashSet<>(selected).size()!=selected.size()) throw new IllegalArgumentException("Duplicate effect");
                    var settings=new ChaosSettings(Integer.parseInt(values.get("interval")),
                            Integer.parseInt(values.get("durationQuarters")),values.containsKey("maxActive")?Integer.parseInt(values.get("maxActive")):2,new LinkedHashSet<>(selected),
                            Boolean.parseBoolean(enabled),Long.parseLong(values.get("seed"))).validate(catalogue);
                    return ModSaveLoadResult.valid(settings);
                } catch(RuntimeException invalid) {
                    return ModSaveLoadResult.rejected(ModSaveLoadResult.Status.CORRUPT);
                }
            }
        });
        var loaded=slot.load();
        if(loaded.value().isPresent()) saved=loaded.value().orElseThrow();
        else if(loaded.status()!=ModSaveLoadResult.Status.ABSENT) {errorKind=ErrorKind.LOAD_UNAVAILABLE;errorDetail=loaded.status().name();}
    }
    public ChaosSettings saved() { return saved; }
    public String error() { return error(messages); }
    public String error(ModMessages m) { return errorMessage().resolve(m); }
    public ChaosUi.Message errorMessage() {
        return switch(errorKind) {
            case NONE -> ChaosUi.Message.empty();
            case LOAD_UNAVAILABLE -> ChaosUi.Message.of("prefs.error.unavailable",Map.of("status",errorDetail),"Settings unavailable: "+errorDetail);
            case SAVE_FAILED -> ChaosUi.Message.of("prefs.error.not_saved",Map.of("result",errorDetail),"Settings not saved: "+errorDetail);
        };
    }
    public boolean save(ChaosSettings next) {
        var result=slot.save(next.validate(catalogue));
        if(result!=ModSaveWriteResult.SAVED) { errorKind=ErrorKind.SAVE_FAILED; errorDetail=result.name(); return false; }
        saved=next; errorKind=ErrorKind.NONE; errorDetail=""; return true;
    }
    /** Explicit Reset is the only path that elects replacement of rejected preference bytes. */
    public boolean reset() { slot.allowReplacement(); return save(ChaosSettings.defaults(catalogue)); }
}
