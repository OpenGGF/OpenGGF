package chaos;

import com.openggf.InputBindingFactory;
import com.openggf.audio.GameSound;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.*;
import com.openggf.game.*;
import com.openggf.mods.ModStorage;
import com.openggf.mods.mutators.*;
import com.openggf.mods.state.SnapshotRandom;
import java.util.*;
import static org.lwjgl.glfw.GLFW.*;

/** Exercises controller callbacks against a strict detached lease port, never a substitute world. */
public final class ChaosControllerChecks {
    private static void check(boolean value,String message) {if(!value)throw new AssertionError(message);}
    private static final class Memory implements ModStorage {
        final Map<String,String> files=new HashMap<>();boolean writable=true;
        @Override public Optional<String> read(String name) {return Optional.ofNullable(files.get(name));}
        @Override public boolean write(String name,String text) {if(!writable)return false;files.put(name,text);return true;}
        @Override public Optional<byte[]> readBytes(String name) {return Optional.empty();}
        @Override public boolean writeBytes(String name,byte[] value) {return false;}
        @Override public boolean delete(String name) {return files.remove(name)!=null;}
        @Override public List<String> list() {return List.copyOf(files.keySet());}
    }
    private static final class Port implements TemporaryMutators {
        final Map<String,MutatorDefinition> definitions=new HashMap<>();
        final Map<Long,ActiveActivation> leases=new LinkedHashMap<>();
        final Map<Long,ActivationOutcome> results=new LinkedHashMap<>();
        Optional<com.openggf.mods.scene.SceneRomArt> art=Optional.empty();
        int activations,replacements,cancellations,cues,reward;
        Port(ChaosCatalog catalogue) {ChaosDefinitions.create(catalogue).forEach(d->definitions.put(d.localId(),d));}
        private void validate(String id,Map<String,Object> values) {
            var definition=definitions.get(id);check(definition!=null,"Unknown registered family");
            check(values.keySet().equals(definition.defaults().keySet()),"Unknown or missing public option for "+id);
            values.forEach((key,value)->definition.option(key).validate(value));
            var policies=definition.factory().prepare(new MutatorOptions(values));
            check(policies.stream().map(MutatorPolicy::capability).collect(java.util.stream.Collectors.toSet()).equals(definition.capabilities()),"Variable capability set");
        }
        @Override public ActivationResult activate(String id,Map<String,Object> values,long duration) {
            validate(id,values);long number=++activations;
            leases.put(number,new ActiveActivation(number,id,values,0,duration,duration==0,""));
            return new ActivationResult(true,number,"");
        }
        @Override public ActivationResult replace(long id,Map<String,Object> values) {
            var previous=leases.get(id);if(previous==null)return new ActivationResult(false,id,"expired");
            validate(previous.localDefinitionId(),values);replacements++;
            leases.put(id,new ActiveActivation(id,previous.localDefinitionId(),values,previous.agePresentations(),previous.remainingPresentations(),previous.oneShot(),previous.status()));
            return new ActivationResult(true,id,"");
        }
        @Override public boolean cancel(long id) {cancellations++;return leases.remove(id)!=null;}
        @Override public List<ActiveActivation> active() {return List.copyOf(leases.values());}
        @Override public List<ActivationOutcome> outcomes() {return List.copyOf(results.values());}
        @Override public List<Availability> available() {return definitions.keySet().stream().map(id->new Availability(id,true,"")).toList();}
        @Override public void playSfx(GameSound sound) {cues++;}
        @Override public Optional<com.openggf.mods.scene.SceneRomArt> nativeArt() {return art;}
        @Override public ActivationResult complete(long id,boolean won) {
            var lease=leases.get(id);if(lease==null)return new ActivationResult(false,id,"inactive");
            int amount=definitions.get(lease.localDefinitionId()).factory().prepare(new MutatorOptions(lease.options())).stream()
                    .filter(RingEconomyPolicy.class::isInstance).map(RingEconomyPolicy.class::cast)
                    .filter(p->p.kind()==RingEconomyPolicy.Kind.COMPLETION_REWARD).mapToInt(RingEconomyPolicy::amount).sum();
            leases.remove(id);if(won)reward+=amount;return new ActivationResult(true,id,"completion submitted");
        }
    }
    /** Controller-only fixture. Native ROM decoding has a separate real-ROM check. */
    private static com.openggf.mods.scene.SceneRomArt fixtureArt() {
        int[] pixels=new int[64];Arrays.fill(pixels,0xFFFFCC00);
        var image=new com.openggf.mods.scene.SceneImage(8,8,pixels);
        var sprites=new com.openggf.mods.scene.SceneSpriteSet() {
            @Override public int frameCount() {return 256;}
            @Override public com.openggf.mods.scene.SceneSprite frame(int frame) {return com.openggf.mods.scene.SceneSprite.of(image);}
            @Override public int[] animationFrames(int id) {return new int[]{1};}
            @Override public int animationDelay(int id) {return 8;}
        };
        return (com.openggf.mods.scene.SceneRomArt)java.lang.reflect.Proxy.newProxyInstance(
                com.openggf.mods.scene.SceneRomArt.class.getClassLoader(),new Class<?>[]{com.openggf.mods.scene.SceneRomArt.class},(proxy,method,args)->switch(method.getName()) {
                    case "gameId" -> "s3k";
                    case "romSha1" -> "cfbf98c36c776677290a872547ac47c53d2761d6";
                    case "palette" -> new int[(Integer)args[1]];
                    case "sprites","character" -> sprites;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }
    private static GameplayObservation observe(long presentation,long ticks,GameplayObservation.Phase phase,int speed,LogicalInputSnapshot input) {
        var leader=new GameplayObservation.Player("sonic",512,512,speed,0,speed,50,false,false,false,false,false,false,"");
        return new GameplayObservation(1,1,presentation,ticks,phase,0,0,320,224,Optional.of(leader),List.of(leader),input,LevelLoadCause.FULL_LEVEL_ASSEMBLY);
    }
    private static GameplayObservation observe(long presentation,long ticks,GameplayObservation.Phase phase) {
        return observe(presentation,ticks,phase,0,LogicalInputSnapshot.neutral());
    }
    private static ChaosController controller(ChaosCatalog catalogue,String effect) {return controller(catalogue,effect,null);}
    private static ChaosController controller(ChaosCatalog catalogue,String effect,com.openggf.mods.ModMessages messages) {
        var preferences=new ChaosPreferences(new Memory(),catalogue,messages);
        check(preferences.save(new ChaosSettings(5,4,2,Set.of(effect),true,17)),"Cannot publish fixture settings");
        return new ChaosController(catalogue,preferences,messages);
    }
    public static void factoriesAdmitEveryEffectAndPreserveFixedCapabilities() {
        var catalogue=new ChaosCatalog();var port=new Port(catalogue);
        check(port.definitions.size()==27,"Definition grouping changed");
        for(var effect:catalogue.effects())for(int seed=1;seed<=8;seed++) {
            var values=ChaosDefinitions.options(effect,catalogue.sample(effect,new SnapshotRandom(seed)),effect.duration(seed%12+1));
            port.validate(effect.family(),values);
            var policies=port.definitions.get(effect.family()).factory().prepare(new MutatorOptions(values));
            if(effect.number()==20)check(policies.equals(List.of(new MutatorPolicy.Ringfall(100,0,true))),"Full spill changed to ordinary native scatter");
            if(effect.sidegame())check(policies.stream().anyMatch(GameplayHoldPolicy.class::isInstance),"Sidegame omitted bounded host hold");
            if(effect.number()==19 || effect.number()==90)check(policies.getFirst() instanceof InputControlPolicy,"Fresh-jump rules escaped input ownership");
            if(effect.number()==100) {
                check(effect.duration(4)==0,"Ring roulette must be an instantaneous inventory action");
                check(values.equals(Map.of("kind","balance")),"Ring roulette advertises an unsupported amount option");
                check(policies.equals(List.of(new RingEconomyPolicy(RingEconomyPolicy.Kind.BALANCE))),"Ring roulette lost its bounded native consumer");
            }
        }
    }
    public static void presentationClockIgnoresNativeTickMultiplicityAndBoundaryRevokes() {
        var catalogue=new ChaosCatalog();var controller=controller(catalogue,"brake-check");var port=new Port(catalogue);
        for(int n=0;n<500;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.SETUP),port);
        check(controller.schedule().clock()==0,"Setup advanced Chaos");
        for(int n=1;n<=600;n++) {
            controller.onPresentation(observe(n,0,GameplayObservation.Phase.ACTIVE),port);
            controller.onTick(observe(n,n*4L,GameplayObservation.Phase.ACTIVE),port);
            controller.onPresentation(observe(n,n*4L,GameplayObservation.Phase.ACTIVE),port);
        }
        check(controller.schedule().clock()==600 && port.activations==1,"Native pacing caused zero or extra Chaos draws");
        check(port.active().getFirst().oneShot(),"One-shot did not retain zero-tick delivery");
        for(int n=601;n<=650;n++)controller.onPresentation(observe(n,0,GameplayObservation.Phase.PAUSED),port);
        check(controller.schedule().clock()==600 && port.activations==1,"Pause aged selection or repeated a one-shot");
        controller.onBoundary(observe(650,0,GameplayObservation.Phase.TRANSITION),port);
        check(port.leases.isEmpty() && controller.schedule().active().isEmpty(),"Boundary retained an owned lease");
        check(controller.schedule().countdown()==600,"Boundary omitted five-second grace");
        controller.close();controller.onPresentation(observe(999,999,GameplayObservation.Phase.ACTIVE),port);
        check(controller.schedule().clock()==600,"Closed observer ran again");
    }
    public static void dynamicPoliciesReplaceIdentityAndKeepAdmittedExpiry() {
        var catalogue=new ChaosCatalog();var head=controller(catalogue,"pulse-head");var port=new Port(catalogue);
        for(int n=1;n<=600;n++)head.onPresentation(observe(n,0,GameplayObservation.Phase.ACTIVE),port);
        var first=port.active().getFirst();int percent=(Integer)first.options().get("percent");
        for(int n=601;n<=630;n++)head.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        var revised=port.active().getFirst();
        check(first.activationId()==revised.activationId() && first.remainingPresentations()==revised.remainingPresentations(),"Envelope replaced its lease/expiry");
        check(port.replacements>1 && percent!=(Integer)revised.options().get("percent"),"Head pulse is only static metadata");
        var motion=controller(catalogue,"time-moves-with-sonic");var time=new Port(catalogue);
        for(int n=1;n<=600;n++)motion.onPresentation(observe(n,0,GameplayObservation.Phase.ACTIVE),time);
        check(time.active().getFirst().options().get("percent").equals(25),"Stopped pacing lost its nonzero floor");
        motion.onPresentation(observe(601,1,GameplayObservation.Phase.ACTIVE,0x600,LogicalInputSnapshot.neutral()),time);
        check(time.active().getFirst().options().get("percent").equals(200),"Movement did not change pacing");
    }
    public static void heldSidegameCapturesAndCancellationReleasesAuthority() {
        var catalogue=new ChaosCatalog();var controller=controller(catalogue,"ring-snake");var port=new Port(catalogue);
        port.art=Optional.of(fixtureArt());
        for(int n=1;n<=600;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        check(port.active().getFirst().localDefinitionId().equals("sidegame"),"Optional game never acquired hold");
        for(int n=0;n<8;n++)controller.onPresentation(observe(600,600,GameplayObservation.Phase.HELD),port);
        var captured=controller.capture();check(captured.sidegame()!=null && captured.sidegame().age()==8,"Held presentation did not run the game");
        for(int n=0;n<4;n++)controller.onPresentation(observe(600,600,GameplayObservation.Phase.PAUSED),port);
        check(controller.capture().sidegame().age()==8 && controller.schedule().clock()==600,"Pause progressed sidegame or selection");
        for(int n=0;n<8;n++)controller.onPresentation(observe(600,600,GameplayObservation.Phase.HELD),port);
        var forward=controller.capture();controller.restore(captured);
        for(int n=0;n<8;n++)controller.onPresentation(observe(600,600,GameplayObservation.Phase.HELD),port);
        check(Arrays.equals(forward.sidegame().board(),controller.capture().sidegame().board()),"Rewind changed actual held-game movement");
        controller.requestCancelSidegame();controller.onPresentation(observe(600,600,GameplayObservation.Phase.HELD),port);
        check(!controller.sidegameActive() && port.leases.isEmpty() && controller.capture().quietUntil()==0,"Cancellation trapped or rewarded player");
    }
    public static void titlePublishesChoiceBeforeNativeOnePlayerExit() {
        var catalogue=new ChaosCatalog();var memory=new Memory();var preferences=new ChaosPreferences(memory,catalogue);
        var controller=new ChaosController(catalogue,preferences);var menu=controller.menu();
        var clicks=new ArrayList<Integer>();var cues=new ArrayList<GameSound>();menu.sound(clicks::add);menu.titleCue(cues::add);
        var stock=new TitleScreenProvider() {
            @Override public void initialize() { }
            @Override public void update(InputHandler input) {throw new AssertionError("Modal leaked input to stock title");}
            @Override public void draw() { }
            @Override public void setClearColor() { }
            @Override public void reset() { }
            @Override public State getState() {return State.ACTIVE;}
            @Override public boolean isExiting() {return false;}
            @Override public boolean isActive() {return true;}
        };
        var title=new ChaosTitle(stock,menu);title.initialize();var input=new InputHandler();
        // The title has no gameplay world: its cursor clicks and Back cue must play at once, not wait for gameplay.
        title.update(input);input.update();
        input.handleKeyEvent(GLFW_KEY_ESCAPE,GLFW_PRESS);title.update(input);input.update();
        input.handleKeyEvent(GLFW_KEY_ESCAPE,GLFW_RELEASE);title.update(input);input.update();
        check(!title.isExiting() && cues.equals(List.of(GameSound.RING)) && clicks.isEmpty(),"Title Back did not play its cue at once: "+cues+" "+clicks);
        for(int direction:new int[]{2,1}) {
            input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(PlayerInputState.of(direction,direction,0,0,false,false),PlayerInputState.neutral()));
            title.update(input);input.update();
            input.setLogicalOverride(LogicalInputSnapshot.neutral());title.update(input);input.update();
        }
        check(clicks.equals(List.of(ChaosMenu.SFX_SWITCH,ChaosMenu.SFX_SWITCH)),"Title cursor moves did not click once each: "+clicks);
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(PlayerInputState.of(0,0,1,1,false,false),PlayerInputState.neutral()));
        memory.writable=false;title.update(input);
        check(!title.isExiting() && !preferences.saved().enabled() && !memory.files.containsKey("settings.txt"),"Failed save launched or changed admitted preferences");
        check(cues.equals(List.of(GameSound.RING,GameSound.SKID)),"Failed title save did not play the refusal cue: "+cues);
        var modal=new Canvas(320,224);title.drawOverlay(modal);
        var observer=new Canvas(320,224);controller.drawOverlay(observer,observe(1,1,GameplayObservation.Phase.ACTIVE));
        check(modal.draws>100 && observer.draws==0,"Title modal must be drawn once, by the title provider");
        memory.writable=true;title.update(input);
        check(title.isExiting() && preferences.saved().enabled() && memory.files.containsKey("settings.txt"),"Choice did not save before exit");
        check(title.consumeExitAction()==TitleScreenProvider.TitleScreenAction.ONE_PLAYER,"Launch bypasses stock data-select route");
        check(cues.equals(List.of(GameSound.RING,GameSound.SKID,GameSound.RING)) && clicks.size()==2,"Title launch cue missing or accept clicked: "+cues+" "+clicks);
        title.reset();check(!menu.title() && !menu.open(),"Title modal leaked into data select");
    }
    public static void missingNativeArtExcludesGamesAndPongWinSubmitsOneDeclaredReward() {
        var catalogue=new ChaosCatalog();var absent=controller(catalogue,"ring-pong");var empty=new Port(catalogue);
        for(int n=1;n<=700;n++)absent.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),empty);
        check(empty.activations==0 && !absent.qualification(catalogue.effect(101)).isEmpty(),"Missing ROM art used a fake fallback or unexplained admission");
        var pong=controller(catalogue,"ring-pong");var port=new Port(catalogue);port.art=Optional.of(fixtureArt());
        for(int n=1;n<=600;n++)pong.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        pong.onPresentation(observe(600,600,GameplayObservation.Phase.HELD),port);
        for(int n=0;n<1200 && pong.sidegameActive();n++) {
            var state=pong.capture().sidegame().state();int target=(state[3]>>8)-12,direction=target>state[0]?2:target<state[0]?1:0;
            var input=LogicalInputSnapshot.ofPlayers(PlayerInputState.of(direction,direction,0,0,false,false),PlayerInputState.neutral());
            pong.onPresentation(observe(600,600,GameplayObservation.Phase.HELD,0,input),port);
        }
        check(!pong.sidegameActive() && port.reward==5 && port.leases.isEmpty(),"Actual paddle play failed to submit its declared five-ring completion once");
        for(int n=0;n<20;n++)pong.onPresentation(observe(600,600,GameplayObservation.Phase.HELD),port);
        check(port.reward==5,"Repeated callback submitted a duplicate win reward");
    }
    public static void moduleRetainsNativeDataSelectAndInjectedSupport() {
        var catalogue=new ChaosCatalog();var controller=controller(catalogue,"bobble-head");
        var nativeData=NoOpDataSelectProvider.INSTANCE;
        var base=(GameModule)java.lang.reflect.Proxy.newProxyInstance(GameModule.class.getClassLoader(),new Class<?>[]{GameModule.class},(proxy,method,args)->switch(method.getName()) {
            case "getGameService" -> args[0]==ChaosController.class?controller:null;
            case "getDataSelectProvider" -> nativeData;
            case "getTitleScreenProvider" -> NoOpTitleScreenProvider.INSTANCE;
            case "supportsSidekick" -> true;
            case "requiredDisplayAspect" -> null;
            default -> throw new UnsupportedOperationException(method.getName());
        });
        var configuration=com.openggf.configuration.SonicConfigurationService.createStandalone();
        configuration.setSessionOverride(com.openggf.configuration.SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,false);
        var context=new com.openggf.game.patch.PatchContext(rom->{throw new java.io.IOException("No ROM open needed");},configuration);
        var module=new ChaosMod.Module(base,context);
        check(module.getDataSelectProvider()==nativeData && module.supportsSidekick(),"Patch replaced native save/team flow");
        check(module.getTitleScreenProvider() instanceof ChaosTitle,"Explicit title choice missing");
        var support=module.getGameService(MutatorSupportProfile.class);
        check(!support.capabilities(0,0).isEmpty() && !support.supportsPlayer(MutatorCapability.DRY_SONIC_GRAVITY,"tails",true),"Native character qualification missing");
        configuration.setSessionOverride(com.openggf.configuration.SonicConfiguration.CROSS_GAME_FEATURES_ENABLED,true);
        check(support.capabilities(0,0).isEmpty(),"Support read ambient configuration instead of patch context");
    }
    public static void terminalResultsSurviveLeaseRemovalAndRewardOnceAcrossReplay() {
        var catalogue=new ChaosCatalog();var controller=controller(catalogue,"brake-check");var port=new Port(catalogue);
        for(int n=1;n<600;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        var before=controller.capture();
        // Native completion on the final tick can precede lease expiry and this callback.
        port.results.put(41L,new TemporaryMutators.ActivationOutcome(41,"challenge","Complete: Ring target reached"));
        controller.onPresentation(observe(600,600,GameplayObservation.Phase.ACTIVE),port);
        check(port.activations==0 && controller.capture().quietUntil()==899,"Final-tick completion was lost or allowed the due draw");
        var rewarded=controller.capture();
        for(int n=601;n<=650;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        check(controller.capture().quietUntil()==899,"Retained completion renewed respite every frame");
        var forward=controller.capture();controller.restore(rewarded);
        for(int n=601;n<=650;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        check(forward.equals(controller.capture()),"Rewind replay duplicated terminal respite or lost captured receipt tracking");
        controller.restore(before);
        controller.onPresentation(observe(600,600,GameplayObservation.Phase.ACTIVE),port);
        check(rewarded.equals(controller.capture()),"Replaying a newly delivered completion changed its captured result");
        // One-shot native acknowledgement removes its lease before publishing failure to the UI.
        port.results.put(42L,new TemporaryMutators.ActivationOutcome(42,"player-motion","Failed: No safe grounded opportunity"));
        controller.onPresentation(observe(601,601,GameplayObservation.Phase.ACTIVE),port);
        var failed=controller.capture();
        check(failed.notice().equals("Failed: No safe grounded opportunity") && failed.noticeUntil()==900,"Acknowledged failure vanished without a readable notice");
        for(int n=602;n<=610;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        check(controller.capture().noticeUntil()==900 && controller.capture().quietUntil()==899,"Repeated failure/result extended feedback or earned respite");
        controller.restore(failed);
        for(int n=602;n<=610;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        check(controller.capture().noticeUntil()==900,"Rewind replay renewed a seen failure notice");
        // A receipt evicted from the FIFO still has an active Complete status.
        port.results.remove(41L);
        port.leases.put(41L,new TemporaryMutators.ActiveActivation(41,"challenge",Map.of(),0,30,false,"Complete: Ring target reached"));
        controller.onPresentation(observe(611,611,GameplayObservation.Phase.ACTIVE),port);
        check(controller.capture().quietUntil()==899,"Active terminal status lost receipt deduplication");
        controller.onBoundary(observe(612,612,GameplayObservation.Phase.TRANSITION),port);
        check(controller.capture().terminalSeen().isEmpty() && controller.capture().quietUntil()==0,"Boundary retained terminal outcome history");
    }
    /** Draws every menu page and sidegame in the player's language: nothing may leave the viewport. */
    static void menusAndSidegames(com.openggf.mods.ModMessages messages) {
        var catalogue=new ChaosCatalog();var menu=controller(catalogue,"bobble-head",messages).menu();var input=new InputHandler();
        menu.sound(id->{});menu.openTitle();
        for(int row=0;row<5;row++) {drawn(menu);press(menu,input,2,0);}
        press(menu,input,2,0);press(menu,input,2,0);press(menu,input,0,1);
        for(int control=0;control<8;control++) {drawn(menu);press(menu,input,2,0);}
        press(menu,input,8,0);press(menu,input,2,0);press(menu,input,8,0);
        for(int panel=0;panel<3;panel++) {for(int row=0;row<5;row++) {drawn(menu);press(menu,input,2,0);}press(menu,input,8,0);}
        var art=new ChaosArt(fixtureArt());
        for(var kind:ChaosSidegame.Kind.values())for(int width:new int[]{320,400})
            new ChaosSidegame(kind,3).draw(new Canvas(width,224),(width-196)/2,32,art,messages);
    }
    private static void drawn(ChaosMenu menu) {for(int width:new int[]{320,400,528})menu.draw(new Canvas(width,224));}
    /** CPU canvas that rejects any rectangle outside the logical viewport. */
    private static final class Canvas implements com.openggf.mods.ui.PixelCanvas {
        final int width,height;int draws;final int[] pixels;
        Canvas(int width,int height) {this.width=width;this.height=height;pixels=new int[width*height];}
        @Override public int width() {return width;}
        @Override public int height() {return height;}
        @Override public void fill(int x,int y,int w,int h,int argb) {
            draws++;check(x>=0 && y>=0 && w>0 && h>0 && x+w<=width && y+h<=height,"UI draw escaped "+width+"x"+height+": "+x+","+y+" "+w+"x"+h);
            for(int row=y;row<y+h;row++)Arrays.fill(pixels,row*width+x,row*width+x+w,argb);
        }
    }
    private static void press(ChaosMenu menu,InputHandler input,int direction,int action) {
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(PlayerInputState.of(direction,direction,action,action,false,false),PlayerInputState.neutral()));
        menu.handleInput(input);input.update();
        input.setLogicalOverride(LogicalInputSnapshot.neutral());menu.handleInput(input);input.update();
    }
    public static void menuAddsOnlyShownEffectsAndDrawsInsideViewports() {
        var catalogue=new ChaosCatalog();var controller=controller(catalogue,"bobble-head");var menu=controller.menu();var input=new InputHandler();
        var clicks=new ArrayList<Integer>();menu.sound(clicks::add);
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(PlayerInputState.of(0,0,0,0,true,true),PlayerInputState.neutral()));
        check(menu.handleInput(input) && menu.open() && menu.pausesGameplay(),"Start did not open the Chaos pause menu");input.update();
        for(int width:new int[]{320,400})menu.draw(new Canvas(width,224));
        press(menu,input,2,0);
        check(clicks.equals(List.of(ChaosMenu.SFX_SWITCH)),"Cursor move did not play one native S3K switch click: "+clicks);
        press(menu,input,0,1);
        check(clicks.size()==1,"Accepting a row played a cursor click");
        press(menu,input,8,0);press(menu,input,4,0);
        check(clicks.size()==3,"Interval Left/Right did not click once per change: "+clicks);
        // The fixture's 5 seconds steps to 3, 2 and 1, then Left stops at one second without a click.
        for(int n=0;n<10;n++)press(menu,input,4,0);
        check(clicks.size()==6,"Interval did not step down through 3, 2 and 1 seconds: "+clicks.size());
        press(menu,input,2,0);press(menu,input,2,0);
        for(int n=0;n<4;n++)press(menu,input,8,0);
        check(clicks.size()==11,"MAX ACTIVE did not step 2 to 5 and stop there: "+clicks.size());
        for(int width:new int[]{320,400})menu.draw(new Canvas(width,224));
        for(int n=0;n<2;n++)press(menu,input,2,0);
        press(menu,input,8,0);press(menu,input,2,0);press(menu,input,0,1);
        for(int width:new int[]{320,400}) {var canvas=new Canvas(width,224);menu.draw(canvas);check(canvas.draws>200,"Configuration lists were not drawn");}
        press(menu,input,2,0);press(menu,input,2,0);press(menu,input,0,1);
        press(menu,input,1,0);press(menu,input,0,1);
        check(menu.consumeCommand()==com.openggf.game.LevelInputOverlay.Command.RESUME,"Resume did not request the host command");
        var expected=new HashSet<String>(Set.of("bobble-head"));
        catalogue.effects().stream().filter(e->e.category()==ChaosCatalog.Category.VISUAL).forEach(e->expected.add(e.id()));
        check(controller.capture().schedule().settings().selected().equals(Set.of("bobble-head")),"Menu draft changed admitted settings before an observation callback");
        var port=new Port(catalogue);controller.onPresentation(observe(1,1,GameplayObservation.Phase.PAUSED),port);
        var admitted=controller.capture().schedule().settings();
        check(admitted.selected().equals(expected),"Filtered add selected hidden effects or missed shown ones");
        check(admitted.intervalSeconds()==1 && admitted.maxActive()==5,"Menu interval/MAX ACTIVE were not admitted: "+admitted);
    }
    /** One live frame: the host refreshes physical input, the menu reads it, then the frame ends. */
    private static void frame(ChaosMenu menu,InputHandler input) {input.refreshLogicalSnapshot();menu.handleInput(input);input.update();}
    private static void tap(ChaosMenu menu,InputHandler input,int key,int codepoint) {
        input.handleKeyEvent(key,GLFW_PRESS);if(codepoint!=0)MenuInput.handleCharEvent(input,codepoint);
        frame(menu,input);input.handleKeyEvent(key,GLFW_RELEASE);frame(menu,input);
    }
    private static void type(ChaosMenu menu,InputHandler input,String text) {
        for(char c:text.toCharArray())tap(menu,input,c==' '?GLFW_KEY_SPACE:GLFW_KEY_A+(c-'a'),c);
    }
    private static void button(ChaosMenu menu,InputHandler input,boolean[] pad,int button) {
        pad[button]=true;frame(menu,input);pad[button]=false;frame(menu,input);
    }
    public static void searchEditorTypesFreelyAndKeepsMenuControls() {
        var menu=controller(new ChaosCatalog(),"bobble-head").menu();menu.sound(id->{});
        var config=SonicConfigurationService.createStandalone();var pad=new boolean[GLFW_GAMEPAD_BUTTON_LAST+1];
        // The shipped gameplay bindings, pinned: Space is P1 A and Backspace is Start.
        config.setConfigValue(SonicConfiguration.P1_A,GLFW_KEY_SPACE);config.setConfigValue(SonicConfiguration.START,GLFW_KEY_BACKSPACE);
        config.setConfigValue(SonicConfiguration.CONTROLLER_ENABLED,true);config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER1,"auto");
        config.setConfigValue(SonicConfiguration.CONTROLLER_PLAYER2,"none");
        var input=new InputHandler(InputBindingFactory.supplier(config),()->List.of(GamepadStateSource.DeviceState.connected(0,"Xbox test pad",pad,0,0)));
        frame(menu,input);
        tap(menu,input,GLFW_KEY_BACKSPACE,0);check(menu.open(),"Start did not open the Chaos pause menu");
        tap(menu,input,GLFW_KEY_DOWN,0);tap(menu,input,GLFW_KEY_ENTER,0);
        tap(menu,input,GLFW_KEY_DOWN,0);tap(menu,input,GLFW_KEY_DOWN,0);tap(menu,input,GLFW_KEY_DOWN,0);tap(menu,input,GLFW_KEY_ENTER,0);
        check(menu.typing() && menu.query().isEmpty(),"Enter on Search did not start typing");
        var failures=new ArrayList<String>();
        type(menu,input,"ice cap");
        if(!menu.typing() || !menu.query().equals("ice cap"))failures.add("Space ended a multiword search: '"+menu.query()+"' typing="+menu.typing());
        if(!menu.typing())tap(menu,input,GLFW_KEY_ENTER,0);
        String before=menu.query();
        input.handleKeyEvent(GLFW_KEY_BACKSPACE,GLFW_PRESS);
        for(int n=0;n<30;n++)frame(menu,input);
        input.handleKeyEvent(GLFW_KEY_BACKSPACE,GLFW_RELEASE);frame(menu,input);
        // Text repeat deletes on frames 0, 24 and 28 of the 30-frame hold.
        String expected=before.substring(0,Math.max(0,before.length()-3));
        if(!menu.typing() || !menu.query().equals(expected))failures.add("Held Backspace did not repeat delete: '"+menu.query()+"' typing="+menu.typing());
        if(!menu.typing())tap(menu,input,GLFW_KEY_ENTER,0);
        config.setConfigValue(SonicConfiguration.P1_B,GLFW_KEY_O);config.setConfigValue(SonicConfiguration.P1_C,GLFW_KEY_D);
        before=menu.query();type(menu,input,"do");
        if(!menu.typing() || !menu.query().equals(before+"do"))failures.add("Letters bound to B/C ended typing: '"+menu.query()+"' typing="+menu.typing());
        check(failures.isEmpty(),String.join("; ",failures));
        String query=menu.query();
        tap(menu,input,GLFW_KEY_ENTER,0);check(!menu.typing() && menu.query().equals(query),"Enter did not finish typing");
        tap(menu,input,GLFW_KEY_X,'x');check(menu.query().equals(query),"Text reached a finished search");
        tap(menu,input,GLFW_KEY_SPACE,' ');check(menu.typing() && menu.query().equals(query),"Mapped A no longer opens Search, or its space was typed");
        tap(menu,input,GLFW_KEY_ESCAPE,0);check(!menu.typing() && menu.open(),"Esc did not just finish typing");
        button(menu,input,pad,GLFW_GAMEPAD_BUTTON_A);check(menu.typing(),"Pad A did not reopen Search after Esc");
        button(menu,input,pad,GLFW_GAMEPAD_BUTTON_A);check(!menu.typing() && menu.query().equals(query),"Pad A did not finish typing");
        button(menu,input,pad,GLFW_GAMEPAD_BUTTON_A);button(menu,input,pad,GLFW_GAMEPAD_BUTTON_B);
        check(!menu.typing() && menu.open() && menu.query().equals(query),"Pad B did not just finish typing");
        button(menu,input,pad,GLFW_GAMEPAD_BUTTON_A);tap(menu,input,GLFW_KEY_KP_ENTER,0);
        check(!menu.typing() && menu.query().equals(query),"Keypad Enter did not finish typing");
    }
    private static void click(ChaosMenu menu,InputHandler input,int x,int y) {
        menu.handle(input,new MenuInput.Pointer(x,y,true,true,false,0));
        input.update();
    }
    public static void pointerChoosesTitleRowsAndEditsTheSavedPool() {
        var catalogue=new ChaosCatalog();
        var prefs=new ChaosPreferences(new Memory(),catalogue);
        var menu=new ChaosController(catalogue,prefs).menu();
        menu.sound(id->{});menu.titleCue(cue->{});
        var input=new InputHandler();
        menu.openTitle();
        click(menu,input,10,60);
        check(!menu.consumeLaunch(),"Blank title tap launched Chaos");
        click(menu,input,160,92); // Configure
        click(menu,input,145,29);click(menu,input,175,29);click(menu,input,145,40);
        click(menu,input,301,51);click(menu,input,175,51); // Filter forward and back to all
        click(menu,input,60,51);
        check(menu.typing() && input.isKeyboardTextCaptured(),"Search did not request the keyboard");
        MenuInput.handleCharEvent(input,'x');click(menu,input,80,90);
        check(!menu.typing() && menu.query().equals("x"),"Dismissal must commit the query and consume the tap");
        click(menu,input,60,51);
        for(int key:new int[]{GLFW_KEY_BACKSPACE,GLFW_KEY_ENTER}) {
            input.handleKeyEvent(key,GLFW_PRESS);input.handleKeyEvent(key,GLFW_RELEASE);
        }
        menu.titleInput(input);input.update();
        check(!menu.typing() && menu.query().isEmpty(),"Soft keyboard Backspace and Done lost between frames");
        var selected=catalogue.effects().stream().filter(e->prefs.saved().selected().contains(e.id())).toList();
        menu.handle(input,new MenuInput.Pointer(220,130,true,false,false,-5));
        menu.handle(input,new MenuInput.Pointer(220,130,true,false,false,2));
        click(menu,input,220,90); // Remove first visible effect after scrolling
        click(menu,input,280,62); // Done
        click(menu,input,160,76); // Play normally
        var expected=ChaosSettings.defaults(catalogue).interval(35).multiplier(3).maxActive(3)
                .select(selected.get(3).id(),false,catalogue);
        check(menu.consumeLaunch() && prefs.saved().equals(expected),"Pointer edits or Play normally lost");
        menu.openTitle();click(menu,input,160,108);
        check(!menu.consumeLaunch() && prefs.saved().equals(ChaosSettings.defaults(catalogue)),"Reset lost");
        click(menu,input,160,124);
        check(menu.consumeCommand()==LevelInputOverlay.Command.RETURN_TO_HUB && !menu.consumeLaunch(),"Return lost");
        menu.openTitle();click(menu,input,160,60);
        check(menu.consumeLaunch() && prefs.saved().enabled(),"Start Chaos lost");
    }
    public static void mouseDragScrollsAvailableWithoutSelectingOnPress() {
        var catalogue=new ChaosCatalog();var prefs=new ChaosPreferences(new Memory(),catalogue);
        var menu=new ChaosController(catalogue,prefs).menu();menu.sound(id->{});menu.titleCue(cue->{});
        var input=new InputHandler();
        menu.openTitle();click(menu,input,160,92);
        input.handleMouseButton(0,GLFW_PRESS);click(menu,input,80,145);
        menu.handle(input,new MenuInput.Pointer(80,123,true,false,false,0));
        input.handleMouseButton(0,GLFW_RELEASE);
        menu.handle(input,new MenuInput.Pointer(80,123,true,false,false,0));
        click(menu,input,80,90);click(menu,input,280,62);click(menu,input,160,76);
        var defaults=ChaosSettings.defaults(catalogue);
        var available=catalogue.effects().stream().filter(e->!defaults.selected().contains(e.id())).toList();
        check(prefs.saved().equals(defaults.select(available.get(2).id(),true,catalogue)),"Drag changed the pool or missed the new top row");
    }
    public static void emptyListsSayAllSelectedOrNoMatches() {
        var menu=controller(new ChaosCatalog(),"bobble-head").menu();menu.sound(id->{});var input=new InputHandler();
        input.setLogicalOverride(LogicalInputSnapshot.ofPlayers(PlayerInputState.of(0,0,0,0,true,true),PlayerInputState.neutral()));
        menu.handleInput(input);input.update();
        press(menu,input,2,0);press(menu,input,0,1);
        for(int n=0;n<4;n++)press(menu,input,2,0);
        press(menu,input,8,0);press(menu,input,2,0);press(menu,input,0,1);
        check(menu.emptyLabel(false).equals("All selected") && menu.emptyLabel(true).isEmpty(),
                "Every VISUAL effect selected, but Available said '"+menu.emptyLabel(false)+"'");
        press(menu,input,2,0);press(menu,input,0,1);
        check(menu.emptyLabel(true).equals("Nothing selected") && menu.emptyLabel(false).isEmpty(),
                "Every VISUAL effect removed, but Selected said '"+menu.emptyLabel(true)+"'");
        for(int n=0;n<3;n++)press(menu,input,1,0);
        press(menu,input,0,1);check(menu.typing(),"Search did not start typing");
        for(char c:"zzzz".toCharArray())MenuInput.handleCharEvent(input,c);
        menu.handleInput(input);input.update();
        input.handleKeyEvent(GLFW_KEY_ENTER,GLFW_PRESS);menu.handleInput(input);input.update();input.handleKeyEvent(GLFW_KEY_ENTER,GLFW_RELEASE);
        check(!menu.typing() && menu.query().equals("zzzz") && menu.emptyLabel(false).equals("No matches") && menu.emptyLabel(true).equals("No matches"),
                "A search matching nothing did not say so in both lists");
        press(menu,input,8,0);
        for(int width:new int[]{320,400})menu.draw(new Canvas(width,224));
    }
    public static void hudWaitsForGameplayAndAnnouncesActivationOnce() {
        var catalogue=new ChaosCatalog();var controller=controller(catalogue,"bobble-head");var port=new Port(catalogue);
        controller.onPresentation(observe(0,0,GameplayObservation.Phase.SETUP),port);
        var setup=new Canvas(320,224);controller.drawOverlay(setup,observe(0,0,GameplayObservation.Phase.ACTIVE));
        check(setup.draws==0,"Chaos HUD drew over a setup screen before gameplay");
        for(int n=1;n<600;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        var waiting=new Canvas(320,224);controller.drawOverlay(waiting,observe(599,599,GameplayObservation.Phase.ACTIVE));
        check(waiting.draws>0 && controller.capture().announced().isEmpty(),"HUD missing before the first effect");
        int cues=port.cues;controller.onPresentation(observe(600,600,GameplayObservation.Phase.ACTIVE),port);
        var announced=controller.capture();
        check(announced.announced().equals("bobble-head") && announced.announcedAt()==600 && port.cues==cues+1
                && announced.launches().equals(List.of(new ChaosController.Launch(1,"bobble-head"))),"Activation was not announced once");
        for(int width:new int[]{320,400}) {
            var banner=new Canvas(width,224);controller.drawOverlay(banner,observe(600,600,GameplayObservation.Phase.ACTIVE));
            check(banner.draws>waiting.draws,"Activation banner did not draw");
        }
        for(int n=601;n<=610;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        check(controller.capture().announcedAt()==600 && port.cues==cues+1,"Retained activation repeated its announcement");
        port.results.put(1L,new TemporaryMutators.ActivationOutcome(1,"head","Failed: No qualified head art"));
        controller.onPresentation(observe(611,611,GameplayObservation.Phase.ACTIVE),port);
        var receipt=controller.capture();
        check(receipt.notice().equals("Failed: No qualified head art") && receipt.noticeEffect().equals("bobble-head"),"Receipt lost its effect name");
        controller.restore(announced);port.results.remove(1L);
        for(int n=601;n<=610;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        port.results.put(1L,new TemporaryMutators.ActivationOutcome(1,"head","Failed: No qualified head art"));
        controller.onPresentation(observe(611,611,GameplayObservation.Phase.ACTIVE),port);
        check(receipt.equals(controller.capture()) && port.cues==cues+1,"Rewind replay changed the announcement or receipt");
        var drawn=new Canvas(320,224);controller.drawOverlay(drawn,observe(611,611,GameplayObservation.Phase.ACTIVE));
        port.leases.put(1L,new TemporaryMutators.ActiveActivation(1,"head",Map.of(),0,30,false,"Task: Keep moving for two seconds (37/120)"));
        controller.onPresentation(observe(612,612,GameplayObservation.Phase.ACTIVE),port);
        var prompt=new Canvas(320,224);controller.drawOverlay(prompt,observe(612,612,GameplayObservation.Phase.ACTIVE));
        check(prompt.draws>drawn.draws,"Native task prompt was not drawn above the receipt");
        controller.drawOverlay(new Canvas(400,224),observe(612,612,GameplayObservation.Phase.ACTIVE));
        controller.onBoundary(observe(613,613,GameplayObservation.Phase.TRANSITION),port);
        var cleared=controller.capture();
        check(cleared.announced().isEmpty() && cleared.launches().isEmpty() && cleared.noticeEffect().isEmpty(),"Boundary retained presentation history");
    }
    private static ChaosController.Snapshot announcing(ChaosController.Snapshot s,String effect,long at) {
        return announcing(s,effect,at,s.chat());
    }
    private static ChaosController.Snapshot announcing(ChaosController.Snapshot s,String effect,long at,String chat) {
        return new ChaosController.Snapshot(s.schedule(),s.world(),s.visit(),s.lastPresentation(),s.sidegameActivation(),s.sidegame(),
                s.quietUntil(),s.terminalSeen(),chat,s.wasAirborne(),s.oldRings(),s.notice(),s.noticeUntil(),s.noticeEffect(),effect,at,s.launches());
    }
    /**
     * Activation feedback must leave the player and the native HUD visible at every supported width. On level ground
     * the S3K camera holds the leader at screen y 96, at or just left of the viewport centre; the HCZ2/LRZ2 takes showed
     * the old centre card hiding Sonic's body over rows 69..120 at 400 pixels. The native score/time/rings column and
     * lives counter keep their 320-pixel layout, centred in wider views. Each card is compared with the same overlay
     * without an announcement, so only pixels the card changes are judged.
     */
    public static void activationCardLeavesPlayerAndNativeHudVisible() {activationCard(null,new int[]{320,352,400,528,800},new int[]{0,4,10,40,75,126,149});}
    static void activationCard(com.openggf.mods.ModMessages messages,int[] widths,int[] ages) {
        var catalogue=new ChaosCatalog();var controller=controller(catalogue,"bobble-head",messages);var port=new Port(catalogue);
        for(int n=1;n<=600;n++)controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
        var base=controller.capture();
        check(base.announced().equals("bobble-head") && base.announcedAt()==600,"Fixture did not reach its first activation");
        var view=observe(600,600,GameplayObservation.Phase.ACTIVE);var failures=new ArrayList<String>();
        for(int width:widths) {
            int centre=width/2,hud=(width-320)/2;
            java.util.function.BiFunction<Integer,Integer,String> covered=(x,y)->
                    x>=centre-48 && x<centre+48 && y>=69 && y<121?"player":
                    x>=hud+16 && x<hud+112 && y>=8 && y<56?"native HUD":
                    x>=hud+16 && x<hud+64 && y>=196 && y<216?"native lives":null;
            controller.restore(announcing(base,"",0));
            var plain=new Canvas(width,224);controller.drawOverlay(plain,view);
            for(int i=0;i<plain.pixels.length;i++)if(plain.pixels[i]!=0 && covered.apply(i%width,i/width)!=null) {
                failures.add(width+": one-effect HUD covers the "+covered.apply(i%width,i/width)+" at "+i%width+","+i/width);break;
            }
            for(var effect:catalogue.effects()) {
                if(effect.sidegame())continue; // Sidegames open their own board instead of a card.
                for(int since:ages) {
                    controller.restore(announcing(base,effect.id(),600-since));
                    var card=new Canvas(width,224);controller.drawOverlay(card,view);
                    int changed=0,gold=0;String hit=null;
                    for(int i=0;i<card.pixels.length;i++) {
                        if(card.pixels[i]==plain.pixels[i])continue;
                        changed++;if(card.pixels[i]==ChaosUi.GOLD)gold++;
                        if(hit==null && covered.apply(i%width,i/width)!=null)hit=covered.apply(i%width,i/width)+" at "+i%width+","+i/width;
                    }
                    if(hit!=null)failures.add(width+" "+effect.id()+" +"+since+": card covers the "+hit);
                    if(changed==0)failures.add(width+" "+effect.id()+" +"+since+": no card");
                    // Fully faded in, the gold frame and effect name must actually show; some languages have small names.
                    if(since==40 && gold<(messages==null?300:200))failures.add(width+" "+effect.id()+": only "+gold+" gold card pixels");
                }
            }
        }
        check(failures.isEmpty(),failures.size()+" activation-card failures: "+String.join("; ",failures.subList(0,Math.min(8,failures.size()))));
    }
    /**
     * Five stacked effects at a one-second interval: the Chaos panel packs its rows so it stays clear of the player and
     * the native HUD at 320 and 400 pixels, and every family and nonvisual rule still holds through the controller.
     */
    public static void fiveActiveEffectsKeepTheChaosPanelClear() {fiveActiveEffects(null);}
    static void fiveActiveEffects(com.openggf.mods.ModMessages messages) {
        var catalogue=new ChaosCatalog();var preferences=new ChaosPreferences(new Memory(),catalogue,messages);
        var defaults=ChaosSettings.defaults(catalogue);
        // Seed 3 produces chat alongside five leases at presentation 600.
        var settings=new ChaosSettings(1,defaults.durationQuarters(),5,defaults.selected(),true,3);
        check(preferences.save(settings),"Cannot publish fixture settings");
        var controller=new ChaosController(catalogue,preferences,messages);var port=new Port(catalogue);
        int peak=0;boolean sawChat=false;
        for(int n=1;n<=900;n++) {
            controller.onPresentation(observe(n,n,GameplayObservation.Phase.ACTIVE),port);
            var active=controller.schedule().active();peak=Math.max(peak,active.size());
            var families=new HashSet<String>();
            check(active.stream().allMatch(a->families.add(catalogue.effect(a.effect()).family())),"Two leases shared a family");
            check(active.stream().filter(a->catalogue.effect(a.effect()).category()!=ChaosCatalog.Category.VISUAL).count()<=1,"Two nonvisual leases");
            if(active.size()<5)continue;
            var view=observe(n,n,GameplayObservation.Phase.ACTIVE);
            var stacked=controller.capture();
            for(int width:new int[]{320,400}) {
                int centre=width/2,hud=(width-320)/2;
                // Measure the effect panel alone, then add the same run's simulated chat.
                controller.restore(announcing(stacked,"",0,""));
                var canvas=new Canvas(width,224);controller.drawOverlay(canvas,view);int fifthRow=0;
                for(int i=0;i<canvas.pixels.length;i++) {
                    if(canvas.pixels[i]==0)continue;
                    int x=i%width,y=i/width;if(y>=54)fifthRow++;
                    check(!(x>=centre-48 && x<centre+48 && y>=69 && y<121),width+": five-effect panel covers the player at "+x+","+y);
                    check(!(x>=hud+16 && x<hud+112 && y>=8 && y<56),width+": five-effect panel covers the native HUD at "+x+","+y);
                    check(y<67,width+": five-effect panel reaches row "+y);
                }
                check(fifthRow>0,width+": the fifth stacked effect was not drawn");
                if(!stacked.chat().isEmpty()) {
                    controller.restore(announcing(stacked,"",0));
                    var combined=new Canvas(width,224);controller.drawOverlay(combined,view);
                    int painted=0;
                    for(int i=0;i<combined.pixels.length;i++) {
                        if(combined.pixels[i]==canvas.pixels[i])continue;
                        int x=i%width,y=i/width;
                        check(canvas.pixels[i]==0,width+": chat covers the effect panel");
                        check(x<centre-48 && y>=56 && y<196,width+": chat crosses into play at "+x+","+y);
                        painted++;
                    }
                    check(painted>0,width+": active chat must be drawn");
                    sawChat=true;
                }
                controller.restore(stacked);
                controller.drawOverlay(new Canvas(width,224),view);
            }
        }
        check(sawChat,"Seed 3 never exercised simulated chat with five effects");
        check(peak==5,"Controller never stacked five effects: "+peak);
    }
    public static void sceneryUsesPreparedDonorsAndExcludesNativeZone() {
        var catalogue=new ChaosCatalog();var allowed=Set.of(0,1,6,11);
        var jukebox=catalogue.effect(94);
        check(jukebox.basePresentations()==180 && jukebox.maximumPresentations()==180,"Jukebox metadata exceeds its three-second native cap");
        for(int quarters=1;quarters<=12;quarters++)check(jukebox.duration(quarters)>0 && jukebox.duration(quarters)<=180,"Audio source duration became zero or exceeded its cap");
        for(int zone=-1;zone<14;zone++) {
            var random=new SnapshotRandom(17);long captured=random.snapshot();var sampled=new ArrayList<Map<String,Object>>();
            var seen=new HashSet<Integer>();
            for(int n=0;n<256;n++) {
                var values=catalogue.sample(catalogue.effect(99),random,zone);sampled.add(values);
                int source=(Integer)values.get("scenery");seen.add(source);
                check(allowed.contains(source) && source!=zone,"Scenery sampler selected an unsupported or unchanged donor");
            }
            var expected=new HashSet<>(allowed);expected.remove(zone);
            check(seen.equals(expected),"A prepared donor disappeared from the captured pool");
            random.restore(captured);
            for(var values:sampled)check(values.equals(catalogue.sample(catalogue.effect(99),random,zone)),"Scenery sampling changed after RNG restore");
        }
        for(int zone:allowed) {
            var controller=controller(catalogue,"wrong-zone-scenery");var port=new Port(catalogue);
            for(int n=1;n<=600;n++) {
                var base=observe(n,n,GameplayObservation.Phase.ACTIVE);
                var current=new GameplayObservation(base.worldGeneration(),base.visitGeneration(),base.activePresentations(),base.nativeTicks(),base.phase(),zone,0,
                        base.viewportWidth(),base.viewportHeight(),base.leader(),base.team(),base.input(),base.loadCause());
                controller.onPresentation(current,port);
            }
            int source=(Integer)port.active().getFirst().options().get("scenery");
            check(allowed.contains(source) && source!=zone,"Scenery selected an unsupported or unchanged native donor");
        }
    }
}
