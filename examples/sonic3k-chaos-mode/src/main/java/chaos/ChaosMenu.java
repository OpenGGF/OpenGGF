package chaos;

import com.openggf.control.*;
import com.openggf.configuration.*;
import com.openggf.audio.GameSound;
import com.openggf.game.LevelInputOverlay;
import com.openggf.mods.ModMessages;
import com.openggf.mods.ui.*;
import java.util.*;

/** One title/pause menu; selected pool entries never toggle a backing definition permanently. */
public final class ChaosMenu implements LevelInputOverlay {
    /** Configuration controls in reading order; Up/Down visit them in this order. */
    private static final int INTERVAL=0,DURATION=1,MAX_ACTIVE=2,SEARCH=3,FILTER=4,ADD=5,REMOVE=6,DONE=7,CONTROLS=8;
    private static final int ENTER=257,BACKSPACE=259,KEYPAD_ENTER=335;
    private static final int ROW_HEIGHT=11,HOME_ROW=16;
    private final ChaosController controller;
    private final ChaosCatalog catalogue;
    private final ChaosPreferences preferences;
    private SonicConfigurationService configuration;
    private ChaosSettings draft;
    private boolean open,title,configure,launch,waiting,searchEditing,controllerHints;
    private MenuInput.Pointer mouseDown;
    private int dragY;
    private boolean dragged;
    private int row,panel,availableRow,selectedRow,availableFirst,selectedFirst,filter,width=320,height=224;
    /** Menu-only animation clock, advanced with menu input rather than drawing. */
    private long age,messageAt;
    private String search="",confirm="Enter",back="Esc",directions="Arrows",sideways="Left/Right";
    private ChaosUi.Message message=ChaosUi.Message.empty();
    private String messageEffectId="";
    private boolean messageEffectAdded;
    private Command command=Command.NONE;
    /** S3K sfx_Switch ($5B), the native menu cursor sound (MICA settings and the shared mutator screen use it too). */
    static final int SFX_SWITCH=0x5B;
    /** Native sound sink; the title runs outside a gameplay world, so cursor cues cannot wait for an observation callback. */
    private java.util.function.IntConsumer sound=MenuSounds::playNative;
    /** Semantic sink for the title's ring/skid cues, which the controller only plays inside gameplay. */
    private java.util.function.Consumer<GameSound> titleCue=MenuSounds::play;
    void sound(java.util.function.IntConsumer value) {sound=Objects.requireNonNull(value);}
    void titleCue(java.util.function.Consumer<GameSound> value) {titleCue=Objects.requireNonNull(value);}
    /** Same cue choices as the controller; on the title there is no observation callback, so play them now. */
    private void cue(boolean error) {
        if(title)titleCue.accept(error?ChaosController.refusal():GameSound.RING);
        else controller.cue(error);
    }
    /** One cursor click when Up/Down/Left/Right visibly moved the cursor or changed a value. */
    private void navigated(long before) {if(cursor()!=before)sound.accept(SFX_SWITCH);}
    private long cursor() {
        return Objects.hash(row,panel,availableRow,selectedRow,filter,draft.intervalSeconds(),draft.durationQuarters(),draft.maxActive());
    }
    private void setMessage(ChaosUi.Message value) {
        message=value==null?ChaosUi.Message.empty():value;
        messageEffectId="";
    }
    private void clearMessage() {
        message=ChaosUi.Message.empty();
        messageEffectId="";
    }
    private String currentMessage() {
        if(!messageEffectId.isEmpty()) {
            String name=catalogue.effect(messageEffectId).name(msg());
            return messageEffectAdded
                    ? t("menu.notice.added_one",Map.of("effect",name),"Added "+name)
                    : t("menu.notice.removed_one",Map.of("effect",name),"Removed "+name);
        }
        return message.resolve(msg());
    }
    public ChaosMenu(ChaosController controller,ChaosCatalog catalogue,ChaosPreferences preferences) {
        this.controller=controller;this.catalogue=catalogue;this.preferences=preferences;draft=preferences.saved();
    }
    public void configuration(SonicConfigurationService value) {configuration=value;}
    public void openTitle() {title=true;open=true;configure=false;waiting=false;row=0;draft=preferences.saved();setMessage(preferences.errorMessage());}
    public boolean open() {return open;}
    public boolean title() {return title;}
    public boolean consumeLaunch() {boolean result=launch;launch=false;return result;}
    public void titleInput(InputHandler input) {if(open && !waiting) handle(input);}
    @Override public boolean handleInput(InputHandler input) {
        if(title) return open;
        if(controller.sidegameActive()) {
            if(input!=null && (input.logical().player1().startPressed() || MenuInput.textKeyPressed(input,256)))
                controller.requestCancelSidegame();
            return true;
        }
        boolean pause=input!=null && (input.logical().player1().startPressed()
                || configuration!=null && input.isKeyPressed(configuration.getInt(SonicConfiguration.PAUSE_KEY)));
        if(!open) {
            if(!pause || controller.sidegameActive()) return false;
            open=true;configure=false;row=0;draft=preferences.saved();setMessage(preferences.errorMessage());cue(false);return true;
        }
        if(!waiting) handle(input);
        return true;
    }
    public void leaveTitle() {mouseDown=null;title=false;open=false;configure=false;waiting=false;}
    String query() {return search;}
    boolean typing() {return searchEditing;}
    @Override public boolean pausesGameplay() {return open && !title;}
    @Override public Command consumeCommand() {Command result=command;command=Command.NONE;return result;}
    @Override public void commandQueued(boolean blocked) {waiting=blocked;if(!blocked)open=false;}
    @Override public void close() {mouseDown=null;open=false;}
    private ModMessages msg() {return controller.messages();}
    private String t(String id,String fallback) {return ChaosUi.msg(msg(),id,fallback);}
    private String t(String id,Map<String,?> args,String fallback) {return ChaosUi.msg(msg(),id,args,fallback);}
    private List<String> homeRows() {
        return title?List.of(
                t("menu.home.start_chaos","Start Chaos"),
                t("menu.home.play_normally","Play normally"),
                t("menu.home.configure","Configure Chaos"),
                t("menu.home.reset_defaults","Reset defaults"),
                t("menu.home.return_hub","Return to hub")):
                List.of(
                        t("menu.home.resume","Resume play"),
                        t("menu.home.configure","Configure Chaos"),
                        draft.enabled()?t("menu.home.pause_chaos","Pause Chaos"):t("menu.home.enable_chaos","Enable Chaos"),
                        t("menu.home.clear_active","Clear active effects"),
                        t("menu.home.restart_act","Restart act"),
                        t("menu.home.return_hub","Return to hub"));
    }
    private String homeHelp(int index) {
        int seconds=draft.intervalSeconds();
        if(title) return switch(index) {
            case 0 -> t("menu.help.title.start_chaos",Map.of("seconds",seconds),
                    "Play Sonic 3 & Knuckles with a new surprise every "+(seconds==1?"second":seconds+" seconds")+". Save select comes next.");
            case 1 -> t("menu.help.title.play_normally","Plain Sonic 3 & Knuckles. You can switch Chaos on later from the pause menu.");
            case 2 -> t("menu.help.configure","Choose which effects can appear, how often, how many at once and how long they last.");
            case 3 -> t("menu.help.title.reset","Restore the 30 second interval, normal durations, 2 at once and the default effects.");
            default -> t("menu.help.title.return_hub","Leave this mod and return to the OpenGGF hub.");
        };
        return switch(index) {
            case 0 -> t("menu.help.pause.resume","Back to the action. Any changes apply as you resume.");
            case 1 -> t("menu.help.configure","Choose which effects can appear, how often, how many at once and how long they last.");
            case 2 -> draft.enabled()
                    ? t("menu.help.pause.disable","Stop new effects and clear the ones running now.")
                    : t("menu.help.pause.enable",Map.of("seconds",seconds),
                    "Start drawing effects again: a new surprise every "+(seconds==1?"second":seconds+" seconds")+".");
            case 3 -> t("menu.help.pause.clear","End every running effect immediately. The timer keeps going.");
            case 4 -> t("menu.help.pause.restart","Start this act again from the beginning.");
            default -> t("menu.help.pause.return_hub","Leave the game and return to the OpenGGF hub.");
        };
    }
    private boolean filtered() {return filter!=0 || !search.isEmpty();}
    private List<ChaosCatalog.Effect> list(boolean selected) {
        String q=search.toLowerCase(Locale.ROOT);
        return catalogue.effects().stream().filter(e->draft.selected().contains(e.id())==selected)
                .filter(e->filter==0 || e.category().ordinal()==filter-1)
                .filter(e->search.isEmpty()
                        || (e.name(msg())+" "+e.name()+" "+e.id()).toLowerCase(Locale.ROOT).contains(q)).toList();
    }
    /** Empty-list wording: nothing matches the search/filter, or every match is in the other list. */
    String emptyLabel(boolean selected) {
        if(!list(selected).isEmpty())return "";
        return list(!selected).isEmpty()
                ? t("menu.list.no_matches","No matches")
                : selected?t("menu.list.nothing_selected","Nothing selected"):t("menu.list.all_selected","All selected");
    }
    /** Whether the menu's rows hold taller letters than usual, see {@link ChaosUi#tall}. */
    private boolean tall() {return ChaosUi.tall(msg());}
    private int rowHeight() {return tall()?ChaosUi.TALL_LINE:ROW_HEIGHT;}
    /** Rows a list's heading takes above its entries. */
    private int listHeading() {return tall()?17:13;}
    private int visibleRows() {return Math.max(3,(cardTop()-2-listTop()-listHeading()-3)/rowHeight());}
    private int listTop() {return tall()?88:73;}
    private int cardTop() {return tall()?height-18-50:height-11-44;}
    private int listLeft(boolean selected) {return selected?width/2+2:4;}
    private int listWidth() {return width/2-6;}
    /** First visible row that keeps focus onscreen; pure, so drawing never changes menu state. */
    private int first(boolean selected,int focus,int count) {
        int visible=visibleRows(),start=selected?selectedFirst:availableFirst;
        if(focus<start)start=focus;
        if(focus>=start+visible)start=focus-visible+1;
        return Math.clamp(start,0,Math.max(0,count-visible));
    }
    private void follow(boolean selected,int focus,int count) {
        int start=first(selected,focus,count);
        if(selected)selectedFirst=start;else availableFirst=start;
    }
    private void handle(InputHandler input) {
        if(input==null)return;
        handle(input,MenuInput.pointer(input,width,height));
    }
    void handle(InputHandler input,MenuInput.Pointer pointer) {
        age++;
        pointer=mouseGesture(pointer,input.isMouseButtonDown(0));
        controllerHints=MenuInput.controller(input);confirm=MenuInput.confirmLabel(input);back=MenuInput.backLabel(input);
        directions=MenuInput.directionLabel(input);sideways=MenuInput.horizontalLabel(input);
        if(configure && searchEditing) {
            editSearch(input,pointer);
            return;
        }
        if(MenuInput.back(input) || pointer.rightPressed()) {
            mouseDown=null;
            if(configure) {configure=false;row=title?2:1;clearMessage();}
            else if(title) {setMessage(ChaosUi.Message.of("menu.notice.title_back","Choose Play normally or Return to hub."));}
            else setMessage(ChaosUi.Message.of("menu.notice.pause_back","Choose Resume play to apply settings."));
            cue(false);return;
        }
        long before=cursor();
        if(configure) {
            int horizontal=(MenuInput.right(input)?1:0)-(MenuInput.left(input)?1:0);
            int vertical=(MenuInput.down(input)?1:0)-(MenuInput.up(input)?1:0);
            if(panel==0) {
                if(vertical!=0)row=Math.floorMod(row+vertical,CONTROLS);
                if(horizontal!=0) adjust(horizontal);
                navigated(before);
                if(MenuInput.accept(input)) activateControl(row);
            } else {
                boolean selected=panel==2;List<ChaosCatalog.Effect> entries=list(selected);
                int focus=selected?selectedRow:availableRow;
                if(!entries.isEmpty()) focus=Math.floorMod(Math.min(focus,entries.size()-1)+vertical,entries.size());
                if(selected)selectedRow=focus;else availableRow=focus;
                follow(selected,focus,entries.size());
                // Settings, Available and Selected form one Left/Right cycle.
                if(horizontal!=0)panel=Math.floorMod(panel+horizontal,3);
                navigated(before);
                if(horizontal==0 && MenuInput.accept(input) && !entries.isEmpty()) move(entries.get(Math.min(focus,entries.size()-1)),!selected);
            }
            pointerConfigure(pointer);
            if(searchEditing)input.captureKeyboardText();
            return;
        }
        List<String> rows=homeRows();
        if(MenuInput.down(input))row=Math.floorMod(row+1,rows.size());
        if(MenuInput.up(input))row=Math.floorMod(row-1,rows.size());
        navigated(before);
        if(MenuInput.accept(input)) {mouseDown=null;activateHome();return;}
        if(pointer.leftPressed()) {
            int w=homeWidth(null,rows);
            for(int i=0;i<rows.size();i++) if(pointer.over((width-w)/2,homeTop()+i*HOME_ROW,w,HOME_ROW-2)) {
                row=i;activateHome();return;
            }
        }
    }
    private void editSearch(InputHandler input,MenuInput.Pointer pointer) {
        // Request the host keyboard. Space, Backspace and game bindings stay text.
        input.captureKeyboardText();
        if(MenuInput.textBack(input)) {searchEditing=false;cue(false);return;}
        String typed=MenuInput.consumeText(input);
        for(int i=0;i<typed.length() && search.length()<24;) {
            int cp=typed.codePointAt(i);
            i+=Character.charCount(cp);
            if(search.length()+Character.charCount(cp)>24)break;
            if(!Character.isISOControl(cp))search+=Character.toString(cp);
        }
        // Android can send an entire editing key press and release in one poll.
        // Read the edges as well as the held-key repeat, once per deletion.
        int deletes=0;
        for(var event:input.capturePhysicalInput().events()) {
            if(event.kind()!=PhysicalInputEvent.Kind.KEY || !event.pressed())continue;
            if(event.code()==BACKSPACE)deletes++;
            if(event.code()==ENTER || event.code()==KEYPAD_ENTER)searchEditing=false;
        }
        if(MenuInput.textKeyRepeated(input,BACKSPACE))deletes=Math.max(deletes,1);
        while(deletes-- > 0 && !search.isEmpty())search=search.substring(0,search.offsetByCodePoints(search.length(),-1));
        // A dismissing tap does not also move an effect or close Configure.
        if(MenuInput.textAccept(input) || pointer.leftPressed() || pointer.rightPressed())searchEditing=false;
        availableRow=selectedRow=availableFirst=selectedFirst=0;
    }
    private void move(ChaosCatalog.Effect effect,boolean include) {
        draft=draft.select(effect.id(),include,catalogue);
        message=ChaosUi.Message.empty();
        messageEffectId=effect.id();
        messageEffectAdded=include;
        messageAt=age;
        for(int p=1;p<=2;p++) {
            boolean selected=p==2;int count=list(selected).size();int focus=Math.clamp(selected?selectedRow:availableRow,0,Math.max(0,count-1));
            if(selected)selectedRow=focus;else availableRow=focus;
            follow(selected,focus,count);
        }
    }
    private void activateControl(int control) {
        mouseDown=null;
        if(control==SEARCH) {searchEditing=true;clearMessage();}
        else if(control==ADD || control==REMOVE) {
            boolean add=control==ADD;var next=new LinkedHashSet<>(draft.selected());
            var shown=filtered()?list(!add).stream().map(ChaosCatalog.Effect::id).toList():catalogue.effects().stream().map(ChaosCatalog.Effect::id).toList();
            if(add)next.addAll(shown);else shown.forEach(next::remove);
            draft=draft.selection(next);
            int n=shown.size();
            setMessage(add?ChaosUi.Message.of("menu.notice.added_count",Map.of("count",n),"Added "+n+(n==1?" effect":" effects"))
                    :ChaosUi.Message.of("menu.notice.removed_count",Map.of("count",n),"Removed "+n+(n==1?" effect":" effects")));
            messageAt=age;
            availableRow=selectedRow=availableFirst=selectedFirst=0;
        }
        else if(control==DONE) {configure=false;row=title?2:1;clearMessage();}
    }
    private void adjust(int horizontal) {
        if(row==INTERVAL)draft=draft.interval(ChaosSettings.stepInterval(draft.intervalSeconds(),horizontal));
        else if(row==DURATION)draft=draft.multiplier(Math.clamp(draft.durationQuarters()+horizontal,1,12));
        else if(row==MAX_ACTIVE)draft=draft.maxActive(Math.clamp(draft.maxActive()+horizontal,ChaosSettings.MIN_ACTIVE,ChaosSettings.MAX_ACTIVE));
        else if(row==FILTER) {filter=Math.floorMod(filter+horizontal,4);availableRow=selectedRow=availableFirst=selectedFirst=0;}
        else panel=horizontal>0?1:2;
    }
    // Touch already supplies release taps and wheel notches. Defer a held mouse
    // press so dragging a list never also moves an effect (or starts a game).
    private MenuInput.Pointer mouseGesture(MenuInput.Pointer pointer,boolean down) {
        if(pointer.leftPressed() && down) {
            mouseDown=pointer;
            dragY=pointer.y();
            dragged=false;
        }
        if(mouseDown==null)return pointer;
        var start=mouseDown;
        if(!down || !pointer.inside())mouseDown=null;
        if(!pointer.inside())return MenuInput.Pointer.none();
        if(Math.abs(pointer.y()-start.y())>6 || Math.abs(pointer.x()-start.x())>6)dragged=true;
        if(!dragged)return down?MenuInput.Pointer.none():start;
        int steps=(pointer.y()-dragY)/rowHeight();
        dragY+=steps*rowHeight();
        return new MenuInput.Pointer(start.x(),start.y(),true,false,false,steps);
    }
    private void pointerConfigure(MenuInput.Pointer pointer) {
        if(!pointer.leftPressed() && pointer.wheel()==0)return;
        if(pointer.leftPressed()) {
            for(int control=0;control<CONTROLS;control++) {
                int x=controlX(control),w=controlWidth(control);
                if(!pointer.over(x,controlY(control)-(tall()?4:2),w,rowHeight()))continue;
                long before=cursor();
                panel=0;row=control;
                if(adjustable(control))adjust(pointer.x()<x+w/2?-1:1);
                else activateControl(control);
                navigated(before);
                return;
            }
        }
        for(int p=1;p<=2;p++) {
            boolean selected=p==2;
            if(!pointer.over(listLeft(selected),listTop(),listWidth(),listHeading()+visibleRows()*rowHeight()))continue;
            var entries=list(selected);
            int focus=selected?selectedRow:availableRow;
            int start=first(selected,focus,entries.size());
            int slot=Math.floorDiv(pointer.y()-listTop()-listHeading(),rowHeight());
            if(pointer.wheel()!=0) {
                int next=Math.clamp((long)start-pointer.wheel(),0,Math.max(0,entries.size()-visibleRows()));
                focus+=next-start;
                if(selected)selectedFirst=next;else availableFirst=next;
            } else {
                if(slot<0 || start+slot>=entries.size())return;
                focus=start+slot;
            }
            panel=p;
            if(selected)selectedRow=focus;else availableRow=focus;
            if(pointer.wheel()==0)move(entries.get(focus),!selected);
            return;
        }
    }
    private boolean save() {
        if(!preferences.save(draft)) {setMessage(preferences.errorMessage());messageAt=age;cue(true);return false;}
        controller.requestSettings(draft);return true;
    }
    private void activateHome() {
        if(row==1 && !title || row==2 && title) {configure=true;searchEditing=false;panel=0;row=0;clearMessage();return;}
        if(title) {
            if(row==0 || row==1) {draft=draft.enabled(row==0);if(save()){open=false;launch=true;cue(false);}}
            else if(row==3) {if(preferences.reset()){draft=preferences.saved();controller.requestSettings(draft);setMessage(ChaosUi.Message.of("menu.notice.defaults_restored","Defaults restored and saved."));}else setMessage(preferences.errorMessage());}
            else if(row==4 && save()) {command=Command.RETURN_TO_HUB;waiting=true;}
        } else {
            if(row==0 && save()) {command=Command.RESUME;waiting=true;}
            else if(row==2) {draft=draft.enabled(!draft.enabled());if(save())setMessage(draft.enabled()?ChaosUi.Message.of("menu.notice.enabled","Chaos enabled. Resume to play."):ChaosUi.Message.of("menu.notice.paused","Chaos paused. Active effects cleared."));}
            else if(row==3) {controller.requestClear();setMessage(ChaosUi.Message.of("menu.notice.cleared","Active effects cleared."));}
            else if(row==4 && save()) {command=Command.FULL_RESTART;waiting=true;}
            else if(row==5 && save()) {command=Command.RETURN_TO_HUB;waiting=true;}
        }
    }
    // --- Drawing: reads menu/draft/schedule state only. ---
    private int homeWidth(PixelCanvas canvas,List<String> rows) {
        int w=Math.min(width-48,232);
        if(!ChaosUi.allCompactSafe(rows)) for(String label:rows)w=Math.max(w,ChaosUi.lineWidth(canvas,label)+26);
        return Math.min(width-16,w);
    }
    private int homeTop() {return title?tall()?60:56:tall()?74:66;}
    private String quarters() {
        int q=draft.durationQuarters();String whole=Integer.toString(q/4);
        return (q%4==0?whole:whole+"."+switch(q%4){case 1->"25";case 2->"5";default->"75";})+"X";
    }
    public void draw(PixelCanvas canvas) {
        width=canvas.width();height=canvas.height();if(!open)return;
        canvas.fill(0,0,width,height,0xC8040914);
        UiPrimitives.gradient(canvas,0,0,width,configure?20:38,0xF0183A78,0xF0081A3C);
        if(configure) drawConfigure(canvas); else drawHome(canvas);
        canvas.fill(0,configure?20:38,width,1,ChaosUi.GOLD);
        // Configuration feedback replaces the hint line briefly; home messages stay above the hints.
        String activeMessage=currentMessage();
        boolean recent=!activeMessage.isEmpty() && age-messageAt<150;
        String footerText=hint();
        if(configure) {
            String line=recent?activeMessage:footerText;
            ChaosUi.centred(canvas,ChaosUi.fit(canvas,line,width-8,1),width/2,footerY(line),1,recent?ChaosUi.WARN:ChaosUi.DIM);
        } else {
            int footerY=footerY(footerText);
            if(!activeMessage.isEmpty())ChaosUi.centred(canvas,ChaosUi.fit(canvas,activeMessage,width-8,1),width/2,
                    footerY-(tall()?ChaosUi.TALL_LINE:ChaosUi.compactSafe(activeMessage)?9:11),1,ChaosUi.WARN);
            ChaosUi.centred(canvas,ChaosUi.fit(canvas,footerText,width-8,1),width/2,footerY,1,ChaosUi.DIM);
        }
    }
    /** Lowest row where {@code line} and the parts below its capitals stay on the screen. */
    private int footerY(String line) {return height-(ChaosUi.compactSafe(line)?9:ChaosUi.tall(line)?14:11);}
    private String hint() {
        if(waiting) return t("menu.hint.wait","Please wait...");
        // Short enough for a 320-pixel viewport; labels follow the active keyboard or controller.
        String dir=controllerHints?"D-Pad":directions;
        if(!configure) return t("menu.hint.home",Map.of("dir",dir,"confirm",confirm),dir+" choose  "+confirm+" select");
        if(searchEditing) return t("menu.hint.search","Type to search  Backspace delete  Enter done");
        if(panel==0) return row<=MAX_ACTIVE || row==FILTER
                ? t("menu.hint.config_adjust",Map.of("dir",dir,"sideways",sideways,"back",back),dir+" choose  "+sideways+" change  "+back+" done")
                : t("menu.hint.config_select",Map.of("confirm",confirm,"sideways",sideways,"back",back),confirm+" select  "+sideways+" lists  "+back+" done");
        return panel==1
                ? t("menu.hint.list_add",Map.of("confirm",confirm,"sideways",sideways,"back",back),confirm+" add  "+sideways+" lists  "+back+" done")
                : t("menu.hint.list_remove",Map.of("confirm",confirm,"sideways",sideways,"back",back),confirm+" remove  "+sideways+" lists  "+back+" done");
    }
    private void drawHome(PixelCanvas canvas) {
        String titleText=t("menu.title","CHAOS MODE");
        boolean tall=tall();
        ChaosUi.centred(canvas,titleText,width/2,tall?16:9,ChaosUi.width(canvas,titleText,3)<=width-16?3:2,ChaosUi.GOLD);
        var schedule=controller.schedule();
        String status;
        if(title) status=t("menu.status.title",Map.of("count",catalogue.effects().size()),
                "Sonic 3 & Knuckles  -  "+catalogue.effects().size()+" ways to ruin your day");
        else if(!schedule.settings().enabled()) status=t("menu.status.paused_off","Paused  -  Chaos is off");
        else status=t("menu.status.paused_next",Map.of("time",ChaosUi.seconds(schedule.countdown())),
                "Paused  -  next effect in "+ChaosUi.seconds(schedule.countdown()));
        ChaosUi.centred(canvas,ChaosUi.fit(canvas,status,width-8,1),width/2,43,1,ChaosUi.CYAN);
        if(!title && schedule.settings().enabled() && !schedule.active().isEmpty()) {
            var list=new StringBuilder();
            for(var value:schedule.active()) {
                if(!list.isEmpty())list.append(", ");
                list.append(catalogue.effect(value.effect()).name(msg()));
                if(value.expires()>0)list.append(' ').append(ChaosUi.seconds(Math.max(0,value.expires()-schedule.clock())));
            }
            String nowLine=t("menu.status.now",Map.of("effects",list.toString()),"Now: "+list);
            ChaosUi.centred(canvas,ChaosUi.fit(canvas,nowLine,width-16,1),width/2,tall?58:53,1,ChaosUi.TEXT);
        }
        var rows=homeRows();int top=homeTop();
        boolean rowsCanvas=!ChaosUi.allCompactSafe(rows);
        int w=homeWidth(canvas,rows);
        int left=(width-w)/2;
        ChaosUi.panel(canvas,left-4,top-4,w+8,rows.size()*HOME_ROW+6,ChaosUi.NAVY,ChaosUi.EDGE);
        for(int i=0;i<rows.size();i++) {
            int y=top+i*HOME_ROW;boolean focus=i==row;
            if(focus) {
                UiPrimitives.gradient(canvas,left,y,w,HOME_ROW-2,0xF03C6CDA,0xF01A3890);
                UiPrimitives.frame(canvas,left,y,w,HOME_ROW-2,ChaosUi.alpha(ChaosUi.GOLD,140+(int)(115*ChaosUi.pulse(age,48))));
                ChaosUi.text(canvas,">",left+6,y+3,1,ChaosUi.GOLD);
            }
            String fittedRow=ChaosUi.fitLine(canvas,rows.get(i),w-22,1,rowsCanvas);
            ChaosUi.textLine(canvas,fittedRow,left+18,y+3,1,focus?ChaosUi.WHITE:ChaosUi.DIM,rowsCanvas);
        }
        int helpTop=top+rows.size()*HOME_ROW+(tall?9:6);
        String helpText=homeHelp(row);
        boolean helpCanvas=!ChaosUi.compactSafe(helpText);
        int helpPitch=tall?ChaosUi.TALL_LINE:helpCanvas?11:10;
        // The pause page has room for one tall line above a message.
        int maxHelpLines=helpTop+3*helpPitch+22<height-14?3:tall && !title && !currentMessage().isEmpty()?1:2;
        var help=ChaosUi.wrap(canvas,helpText,width-24,maxHelpLines,ChaosUi.lang(msg()));
        for(int i=0;i<help.size();i++)ChaosUi.centredLine(canvas,help.get(i),width/2,helpTop+i*helpPitch,1,ChaosUi.TEXT,helpCanvas);
        String summary=t("menu.summary",Map.of("interval",draft.intervalSeconds(),"duration",quarters(),
                "max",draft.maxActive(),"count",draft.selected().size()),
                "Every "+draft.intervalSeconds()+"s / "+quarters()+" duration / "+draft.maxActive()+" at once / "+draft.selected().size()+(draft.selected().size()==1?" effect":" effects"));
        int summaryY=helpTop+(tall?help.size()*helpPitch:Math.max(22,help.size()*helpPitch+3));
        // In tall letters a message takes the summary's place on the pause page.
        if(summaryY<height-(!tall?20:currentMessage().isEmpty()?28:43))ChaosUi.centred(canvas,ChaosUi.fit(canvas,summary,width-16,1),width/2,summaryY,1,ChaosUi.GOLD);
    }
    private boolean adjustable(int control) {return control<=MAX_ACTIVE || control==FILTER;}
    // Keep both arrows visible even when a translated label needs fitting.
    private int controlX(int control) {
        return switch(control) {
            case INTERVAL,MAX_ACTIVE,SEARCH,ADD -> 7;
            case REMOVE -> width*2/5;
            case DONE -> width*4/5;
            default -> width/2+1;
        };
    }
    private int controlWidth(int control) {
        int end=switch(control) {
            case INTERVAL,MAX_ACTIVE,SEARCH -> width/2-1;
            case ADD -> controlX(REMOVE)-2;
            case REMOVE -> controlX(DONE)-2;
            default -> width-7;
        };
        return end-controlX(control);
    }
    private int controlY(int control) {return (tall()?28:26)+rowHeight()*switch(control) {case INTERVAL,DURATION->0;case MAX_ACTIVE->1;case SEARCH,FILTER->2;default->3;};}
    private String controlLabel(int control) {
        String filterName=filter==0?t("category.all","ALL"):ChaosCatalog.categoryLabel(ChaosCatalog.Category.values()[filter-1],msg());
        String iv=draft.intervalSeconds()+"S";
        String q=quarters();
        String ma=Integer.toString(draft.maxActive());
        return switch(control) {
            case INTERVAL -> t("menu.ctrl.interval",Map.of("value",iv),"INTERVAL "+iv);
            case DURATION -> t("menu.ctrl.duration",Map.of("value",q),"DURATION "+q);
            case MAX_ACTIVE -> t("menu.ctrl.max_active",Map.of("value",ma),"MAX ACTIVE "+ma);
            case FILTER -> t("menu.ctrl.filter",Map.of("value",filterName),"FILTER "+filterName);
            case SEARCH -> t("menu.ctrl.search",Map.of("query",(search.isEmpty() && !searchEditing?"-":ChaosUi.fit(search,72,1))+(searchEditing && ChaosUi.pulse(age,30)>0.5?"_":"")),
                    "SEARCH: "+(search.isEmpty() && !searchEditing?"-":ChaosUi.fit(search,72,1))+(searchEditing && ChaosUi.pulse(age,30)>0.5?"_":""));
            case ADD -> filtered()?t("menu.ctrl.add_shown","ADD SHOWN"):t("menu.ctrl.add_all","ADD ALL");
            case REMOVE -> filtered()?t("menu.ctrl.remove_shown","REMOVE SHOWN"):t("menu.ctrl.remove_all","REMOVE ALL");
            default -> t("menu.ctrl.done","DONE");
        };
    }
    private String controlHelp(int control) {
        return switch(control) {
            case INTERVAL -> t("menu.ctrl_help.interval",Map.of("seconds",draft.intervalSeconds()),
                    "Time between effects: a new one every "+draft.intervalSeconds()+(draft.intervalSeconds()==1?" second":" seconds")+" (1-120).");
            case DURATION -> t("menu.ctrl_help.duration",Map.of("duration",quarters()),
                    "Effect length: "+quarters()+" each effect's normal duration (0.25-3X).");
            case MAX_ACTIVE -> t("menu.ctrl_help.max_active",Map.of("max",draft.maxActive()),
                    "Up to "+draft.maxActive()+(draft.maxActive()==1?" effect":" effects")+" at once (1-5). Only one non-visual effect runs at a time.");
            case FILTER -> t("menu.ctrl_help.filter","Show only one kind of effect in both lists.");
            case SEARCH -> searchEditing?t("menu.ctrl_help.search_typing","Type part of an effect name.")
                    :t("menu.ctrl_help.search_idle",Map.of("confirm",confirm),"Press "+confirm+" and type part of an effect name.");
            case ADD -> filtered()?t("menu.ctrl_help.add_shown","Select every effect currently shown in Available.")
                    :t("menu.ctrl_help.add_all","Select every effect in the catalogue.");
            case REMOVE -> filtered()?t("menu.ctrl_help.remove_shown","Deselect every effect currently shown in Selected.")
                    :t("menu.ctrl_help.remove_all","Empty the pool. Chaos waits until something is selected.");
            default -> t("menu.ctrl_help.done","Back to the Chaos menu. Settings save when you start or resume.");
        };
    }
    private void drawConfigure(PixelCanvas canvas) {
        boolean tall=tall();int rowH=rowHeight();
        String titleText=t("menu.configure.title","CONFIGURE CHAOS");
        String count=t("menu.configure.count_on",Map.of("selected",draft.selected().size(),"total",catalogue.effects().size()),
                draft.selected().size()+"/"+catalogue.effects().size()+" ON");
        boolean large=ChaosUi.width(canvas,titleText,2)<=width-24-ChaosUi.width(canvas,count,1);
        ChaosUi.text(canvas,titleText,8,!large || tall?7:ChaosUi.compactSafe(titleText)?3:ChaosUi.square(titleText)?4:6,large?2:1,ChaosUi.GOLD);
        ChaosUi.right(canvas,count,width-6,7,1,ChaosUi.WHITE);
        ChaosUi.panel(canvas,4,22,width-8,tall?64:47,ChaosUi.NAVY,ChaosUi.EDGE);
        for(int control=0;control<CONTROLS;control++) {
            boolean focus=panel==0 && row==control;int x=controlX(control),y=controlY(control);
            int w=controlWidth(control),top=y-(tall?4:2);
            boolean arrows=adjustable(control);
            String fitted=ChaosUi.fit(canvas,controlLabel(control),w-(arrows?26:8),1);
            if(focus) {
                UiPrimitives.gradient(canvas,x,top,w,rowH,0xF03C6CDA,0xF01A3890);
                UiPrimitives.frame(canvas,x,top,w,rowH,ChaosUi.alpha(ChaosUi.GOLD,140+(int)(115*ChaosUi.pulse(age,48))));
            } else canvas.fill(x,top,w,rowH-1,ChaosUi.NAVY_DEEP);
            if(arrows) {
                ChaosUi.text(canvas,"<",x+4,y,1,ChaosUi.CYAN);
                ChaosUi.right(canvas,">",x+w-4,y,1,ChaosUi.CYAN);
            }
            ChaosUi.centred(canvas,fitted,x+w/2,y,1,focus?ChaosUi.WHITE:ChaosUi.TEXT);
        }
        drawList(canvas,false);drawList(canvas,true);
        // Heading, then two lines; tall letters leave no row between them for the kind and the severity.
        int top=cardTop(),nameY=top+(tall?6:5),bodyY=top+(tall?21:25),bodyPitch=tall?ChaosUi.TALL_LINE:10;
        ChaosUi.panel(canvas,4,top,width-8,tall?50:44,ChaosUi.NAVY_DEEP,ChaosUi.alpha(ChaosUi.GOLD,200));
        if(panel==0) {
            ChaosUi.text(canvas,ChaosUi.fit(canvas,controlLabel(row),width-20,1),10,nameY,1,ChaosUi.GOLD);
            String helpCopy=controlHelp(row);
            boolean useCanvas=!ChaosUi.compactSafe(helpCopy);
            var lines=ChaosUi.wrap(canvas,helpCopy,width-20,2,ChaosUi.lang(msg()));
            for(int i=0;i<lines.size();i++)ChaosUi.textLine(canvas,lines.get(i),10,(tall?bodyY:top+17)+i*bodyPitch,1,ChaosUi.TEXT,useCanvas);
            return;
        }
        boolean selectedPane=panel==2;
        var entries=list(selectedPane);int focus=selectedPane?selectedRow:availableRow;
        if(entries.isEmpty()) {
            String note;
            if(list(!selectedPane).isEmpty()) note=t("menu.empty_detail.no_matches","No effects match this search or filter.");
            else if(selectedPane) note=filtered()?t("menu.empty_detail.nothing_selected_view","Nothing selected in this view.")
                    :t("menu.empty_detail.nothing_selected","Nothing selected.");
            else note=filtered()?t("menu.empty_detail.all_selected_view","All selected in this view.")
                    :t("menu.empty_detail.all_selected","All selected.");
            ChaosUi.text(canvas,ChaosUi.fit(canvas,note,width-20,1),10,nameY,1,ChaosUi.DIM);
            return;
        }
        var effect=entries.get(Math.min(focus,entries.size()-1));
        String duration=effect.instant()?t("menu.detail.instant","INSTANT"):ChaosUi.seconds(effect.duration(draft.durationQuarters()));
        String catLabel=ChaosCatalog.categoryLabel(effect.category(),msg());
        String sevLabel="/ "+ChaosCatalog.severityLabel(effect.severity(),msg());
        int sevX=ChaosUi.width(canvas,catLabel+" ",1),x=tall?width-20-ChaosUi.width(canvas,duration,1)-sevX-ChaosUi.width(canvas,sevLabel,1):10;
        ChaosUi.text(canvas,ChaosUi.fit(canvas,effect.name(msg()),tall?x-18:width-80,1),10,nameY,1,ChaosUi.GOLD);
        ChaosUi.right(canvas,duration,width-10,nameY,1,ChaosUi.WHITE);
        ChaosUi.text(canvas,catLabel,x,tall?nameY:top+15,1,ChaosUi.category(effect.category()));
        ChaosUi.text(canvas,sevLabel,x+sevX,tall?nameY:top+15,1,ChaosUi.severity(effect.severity()));
        String qualification=controller.qualification(effect);
        String descCopy=effect.description(msg());
        boolean descCanvas=!ChaosUi.compactSafe(descCopy);
        var lines=ChaosUi.wrap(canvas,descCopy,width-20,qualification.isEmpty()?2:1,ChaosUi.lang(msg()));
        for(int i=0;i<lines.size();i++)ChaosUi.textLine(canvas,lines.get(i),10,bodyY+i*bodyPitch,1,ChaosUi.TEXT,descCanvas);
        if(!qualification.isEmpty())ChaosUi.text(canvas,ChaosUi.fit(canvas,
                t("menu.detail.unavailable_here",Map.of("reason",qualification),"Unavailable here: "+qualification),width-20,1),10,bodyY+bodyPitch,1,ChaosUi.WARN);
    }
    private void drawList(PixelCanvas canvas,boolean selected) {
        int left=listLeft(selected),w=listWidth(),top=listTop(),visible=visibleRows();var entries=list(selected);
        boolean active=panel==(selected?2:1);int focus=selected?selectedRow:availableRow;
        int start=first(selected,Math.min(focus,Math.max(0,entries.size()-1)),entries.size());
        boolean tall=tall();int rowH=rowHeight(),heading=listHeading(),headingY=top+(tall?5:3);
        ChaosUi.panel(canvas,left,top,w,heading+visible*rowH+3,ChaosUi.NAVY,active?ChaosUi.GOLD:ChaosUi.EDGE);
        ChaosUi.text(canvas,selected?t("menu.list.selected","SELECTED"):t("menu.list.available","AVAILABLE"),left+5,headingY,1,active?ChaosUi.GOLD:ChaosUi.CYAN);
        String counter=entries.isEmpty()?"0":(Math.min(focus,entries.size()-1)+1)+"/"+entries.size();
        ChaosUi.right(canvas,counter,left+w-6,headingY,1,ChaosUi.DIM);
        if(entries.isEmpty()) ChaosUi.text(canvas,ChaosUi.fit(canvas,emptyLabel(selected),w-14,1),left+8,top+heading+3,1,ChaosUi.DIM);
        for(int i=start;i<Math.min(entries.size(),start+visible);i++) {
            int y=top+heading+(i-start)*rowH;boolean current=i==Math.min(focus,entries.size()-1);
            var effect=entries.get(i);
            if(current && active) UiPrimitives.gradient(canvas,left+2,y,w-7,rowH,0xF03C6CDA,0xF01A3890);
            else if(current) UiPrimitives.frame(canvas,left+2,y,w-7,rowH,0x804F7FC8);
            canvas.fill(left+5,y+(tall?5:3),3,5,ChaosUi.severity(effect.severity()));
            ChaosUi.text(canvas,ChaosUi.fit(canvas,effect.name(msg()),w-21,1),left+11,y+(tall?4:2),1,
                    current && active?ChaosUi.WHITE:controller.qualification(effect).isEmpty()?ChaosUi.TEXT:ChaosUi.DIM);
        }
        if(entries.size()>visible) {
            int track=visible*rowH,thumb=Math.max(6,track*visible/entries.size());
            int y=top+heading+(track-thumb)*start/Math.max(1,entries.size()-visible);
            canvas.fill(left+w-4,top+heading,2,track,0x40FFFFFF);canvas.fill(left+w-4,y,2,thumb,0xC0FFFFFF);
        }
    }
}
