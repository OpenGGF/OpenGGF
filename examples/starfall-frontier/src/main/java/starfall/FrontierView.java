package starfall;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.*;
import com.openggf.mods.ui.AtlasFont;
import com.openggf.mods.ui.FocusRegions;
import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;
import static starfall.World.*;

/** S3K biome scenery over a mutable creator world, with compact workshop panels. */
public final class FrontierView {
    private static final int INK=0xFF10184C, PANEL=0xF2182860, EDGE=0xFF4080B0,
            TEXT=0xFFFFFFFF, MUTED=0xFFA8C8F8, GOLD=0xFFFFDA28, MINT=0xFF80F860;
    private final AtlasFont font;
    private final Set<Character> glyphs;
    private final AngelIslandArt art;
    private final EnemyArt enemyArt;
    private final BiomeArt[][] biomes;
    private final BackdropBlend background=new BackdropBlend();
    // Pointer targets follow the last painted page, including host-font row heights.
    private int titleWidth=194,beginWidth=180;
    private int pauseWidth=208,pauseTop=46,pauseStep=17,pauseHeight=15;
    private int inventoryTop=55,inventoryStep=28,inventoryHeight=25,assignY=185,assignHeight=16;
    boolean titleHit(SceneMouse mouse,int width,int i) {
        return mouse.over(width/2-titleWidth/2,106+i*19,titleWidth,18);
    }
    boolean beginHit(SceneMouse mouse,int width) {
        return mouse.over(width/2-beginWidth/2,168,beginWidth,19);
    }
    int pauseRow(int x,int y,int width) {
        int left=width/2-pauseWidth/2;
        if(x<left||x>=left+pauseWidth||y<pauseTop)return -1;
        int dy=y-pauseTop;
        return dy/pauseStep<8&&dy%pauseStep<pauseHeight?dy/pauseStep:-1;
    }
    int inventoryCell(int x,int y) {
        int dx=x-51,dy=y-inventoryTop;
        if(dx<0||dy<0||dx>=8*53||dx%53>=49||dy%inventoryStep>=inventoryHeight)return -1;
        int i=dy/inventoryStep*8+dx/53;
        return i<Content.Item.values().length?i:-1;
    }
    boolean assignHit(SceneMouse mouse){return mouse.over(250,assignY,236,assignHeight);}
    public FrontierView(byte[] bytes,SceneRomArt rom) {
        font=AtlasFont.parse(bytes,5);
        glyphs=parseGlyphs(bytes);
        art=rom==null?null:new AngelIslandArt(rom);
        enemyArt=rom==null?null:new EnemyArt(rom,art);
        biomes=new BiomeArt[Biome.values().length][2];
        if(rom!=null)for(Biome biome:Biome.values())if(biome!=Biome.ANGEL_ISLAND) {
            biomes[biome.ordinal()][0]=new BiomeArt(rom,biome,0);
            biomes[biome.ordinal()][1]=biome==Biome.SANDOPOLIS||biome==Biome.HYDROCITY||biome==Biome.LAVA_REEF?
                    new BiomeArt(rom,biome,1):biomes[biome.ordinal()][0];
        }
    }
    private Set<Character> parseGlyphs(byte[] bytes) {
        Set<Character> set=new HashSet<>();
        for(String line:new String(bytes,StandardCharsets.UTF_8).split("\\R")) {
            if(line.startsWith("= ")&&line.length()>=3)set.add(line.charAt(2));
        }
        return Set.copyOf(set);
    }
    private boolean ownFont(String s) {
        if(s==null)return true;
        for(int i=0;i<s.length();i++) {
            char ch=s.charAt(i);
            if(ch==' ')continue;
            char mapped=ch>='a'&&ch<='z'?(char)(ch-'a'+'A'):ch;
            if(!glyphs.contains(mapped))return false;
        }
        return true;
    }
    private int width(SceneCanvas c,String s) {
        if(s==null||s.isEmpty())return 0;
        return ownFont(s)?font.width(s):c.textWidth(s);
    }
    private int lineHeight(SceneCanvas c,String s) {
        if(s==null||s.isEmpty())return 6;
        return ownFont(s)?6:c.textHeight(s);
    }
    private String fit(SceneCanvas c,String s,int maxWidth) {
        return fit(s,maxWidth,part->width(c,part));
    }
    private String fit(String s,int maxWidth,ToIntFunction<String> measure) {
        if(s==null||measure.applyAsInt(s)<=maxWidth)return s==null?"":s;
        String dots="...";
        int dotsW=measure.applyAsInt(dots);
        if(dotsW>=maxWidth)return "";
        int end=s.length();
        while(end>1&&measure.applyAsInt(s.substring(0,end))+dotsW>maxWidth)end--;
        return s.substring(0,end).trim()+dots;
    }
    private List<String> wrap(SceneCanvas c,String s,int maxWidth,String langTag) {
        if(s==null||s.isEmpty())return List.of("");
        if(width(c,s)<=maxWidth)return List.of(s);
        List<String> out=new ArrayList<>();
        BreakIterator it=BreakIterator.getLineInstance(Locale.forLanguageTag(langTag==null||langTag.isBlank()?"en":langTag));
        it.setText(s);
        int lineStart=0;
        int start=it.first();
        int lastFit=start;
        for(int end=it.next();end!=BreakIterator.DONE;start=end,end=it.next()) {
            String candidate=s.substring(lineStart,end).stripTrailing();
            if(width(c,candidate)<=maxWidth) {
                lastFit=end;
            }else {
                if(lastFit>lineStart) {
                    out.add(s.substring(lineStart,lastFit).stripTrailing());
                    lineStart=lastFit;
                    while(lineStart<s.length()&&s.charAt(lineStart)==' ')lineStart++;
                    lastFit=lineStart;
                    if(width(c,s.substring(lineStart,end).stripTrailing())<=maxWidth) {
                        lastFit=end;
                        continue;
                    }
                }
                // Force-break overly long single token
                int cut=lineStart+1;
                while(cut<end&&width(c,s.substring(lineStart,cut+1))<=maxWidth)cut++;
                out.add(s.substring(lineStart,cut).stripTrailing());
                lineStart=cut;
                while(lineStart<s.length()&&s.charAt(lineStart)==' ')lineStart++;
                lastFit=lineStart;
                if(lineStart<end&&width(c,s.substring(lineStart,end).stripTrailing())<=maxWidth)lastFit=end;
            }
        }
        if(lineStart<s.length()) {
            String tail=s.substring(lineStart).stripTrailing();
            if(!tail.isEmpty())out.add(tail);
        }
        return out.isEmpty()?List.of(""):out;
    }
    private String itemName(ModMessages m,Content.Item i){return m.text("item."+i.name().toLowerCase(Locale.ROOT));}
    private String recipeDesc(ModMessages m,Content.Recipe r){return m.text("recipe."+r.item().name().toLowerCase(Locale.ROOT));}
    private String stationName(ModMessages m,int s) {
        return m.text(switch(s) {
            case World.BENCH -> "station.bench";
            case World.FURNACE -> "station.furnace";
            case World.ANVIL -> "station.anvil";
            default -> "station.hand";
        });
    }
    private String questName(ModMessages m,int q){return m.text("quest."+q+".name");}
    private String questText(ModMessages m,int q){return m.text("quest."+q+".text");}
    private String sizeName(ModMessages m,WorldSize s){return m.text("size."+s.name().toLowerCase(Locale.ROOT));}
    private String noticeText(ModMessages m,World.Notice n) {
        if(n==null||n.key()==null||n.key().isEmpty())return "";
        return switch(n.key()) {
            case "notice.crafted" -> m.text("notice.crafted",Map.of("count",n.arg(),"item",itemName(m,n.item())));
            case "notice.equipped" -> m.text("notice.equipped",Map.of("item",itemName(m,n.item()),"slot",n.arg()));
            case "notice.quest_next" -> m.text("notice.quest_next",Map.of("quest",questName(m,n.arg())));
            default -> m.text(n.key());
        };
    }
    private String biomeLabel(ModMessages m,World w) {
        Biome biome=w.region();
        int depth=(int)(w.y/T)-w.surface((int)(w.x/T));
        String sub=biome==Biome.SANDOPOLIS&&depth>=w.depthTiles(8)?"subregion.tombs":
                biome==Biome.LAVA_REEF&&depth>=w.depthTiles(45)?"subregion.crystal":
                depth>=w.depthTiles(8)&&biome==Biome.HYDROCITY?"subregion.caverns":null;
        return sub==null?biome.label:m.text("hud.biome_subregion",Map.of("biome",biome.label,"subregion",m.text(sub)));
    }
    public void snapBackdrop(World world){background.snap(world);}
    public void updateBackdrop(World world){background.update(world);}
    private int backdropSky() {
        double red=0,green=0,blue=0;
        for(Biome biome:Biome.values())for(int act=0;act<2;act++) {
            double weight=background.weight(biome.ordinal()*2+act);int sky=biome.sky;
            red+=(sky>>>16&255)*weight;green+=(sky>>>8&255)*weight;blue+=(sky&255)*weight;
        }
        return (int)red<<16|(int)green<<8|(int)blue;
    }
    private void backgrounds(SceneCanvas c,World world,double cameraX) {
        c.clear(backdropSky());
        double cumulative=0;
        for(Biome biome:Biome.values())for(int act=0;act<2;act++) {
            double weight=background.weight(biome.ordinal()*2+act);
            if(weight<=0)continue;
            cumulative+=weight;
            BiomeArt bank=biomes[biome.ordinal()][act];
            SceneBackdrop backdrop=bank==null?art.backdrop:bank.backdrop;
            int top=bank==null?Math.max(0,Math.min(256,backdrop.image().height()-224)):bank.backdropTop;
            // Source-over alpha w / cumulative produces the weighted mix even when a fade
            // is interrupted by a third biome. The first image always fills the screen.
            SceneDraw style=SceneDraw.plain().withAlpha((float)(weight/cumulative));
            for(SceneBackdrop.Band band:backdrop.bands()) {
                int y0=Math.max(top,band.top()),y1=Math.min(top+224,band.top()+band.height());
                if(y1<=y0)continue;
                int column=backdrop.column(band,cameraX,world.ticks),imageWidth=backdrop.image().width();
                for(int done=0;done<c.width();) {
                    int source=(column+done)%imageWidth,run=Math.min(imageWidth-source,c.width()-done);
                    c.drawRegion(backdrop.image(),source,y0,run,y1-y0,done,y0-top,run,y1-y0,style);
                    done+=run;
                }
            }
        }
    }
    private BiomeArt terrain(World w,int tx,int ty) {
        Biome biome=Biome.at(w,tx,ty);return biomes[biome.ordinal()][biome.act(w,tx,ty)];
    }
    private void text(SceneCanvas c,String s,int x,int y,int color) {
        if(s==null||s.isEmpty())return;
        if(ownFont(s))font.draw(c,s,x,y,color,1);
        else c.text(s,x,y,color);
    }
    private void center(SceneCanvas c,String s,int x,int y,int color,int scale) {
        if(s==null||s.isEmpty())return;
        if(scale>1||ownFont(s))font.draw(c,s,x-font.width(s)*scale/2,y,color,scale);
        else c.text(s,x-c.textWidth(s)/2,y,color);
    }
    private void box(SceneCanvas c,int x,int y,int w,int h){c.fill(x+2,y+3,w,h,0x50000000);c.fill(x,y,w,h,EDGE);c.fill(x+1,y+1,w-2,h-2,PANEL);c.fill(x+2,y+2,w-4,1,0xFF677C80);}
    private int hash(int x,int y){int v=x*374761393+y*668265263;v=(v^(v>>>13))*1274126177;return v^(v>>>16);}
    private int shade(int color,double k){int r=(int)(((color>>16)&255)*k),g=(int)(((color>>8)&255)*k),b=(int)((color&255)*k);return 0xFF000000|(r<<16)|(g<<8)|b;}
    private int mix(int a,int b,double t){int r=(int)(((a>>16)&255)*(1-t)+((b>>16)&255)*t),g=(int)(((a>>8)&255)*(1-t)+((b>>8)&255)*t),z=(int)((a&255)*(1-t)+(b&255)*t);return 0xFF000000|r<<16|g<<8|z;}
    public void world(SceneCanvas c,World w,double cameraX,double cameraY,int tick,ModMessages m) {
        int width=c.width();
        double day=(Math.sin(w.ticks/21600.0*Math.PI*2)+1)*.5;
        double deep=Math.max(0,Math.min(1,(cameraY-300)/150));
        if(art==null) {
        int sky=mix(0x20344C,w.region().sky,day*.85);
        for(int y=0;y<224;y+=4)c.fill(0,y,width,4,mix(mix(sky,0x182838,deep),mix(0xE2C9A2,0x263B49,deep),y/224.0));
        if(deep<.7) {
            for(int i=0;i<34;i++) {
                int px=Math.floorMod(hash(i,0)-(int)(cameraX*.05),width),py=Math.floorMod(hash(i,1),100);
                if(day<.55)c.fill(px,py,1+(i%4==0?1:0),1,0x99D5E6DD);
            }
            disk(c,width-94-(int)(cameraX*.02)%80,45,11,0xFFDBCFA4);disk(c,width-97-(int)(cameraX*.02)%80,41,9,mix(sky,0x87ADAF,day));
            for(int layer=0;layer<3;layer++) {
                int color=mix(0x4E818B,0x254E5B,layer*.36);
                for(int x=0;x<width;x+=3) {
                    double k=x+cameraX*(.08+layer*.1);
                    int h=(int)(124+layer*18+Math.sin(k*.012+layer*2)*19+Math.sin(k*.025)*9-cameraY*.04);
                    c.fill(x,h,3,224-h,color);
                }
            }
            for(int i=0;i<12;i++) {
                int px=Math.floorMod(i*137-(int)(cameraX*.4),width+100)-50;
                int py=100+(int)(Math.sin(i*3.1)*22)- (int)(cameraY*.07);
                c.fill(px+14,py,4,85,0x55315051);
                for(int row=0;row<4;row++)c.fill(px-row*5,py+row*9,32+row*10,10,0x44345A5C);
            }
            for(int i=0;i<8;i++) {
                int px=Math.floorMod(i*79+tick/4-(int)(cameraX*.1),width+100)-50,py=34+i%3*16;
                c.fill(px+8,py-2,26,4,0x36FFF0CB);c.fill(px,py,48,4,0x36FFF0CB);
            }
        }
        }else {
            backgrounds(c,w,cameraX);
            if(deep>.05)c.fill(0,0,width,224,(int)(deep*140)<<24|backdropSky());
        }
        int x0=Math.max(0,(int)cameraX/T-1),x1=Math.min(w.width-1,(int)(cameraX+width)/T+1);
        int y0=Math.max(0,(int)cameraY/T-1),y1=Math.min(w.height-1,(int)(cameraY+224)/T+1);
        for(int ty=y0;ty<=y1;ty++)for(int tx=x0;tx<=x1;tx++) {
            int sx=(int)Math.round(tx*T-cameraX),sy=(int)Math.round(ty*T-cameraY),t=w.tile(tx,ty);
            if(w.walls[ty*w.width+tx]!=0) {
                int wall=w.walls[ty*w.width+tx]==1?0xFF5B4B43:shade(Biome.at(w,tx,ty).color,.25);
                c.fill(sx,sy,T,T,wall);c.fill(sx,sy+10,T,2,shade(wall,.76));c.fill(sx+(ty%2)*6,sy,1,T,shade(wall,.8));
            }
            tile(c,w,tx,ty,sx,sy,t,tick);
        }
        // The camp's beacon is independent of breakable terrain.
        int bx=(int)(w.campTileX()*T+6-cameraX),by=(int)(w.campTileY()*T-cameraY);
        if(art!=null)art.sprite(c,art.starpost,w.won?2:0,bx,by,.75f,false);
        else {
        c.fill(bx-9,by-3,18,3,0xFF6C7C87);c.fill(bx-6,by-6,12,3,0xFF9AA7A4);
        c.fill(bx-3,by-27,6,21,0xFF89998F);c.fill(bx-6,by-28,12,3,0xFFCAD0B8);
        diamond(c,bx,by-34,7,w.won?0xFFD8F5C5:0xFF95BEB8);c.fill(bx-2,by-38,2,4,0xFFDEEBDD);
        }
        if(w.won) {glow(c,bx,by-34,0x18FFE7A2);c.fill(bx-1,0,2,Math.max(0,by-38),0x45FFE2A6);}
        for(World.Enemy e:w.enemies)enemy(c,w,e,(int)(e.x-cameraX),(int)(e.y-cameraY),tick);
        for(World.Shot s:w.shots) {
            int sx=(int)(s.x-cameraX),sy=(int)(s.y-cameraY),color=s.hostile?0xFFFF9E99:s.magic?0xFFAFF1DF:0xFFE1CFAA;
            if(s.magic){c.fill(sx-3,sy-3,6,6,0x44A7DCCD);diamond(c,sx,sy,3,color);}else c.fill(sx-3,sy,7,1,color);
        }
        if(w.selected().weapon()&&w.actionCooldown>12&&!w.selected().equals(Content.Item.BOW)&&!w.selected().equals(Content.Item.STAFF)) {
            int px=(int)(w.x-cameraX),py=(int)(w.y-cameraY),dir=w.facingLeft?-1:1;
            for(int i=0;i<9;i++) {double a=(i-4)*.25;int ax=(int)(px+Math.cos(a)*29*dir),ay=(int)(py+Math.sin(a)*29);c.fill(ax,ay,3,3,0xCCF9E6B5);}
        }
        for(World.Particle p:w.particles) {
            int sx=(int)(p.x-cameraX),sy=(int)(p.y-cameraY);
            if(p.lootItem!=null) {
                if(p.life>5)center(c,m.text("popup.loot",Map.of("count",p.lootAmount,"item",itemName(m,p.lootItem))),sx,sy,p.color,1);
            }else if(p.healed) {
                if(p.life>5)center(c,m.text("popup.healed"),sx,sy,p.color,1);
            }else if(p.text==null)c.fill(sx,sy,2,2,p.color);
            else if(p.life>5)center(c,p.text,sx,sy,p.color,1);
        }
        if(deep>.2) {
            // Visible darkness around the explorer; lanterns and crystals illuminate local tile details.
            int px=(int)(w.x-cameraX),py=(int)(w.y-cameraY);
            for(int a=0;a<width;a+=12)for(int b=0;b<224;b+=12) {
                double distance=Math.hypot((a-px)*.65,b-py);
                int alpha=(int)(Math.max(0,Math.min(150,(distance-42)*1.6))*deep);
                if(alpha>0)c.fill(a,b,12,12,alpha<<24|0x080F20);
            }
        }
        for(int i=0;i<12;i++) {
            double drift=tick*(.1+(i%3)*.04);
            int px=Math.floorMod(hash(i,6)+(int)drift-(int)(cameraX*.8),width),py=Math.floorMod(hash(i,7)-(int)(tick*.12),210);
            if(i%3==0)c.fill(px,py,1,2,0x88DCE9BA);
        }
    }
    private void tile(SceneCanvas c,World w,int tx,int ty,int sx,int sy,int t,int tick) {
        if(t==AIR)return;
        if(art!=null) {
            if(solid(t)&&t!=PLANK) {
                c.fill(sx,sy,T,T,t==STONE||t==BEDROCK?0xFF704838:0xFF985020);
                BiomeArt bank=terrain(w,tx,ty);
                if(bank==null)art.ground(c,tx,ty,sx,sy,t==GRASS||t==SNOW||t==EMBER,t==STONE||t==BEDROCK||t==COPPER||t==IRON||t==CRYSTAL);
                else c.drawRegion(t==GRASS||t==SNOW||t==EMBER?bank.surface:bank.variations[Math.floorMod(hash(tx,ty),bank.variations.length)],
                        0,0,16,16,sx,sy,T,T,SceneDraw.plain());
                if(t==COPPER||t==IRON||t==CRYSTAL) {
                    // Resources are creator materials, over the original AIZ rock faces.
                    diamond(c,sx+6,sy+6,3,t==COPPER?0xFFFFB840:t==IRON?0xFFD8E8FF:0xFF40FFE0);
                    c.fill(sx+5,sy+3,1,3,0xFFFFFFFF);
                }
                return;
            }
            if(t==LOG){c.drawRegion(art.trunk,0,0,16,16,sx+2,sy,8,T,SceneDraw.plain());return;}
            if(t==LEAVES&&Biome.at(w,tx,ty)!=Biome.ANGEL_ISLAND) {
                int color=Biome.at(w,tx,ty).color;
                c.fill(sx,sy,T,T,shade(color,.75));
                if(w.tile(tx,ty-1)!=LEAVES) {
                    c.fill(sx,sy,T,4,0xFFDA6028);c.fill(sx+2,sy+1,2,2,0xFFFFD888);
                    c.fill(sx+8,sy+2,2,2,0xFFFFD888);
                }
                c.fill(sx+3,sy+7,4,2,shade(color,.95));return;
            }
            if(t==LEAVES) {
                // Map each surviving foliage cell to the palm crown; mining edits remain visible.
                int root=tx;
                for(int a=-3;a<=3;a++)for(int b=-2;b<=2;b++)if(w.tile(tx+a,ty+b)==LOG&&w.tile(tx+a,ty+b-1)!=LOG)root=tx+a;
                int top=ty;
                for(int b=-2;b<=2;b++)if(w.tile(root,ty+b)==LOG&&w.tile(root,ty+b-1)!=LOG)top=ty+b;
                int col=Math.max(0,Math.min(6,tx-root+3)),row=Math.max(0,Math.min(4,ty-top+2));
                c.drawRegion(art.canopy,col*9,row*18,9,18,sx,sy,T,T,SceneDraw.plain());return;
            }
            if(t==CHEST){art.sprite(c,art.monitor,0,sx+6,sy+12,.6f,false);return;}
            if(t==SHRINE){art.sprite(c,art.starpost,0,sx+6,sy+12,.65f,false);art.sprite(c,art.emerald,(tx/20)%7,sx+6,sy-10,1.2f,false);return;}
            if(t==BUSH){c.draw(art.canopy,sx-1,sy-2,SceneDraw.plain().withScale(.24f));return;}
        }

        int color=World.color(t),h=hash(tx,ty);
        if(solid(t)) {
            c.fill(sx,sy,T,T,color);c.fill(sx,sy+T-2,T,2,shade(color,.73));c.fill(sx+T-1,sy,1,T,shade(color,.8));
            for(int n=0;n<3;n++) {
                int a=1+Math.floorMod(h>>(n*4),9),b=2+Math.floorMod(h>>(n*5+3),7);
                c.fill(sx+a,sy+b,2,1,shade(color,n%2==0?1.13:.82));
            }
            if(!solid(w.tile(tx,ty-1))) {
                c.fill(sx,sy,T,2,shade(color,1.12));
                if(t==GRASS||t==SNOW||t==EMBER){c.fill(sx,sy,T,3,t==GRASS?0xFF90B574:t==SNOW?0xFFDFE8E5:0xFFE09271);c.fill(sx+2,sy-2,1,3,t==GRASS?0xFFB2C98C:shade(color,1.1));}
            }
            if(t==COPPER||t==IRON||t==CRYSTAL) {
                c.fill(sx+3,sy+2,4,3,t==COPPER?0xFFE1AD86:t==IRON?0xFFD0DADB:0xFFB4F2E4);
                c.fill(sx+7,sy+7,3,2,shade(color,1.17));
                if(t==CRYSTAL&&((tick/18+tx+ty)%5==0))c.fill(sx+4,sy+2,1,3,0xFFFFFFFF);
            }
            if(t==PLANK)for(int b=3;b<12;b+=4)c.fill(sx,sy+b,12,1,shade(color,.7));
        }else switch(t) {
            case LOG -> {c.fill(sx+3,sy,6,12,color);c.fill(sx+4,sy,2,12,0xFFB39466);c.fill(sx+8,sy,1,12,0xFF634A38);c.fill(sx+3,sy+Math.floorMod(h,10),3,1,0xFF6E543D);}
            case LEAVES -> {
                color=tx<88?0xFF5D8E6D:tx<170?0xFF83AEB3:0xFFAA7C70;
                c.fill(sx,sy,12,12,color);
                if(w.tile(tx,ty-1)!=LEAVES)c.fill(sx,sy,12,2,shade(color,1.22));
                if(w.tile(tx,ty+1)!=LEAVES)c.fill(sx,sy+10,12,2,shade(color,.72));
                c.fill(sx+2,sy+2,4,2,shade(color,1.12));c.fill(sx+7,sy+7,3,2,shade(color,.84));
                if(Math.floorMod(h,4)==0)c.fill(sx+5,sy+6,2,2,tx<88?0xFFECC28B:tx<170?0xFFDCEBE8:0xFFE8B99A);
            }
            case PLATFORM -> {c.fill(sx,sy,12,3,0xFFB69B72);c.fill(sx,sy+3,2,3,0xFF705B42);c.fill(sx+10,sy+3,2,3,0xFF705B42);}
            case TORCH -> {c.fill(sx+5,sy+4,2,8,0xFFA58259);glow(c,sx+6,sy+2,0x10F7D596);c.fill(sx+3,sy-1,6,6,0xFFEBC68B);c.fill(sx+4,sy-2+(tick/7+tx)%2,4,4,0xFFF8E6B2);c.fill(sx+2,sy-2,8,1,0xFF685E4C);}
            case BENCH -> {c.fill(sx-4,sy+3,20,3,0xFFBF9B68);c.fill(sx-2,sy+6,3,6,0xFF826844);c.fill(sx+11,sy+6,3,6,0xFF826844);c.fill(sx+4,sy,4,3,0xFFD3C3A1);}
            case FURNACE -> {c.fill(sx,sy+2,12,10,0xFF9A9088);c.fill(sx+1,sy,10,2,0xFFBBADA0);c.fill(sx+3,sy+6,6,6,0xFF3D3740);c.fill(sx+4,sy+8,4,3,0xFFF1AB77);c.fill(sx+5,sy+7,2,4,0xFFFFD498);}
            case ANVIL -> {c.fill(sx-2,sy+2,16,3,0xFFBBCBCB);c.fill(sx+3,sy+5,6,4,0xFF748893);c.fill(sx,sy+9,12,3,0xFF97A9AE);}
            case SHRINE -> {c.fill(sx-8,sy+9,28,3,0xFF758E95);c.fill(sx-5,sy+6,22,3,0xFF98AEB0);c.fill(sx+1,sy-1,10,7,0xFF829B99);diamond(c,sx+6,sy-7,5,0xFFB2E6DA);glow(c,sx+6,sy-7,0x108FD6DA);}
            case CHEST -> {c.fill(sx-1,sy+3,14,9,0xFF976B47);c.fill(sx-1,sy+3,14,3,0xFFDFC494);c.fill(sx+5,sy+5,2,4,0xFFFFE1A1);c.fill(sx+1,sy+7,2,5,0xFFBA9E72);c.fill(sx+9,sy+7,2,5,0xFFBA9E72);}
            case BUSH -> {disk(c,sx+6,sy+8,6,0xFF679B68);c.fill(sx+2,sy+6,2,2,0xFFDF94A4);c.fill(sx+8,sy+4,2,2,0xFFEDA2A7);c.fill(sx+6,sy+9,2,2,0xFFF5C2B2);}
            default -> { }
        }
    }
    private void enemy(SceneCanvas c,World w,World.Enemy e,int x,int y,int tick) {
        if(art!=null) {
            if(e.kind==3) {
                c.draw(art.ship.frame(5),x,y,SceneDraw.plain().withScale(.6f).withFlipX(w.enemyFlip(e)));
                c.draw(art.ship.frame(e.hit>0?2:0),x,y-10,SceneDraw.plain().withScale(.6f).withFlipX(w.enemyFlip(e)));
                if(e.hit>0)c.fill(x-12,y-18,24,30,0x44FFFFFF);
            }else {
                SceneSpriteSet set=enemyArt.sprites[e.kind];
                int frame=enemyArt.frame(e,tick);
                art.sprite(c,set,frame,x,y+6,.6f,w.enemyFlip(e));
                if(e.type()==EnemyType.ORBINAUT)for(int n=0;n<4;n++) {
                    double angle=e.timer*.035+n*Math.PI/2;
                    art.sprite(c,set,1,x+(float)(Math.cos(angle)*11),y+6+(float)(Math.sin(angle)*11),.6f,false);
                }
            }
            if(e.hp<e.maxHp){c.fill(x-11,y-24,22,2,INK);c.fill(x-11,y-24,22*e.hp/e.maxHp,2,GOLD);}
            return;
        }
        int color=e.hit>0?0xFFFFF7D8:e.kind==3?new int[]{0xFF92B693,0xFFA5CCD7,0xFFD79177}[Math.max(0,e.shrine)]:e.kind==1?0xFFB1ACD0:e.kind==2?0xFFA5C5C8:0xFF8EB9A3;
        if(e.kind==3) {
            glow(c,x,y,0x188CDDCF);diamond(c,x,y,19,shade(color,.62));diamond(c,x,y,13,color);
            for(int n=0;n<4;n++) {double a=tick*.02+n*Math.PI*.5;diamond(c,x+(int)(Math.cos(a)*25),y+(int)(Math.sin(a)*25),4,color);}
            c.fill(x-7,y-3,5,3,INK);c.fill(x+3,y-3,5,3,INK);c.fill(x-4,y-3,2,2,0xFFEEE9C4);c.fill(x+3,y-3,2,2,0xFFEEE9C4);
        }else if(e.kind==1) {
            int flap=(tick/7)%2*4;c.fill(x-5,y-4,10,9,color);c.fill(x-13,y-7+flap,8,4,color);c.fill(x+5,y-7+flap,8,4,color);
            c.fill(x-3,y-2,2,2,GOLD);c.fill(x+2,y-2,2,2,GOLD);
        }else {
            int bounce=e.vy<0?2:0;c.fill(x-7,y-4-bounce,14,10+bounce,color);c.fill(x-4,y-7-bounce,8,3,color);
            c.fill(x-4,y-4-bounce,3,2,shade(color,1.12));c.fill(x-4,y,2,2,INK);c.fill(x+3,y,2,2,INK);
        }
        if(e.hp<e.maxHp){c.fill(x-11,y-14,22,2,INK);c.fill(x-11,y-14,22*e.hp/e.maxHp,2,GOLD);}
    }
    private void disk(SceneCanvas c,int x,int y,int radius,int color) {
        for(int row=-radius;row<=radius;row++){int length=(int)Math.sqrt(radius*radius-row*row);c.fill(x-length,y+row,length*2+1,1,color);}
    }
    private void diamond(SceneCanvas c,int x,int y,int radius,int color) {
        for(int row=-radius;row<=radius;row++){int r=radius-Math.abs(row);c.fill(x-r,y+row,r*2+1,1,color);}
    }
    private void glow(SceneCanvas c,int x,int y,int color) {disk(c,x,y,24,color);disk(c,x,y,15,color);disk(c,x,y,8,color);}
    public void title(SceneCanvas c,int cursor,boolean saved,int tick,String statusKey,ModMessages m) {
        c.fill(0,0,c.width(),224,0x45202B38);
        String subtitle=fit(c,m.text("title.subtitle"),c.width()-16);
        center(c,subtitle,c.width()/2,ownFont(subtitle)?25:18,0xFFDFE8CC,1);
        center(c,"STARFALL",c.width()/2+2,44,0xFF213F48,4);
        center(c,"STARFALL",c.width()/2,42,0xFFF1D6A3,4);
        center(c,"F R O N T I E R",c.width()/2,77,0xFFBAE0CA,2);
        String[] choices={
                m.text(saved?"title.continue":"title.begin"),
                m.text("title.new_frontier"),
                m.text("title.field_guide"),
                m.text("title.return")
        };
        int maxW=0;
        for(String ch:choices)maxW=Math.max(maxW,width(c,ch));
        int boxW=Math.min(c.width()-20,Math.max(194,maxW+36));
        titleWidth=boxW;
        for(int i=0;i<4;i++) {
            String label=fit(c,choices[i],boxW-24);
            int rowY=106+i*19;
            int lh=lineHeight(c,label);
            int ty=ownFont(label)?rowY+5:rowY+Math.max(1,(18-lh)/2);
            if(i==cursor){box(c,c.width()/2-boxW/2,rowY,boxW,18);text(c,">",c.width()/2-boxW/2+9,rowY+6,GOLD);}
            center(c,label,c.width()/2,ty,i==cursor?GOLD:TEXT,1);
        }
        String tagline=fit(c,m.text("title.tagline"),c.width()-16);
        String footer=fit(c,statusKey==null||statusKey.isEmpty()?m.text("title.controls"):m.text(statusKey),c.width()-16);
        int tagY=ownFont(tagline)?192:186;
        int footY=ownFont(footer)?207:Math.min(206,223-lineHeight(c,footer));
        if(footY<=tagY+lineHeight(c,tagline))tagY=Math.max(182,footY-lineHeight(c,tagline)-1);
        center(c,tagline,c.width()/2,tagY,MINT,1);
        center(c,footer,c.width()/2,footY,TEXT,1);
    }
    private int barTop=182,trackerHeight=30;
    private final com.openggf.mods.ui.FocusRegions shortcuts=new com.openggf.mods.ui.FocusRegions();
    String hudHit(SceneMouse mouse,int width) {
        if(!mouse.inside())return null;
        if(mouse.over(width-170,7,162,trackerHeight))return "JOURNAL";
        return shortcuts.hit(mouse.x(),mouse.y());
    }
    boolean overBar(SceneMouse mouse,int width) {
        return mouse.over((width-240)/2,barTop,240,28);
    }
    private void footer(SceneCanvas c,String hints,int room,int y,boolean pixel) {
        ToIntFunction<String> measure=pixel?font::width:c::textWidth;
        String[] parts=hints.split("  +",4);
        String[] pages={"INVENTORY","CRAFT","JOURNAL","MAP"};
        var hits=new ArrayList<com.openggf.mods.ui.FocusRegions.Region>();
        int gap=9,free=room-(parts.length-1)*gap,x=8;
        int total=0;
        for(String part:parts)total+=measure.applyAsInt(part);
        int top=barTop+28;
        for(int i=0;i<parts.length;i++) {
            String label=total<=free?parts[i]:fit(parts[i],free/parts.length,measure);
            int w=measure.applyAsInt(label);
            if(w>0) {
                if(pixel)font.draw(c,label,x,y,MUTED,1);
                else c.text(label,x,y,MUTED);
                int left=i==0?x:x-(gap-gap/2);
                int right=x+w+(i+1==parts.length?0:gap/2);
                hits.add(new FocusRegions.Region(pages[i],left,top,right-left,224-top,true));
            }
            x+=w+gap;
        }
        shortcuts.replace(hits);
    }
    public void hud(SceneCanvas c,World w,String status,int tick,boolean targeting,double cameraX,double cameraY,ModMessages m) {
        String vitLabel=m.text("hud.vitality");
        String hpText=w.hp+" / "+w.maxHp;
        int vitTextH=lineHeight(c,vitLabel);
        int vitH=ownFont(vitLabel)?26:Math.max(26,vitTextH+13);
        int vitW=Math.min(144,Math.max(126,width(c,vitLabel)+width(c,hpText)+22));
        box(c,8,7,vitW,vitH);
        text(c,fit(c,vitLabel,vitW-width(c,hpText)-18),14,ownFont(vitLabel)?12:9,MUTED);
        text(c,hpText,8+vitW-width(c,hpText)-6,ownFont(vitLabel)?12:9+Math.max(0,(vitTextH-6)/2),TEXT);
        int barW=vitW-16;
        int barY=ownFont(vitLabel)?23:7+vitH-10;
        c.fill(15,barY,barW,4,0xFF34434C);c.fill(15,barY,barW*w.hp/w.maxHp,4,0xFFDBA39D);
        c.fill(15,barY+6,barW,1,0xFF34434C);c.fill(15,barY+6,barW*w.mana/100,1,0xFF9ACDDA);

        int questW=162;
        int questX=c.width()-questW-8;
        int midX=8+vitW+6;
        int midW=Math.max(120,questX-midX-6);
        String biomeStr=biomeLabel(m,w);
        int depth=Math.max(0,(int)w.y/T-w.surface((int)w.x/T));
        String statusLine=w.sheltered()
                ?m.text("hud.sheltered_depth",Map.of("depth",depth))
                :m.text("hud.day_depth",Map.of("day",1+w.ticks/21600,"depth",depth));
        int midH=ownFont(biomeStr)&&ownFont(statusLine)?26:Math.max(26,lineHeight(c,biomeStr)+lineHeight(c,statusLine)+6);
        box(c,midX,7,midW,midH);
        text(c,fit(c,biomeStr,midW-12),midX+6,ownFont(biomeStr)?12:9,TEXT);
        text(c,fit(c,statusLine,midW-12),midX+6,ownFont(biomeStr)&&ownFont(statusLine)?23:9+lineHeight(c,biomeStr)+1,MUTED);

        String qHead=w.quest<7?m.text("hud.quest_progress",Map.of("current",w.quest+1,"total",7)):m.text("hud.starlight_restored");
        String qBody=w.quest<7?questName(m,w.quest):m.text("hud.keep_exploring");
        int qH=ownFont(qHead)&&ownFont(qBody)?30:Math.max(30,lineHeight(c,qHead)+lineHeight(c,qBody)+6);
        trackerHeight=qH;
        box(c,questX,7,questW,qH);
        text(c,fit(c,qHead,questW-14),questX+8,ownFont(qHead)?12:9,GOLD);
        text(c,fit(c,qBody,questW-14),questX+8,ownFont(qHead)&&ownFont(qBody)?23:9+lineHeight(c,qHead)+1,TEXT);

        String hints=m.text("hud.hints");
        String item=itemName(m,w.selected());
        boolean pixelHints=ownFont(hints);
        boolean bottomOwn=pixelHints&&ownFont(item);
        int bottomH=Math.max(pixelHints?6:c.textHeight(hints),lineHeight(c,item));
        int hotbarY=bottomOwn?182:Math.min(182,222-bottomH-29);
        barTop=hotbarY;
        int start=(c.width()-240)/2;
        for(int i=0;i<8;i++) {
            c.fill(start+i*30+2,hotbarY,28,28,i==w.slot?GOLD:EDGE);c.fill(start+i*30+3,hotbarY+1,26,26,INK);
            icon(c,w.hotbar[i],start+i*30+16,hotbarY+13,1);text(c,""+(i+1),start+i*30+5,hotbarY+2,MUTED);
            int n=w.count(w.hotbar[i]);if(!w.hotbar[i].unique())text(c,""+n,start+i*30+5,hotbarY+20,n==0?0xFFB27678:TEXT);
        }
        if(w.noticeTicks>0) {
            String notice=noticeText(m,w.noticeData);
            if(!notice.isEmpty()) {
                int maxNoticeW=c.width()-28;
                List<String> lines=wrap(c,notice,maxNoticeW,m.languageTag());
                if(lines.size()>2)lines=List.of(lines.get(0),fit(c,lines.get(1),maxNoticeW));
                int nlW=0;for(String l:lines)nlW=Math.max(nlW,width(c,l));
                int lh=lineHeight(c,notice);
                int nBoxW=Math.min(c.width()-12,nlW+16);
                int nBoxH=ownFont(notice)&&lines.size()==1?14:lines.size()*lh+6;
                int nBoxY=ownFont(notice)&&lines.size()==1?hotbarY-19:Math.max(44,hotbarY-nBoxH-3);
                box(c,(c.width()-nBoxW)/2,nBoxY,nBoxW,nBoxH);
                for(int i=0;i<lines.size();i++) {
                    center(c,lines.get(i),c.width()/2,nBoxY+(ownFont(notice)?4:3)+i*lh,TEXT,1);
                }
            }
        }
        int bottomY=bottomOwn?214:Math.min(214,223-bottomH);
        int itemW=Math.min(c.width()/3,width(c,item));
        String itemFit=fit(c,item,c.width()/3);
        int hintsMaxW=Math.max(80,c.width()-width(c,itemFit)-24);
        footer(c,hints,hintsMaxW,bottomY,pixelHints);
        text(c,itemFit,c.width()-width(c,itemFit)-8,bottomY,GOLD);
        if(targeting) {
            int tx=(int)(w.aimX*T-cameraX),ty=(int)(w.aimY*T-cameraY),color=w.reachable(w.aimX,w.aimY)?0xFFDFD5B0:0xFFBC797D;
            c.fill(tx,ty,4,1,color);c.fill(tx,ty,1,4,color);c.fill(tx+8,ty,4,1,color);c.fill(tx+11,ty,1,4,color);
            c.fill(tx,ty+11,4,1,color);c.fill(tx,ty+8,1,4,color);c.fill(tx+8,ty+11,4,1,color);c.fill(tx+11,ty+8,1,4,color);
            if(w.mining>0){c.fill(tx,ty+14,12,2,INK);c.fill(tx,ty+14,Math.min(12,w.mining/2),2,GOLD);}
        }
        int topHudBottom=7+Math.max(vitH,Math.max(midH,qH));
        for(World.Enemy e:w.enemies)if(e.kind==3) {
            String bossName=m.text("boss.sentinel."+Math.max(0,Math.min(2,e.shrine)));
            int bossW=Math.min(c.width()-20,Math.max(220,width(c,bossName)+24));
            int bossH=ownFont(bossName)?22:Math.max(22,lineHeight(c,bossName)+11);
            int bossY=Math.max(42,topHudBottom+4);
            box(c,c.width()/2-bossW/2,bossY,bossW,bossH);
            center(c,fit(c,bossName,bossW-16),c.width()/2,bossY+(ownFont(bossName)?4:3),GOLD,1);
            int hpW=bossW-16;
            c.fill(c.width()/2-hpW/2,bossY+bossH-7,hpW,3,INK);
            c.fill(c.width()/2-hpW/2,bossY+bossH-7,hpW*e.hp/e.maxHp,3,0xFFDBA39D);
        }
    }
    private int overlay(SceneCanvas c,String title,ModMessages m,int y,int h) {
        c.fill(0,0,c.width(),224,0xAA0C1826);
        box(c,30,y,468,h);
        String close=m.text("ui.close");
        int closeW=width(c,close);
        int titleH=Math.max(lineHeight(c,title),lineHeight(c,close));
        text(c,fit(c,title,444-closeW-12),42,y+(ownFont(title)?9:5),GOLD);
        text(c,close,486-closeW,y+(ownFont(close)?9:5),MUTED);
        return y+(ownFont(title)&&ownFont(close)?23:titleH+9);
    }
    private final FocusRegions workshop=new FocusRegions();
    String workshopHit(SceneMouse mouse) {
        return mouse.inside()&&mouse.leftPressed()?workshop.hit(mouse.x(),mouse.y()):null;
    }
    public void crafting(SceneCanvas c,World w,int selected,ModMessages m) {
        var targets=new ArrayList<FocusRegions.Region>();
        String title=m.text("craft.title");
        boolean compact=ownFont(title)&&ownFont(itemName(m,w.content.recipes.get(selected).item()));
        int boxY=compact?30:14,boxH=compact?175:198;
        int bodyTop=overlay(c,title,m,boxY,boxH);
        int listBottom=boxY+boxH-20;
        int sampleH=lineHeight(c,itemName(m,w.content.recipes.get(selected).item()));
        int rowH=compact?13:Math.max(15,sampleH+2);
        int visible=Math.max(4,Math.min(10,(listBottom-bodyTop)/rowH));
        int top=Math.max(0,Math.min(w.content.recipes.size()-visible,selected-visible/2));
        for(int i=0;i<visible;i++) {
            int n=top+i;var r=w.content.recipes.get(n);
            int ry=bodyTop+i*rowH;
            targets.add(new FocusRegions.Region(Integer.toString(n),39,ry,208,rowH-1,true));
            if(n==selected)c.fill(39,ry,208,rowH-1,0xFF3B5059);
            icon(c,r.item(),47,ry+rowH/2,1);
            String name=itemName(m,r.item());
            int ty=ownFont(name)?ry+3:ry+Math.max(0,(rowH-lineHeight(c,name))/2);
            text(c,fit(c,name,176),59,ty,w.canCraft(r)?MINT:MUTED);
            if(w.canCraft(r))text(c,"+",237,ry+Math.max(2,(rowH-6)/2),GOLD);
        }
        c.fill(255,bodyTop,1,listBottom-bodyTop,EDGE);
        var r=w.content.recipes.get(selected);
        int rightX=265,rightW=222;
        icon(c,r.item(),376,bodyTop+(compact?16:11),compact?3:2);
        String selName=itemName(m,r.item());
        int cy=bodyTop+(compact?43:22);
        center(c,fit(c,selName,rightW),376,cy,GOLD,1);
        cy+=lineHeight(c,selName)+(compact?7:1);
        List<String> descLines=wrap(c,recipeDesc(m,r),rightW,m.languageTag());
        int descStep=lineHeight(c,recipeDesc(m,r))+(compact?3:0);
        int maxDesc=compact?2:(descStep>=19?1:2);
        for(int i=0;i<Math.min(maxDesc,descLines.size());i++) {
            text(c,descLines.get(i),rightX,cy,TEXT);
            cy+=descStep;
        }
        String stationLine=m.text("craft.station",Map.of("station",stationName(m,r.station())));
        text(c,fit(c,stationLine,rightW),rightX,cy,w.nearStation(r.station())?MINT:0xFFD4A19D);
        cy+=lineHeight(c,stationLine)+(compact?6:1);
        int btnH=compact?18:Math.max(18,lineHeight(c,m.text("craft.missing"))+2);
        int btnY=listBottom-btnH;
        for(int i=0;i<r.costs().size();i++) {
            var cost=r.costs().get(i);
            String line=m.text("craft.cost",Map.of("item",itemName(m,cost.item()),"have",w.count(cost.item()),"need",cost.count()));
            int lh=lineHeight(c,line);
            if(cy+lh>btnY)break;
            text(c,fit(c,line,rightW),rightX,cy,w.count(cost.item())>=cost.count()?TEXT:0xFFD4A19D);
            cy+=lh+(compact?5:0);
        }
        String btnText=w.canCraft(r)?m.text("craft.action",Map.of("count",r.count())):m.text("craft.missing");
        targets.add(new FocusRegions.Region("craft",266,btnY,220,btnH,true));
        workshop.replace(targets);
        box(c,266,btnY,220,btnH);
        center(c,fit(c,btnText,208),376,btnY+(ownFont(btnText)?6:Math.max(1,(btnH-lineHeight(c,btnText))/2)),w.canCraft(r)?MINT:MUTED,1);
        String hint=m.text("craft.hint");
        text(c,fit(c,hint,444),42,boxY+boxH-(ownFont(hint)?15:Math.max(14,lineHeight(c,hint)+3)),MUTED);
        c.fill(250,bodyTop+(selected*Math.max(1,listBottom-bodyTop-10)/w.content.recipes.size()),2,8,GOLD);
    }
    public void inventory(SceneCanvas c,World w,int selected,ModMessages m) {
        String title=m.text("inventory.title");
        Content.Item sel=Content.Item.values()[selected];
        String selName=itemName(m,sel);
        boolean compact=ownFont(title)&&ownFont(selName);
        int boxY=compact?30:10,boxH=compact?175:206;
        int bodyTop=overlay(c,title,m,boxY,boxH);
        int gridTop=compact?55:bodyTop+2;
        int rowStep=compact?28:26;
        int cellH=compact?25:23;
        inventoryTop=gridTop;inventoryStep=rowStep;inventoryHeight=cellH;
        for(int i=0;i<Content.Item.values().length;i++) {
            Content.Item item=Content.Item.values()[i];int x=51+i%8*53,y=gridTop+i/8*rowStep;
            c.fill(x,y,49,cellH,i==selected?GOLD:EDGE);c.fill(x+1,y+1,47,cellH-2,w.count(item)>0?0xFF293E4C:INK);
            icon(c,item,x+12,y+cellH/2,1);text(c,""+w.count(item),x+24,y+cellH/2-2,w.count(item)>0?TEXT:MUTED);
        }
        int footTop=gridTop+4*rowStep+(compact?6:3);
        String slotHint=m.text("inventory.slot",Map.of("slot",w.slot+1));
        String healHint=m.text("inventory.use_food");
        String assignBtn=m.text("inventory.assign");
        text(c,fit(c,selName,195),42,footTop,sel.color);
        text(c,fit(c,healHint,230),250,footTop,MUTED);
        int row2Y=footTop+Math.max(compact?14:16,Math.max(lineHeight(c,selName),lineHeight(c,healHint))+2);
        text(c,fit(c,slotHint,195),42,row2Y,MUTED);
        int btnH=compact?16:Math.max(16,lineHeight(c,assignBtn)+4);
        int btnY=Math.min(boxY+boxH-btnH-4,row2Y-2);
        assignY=btnY;assignHeight=btnH;
        box(c,250,btnY,236,btnH);
        center(c,fit(c,assignBtn,224),368,btnY+(ownFont(assignBtn)?5:Math.max(1,(btnH-lineHeight(c,assignBtn))/2)),MINT,1);
    }
    public int journal(SceneCanvas c,World w,int requestedPage,ModMessages m) {
        String title=m.text("journal.title");
        boolean compact=ownFont(title)&&ownFont(questText(m,0));
        int boxY=compact?30:12,boxH=compact?175:202;
        int bodyTop=overlay(c,title,m,boxY,boxH);
        if(w.won) {
            String win=m.text("journal.victory");
            int winH=ownFont(win)?16:lineHeight(c,win)+4;
            c.fill(32,bodyTop-2,464,winH,0xFF466558);
            center(c,fit(c,win,450),264,bodyTop+(ownFont(win)?3:0),0xFFFFE4AE,1);
            bodyTop+=winH+2;
        }
        String stats=m.text("journal.stats",Map.of("sentinels",Integer.bitCount(w.wardens),"built",w.blocksPlaced,"foes",w.kills));
        int footerH=lineHeight(c,stats);
        int footerY=boxY+boxH-footerH-(compact?8:5);
        int availH=footerY-bodyTop-4;

        // Paginate quests based on measured line heights
        List<int[]> pages=new ArrayList<>();
        int q=0;
        while(q<7) {
            int start=q,used=0;
            while(q<7) {
                String qn=(q+1)+". "+questName(m,q);
                List<String> qt=wrap(c,questText(m,q),424,m.languageTag());
                int blockH=compact?18:(lineHeight(c,qn)+qt.size()*lineHeight(c,questText(m,q))+5);
                if(q>start&&used+blockH>availH)break;
                used+=blockH;
                q++;
            }
            pages.add(new int[]{start,q});
        }
        int page=requestedPage;
        if(page<0) {
            page=0;
            for(int p=0;p<pages.size();p++)if(w.quest>=pages.get(p)[0]&&w.quest<pages.get(p)[1]){page=p;break;}
        }
        page=Math.max(0,Math.min(pages.size()-1,page));
        int[] range=pages.get(page);
        int y=bodyTop;
        for(int i=range[0];i<range[1];i++) {
            String qn=(i+1)+". "+questName(m,i);
            List<String> qt=wrap(c,questText(m,i),424,m.languageTag());
            text(c,i<w.quest?"+":i==w.quest?">":".",44,y+(compact?0:Math.max(0,(lineHeight(c,qn)-6)/2)),i<w.quest?MINT:GOLD);
            text(c,fit(c,qn,424),56,y,i<=w.quest?GOLD:MUTED);
            y+=compact?9:lineHeight(c,qn)+1;
            for(String line:qt) {
                text(c,line,56,y,i==w.quest?TEXT:MUTED);
                y+=compact?9:lineHeight(c,line);
            }
            if(!compact)y+=4;
        }
        String pageLabel=pages.size()>1?m.text("ui.page",Map.of("page",page+1,"total",pages.size())):"";
        int pageW=pageLabel.isEmpty()?0:width(c,pageLabel)+10;
        text(c,fit(c,stats,444-pageW),42,footerY,MINT);
        if(!pageLabel.isEmpty())text(c,pageLabel,486-width(c,pageLabel),footerY,GOLD);
        return page;
    }
    public void map(SceneCanvas c,World w,int centerX,int centerY,ModMessages m) {
        c.fill(0,0,c.width(),224,0xEE132331);
        String title=m.text("map.title");
        String close=m.text("map.close");
        text(c,fit(c,title,c.width()-width(c,close)-30),12,ownFont(title)?10:4,GOLD);
        text(c,close,c.width()-width(c,close)-12,ownFont(close)?10:4,MUTED);
        double scale=1.8;int left=33,top=52,columns=256,rows=82;
        int startX=Math.max(0,Math.min(w.width-columns,centerX-columns/2));
        int startY=Math.max(0,Math.min(w.height-rows,centerY-rows/2));
        String sub=m.text("map.subtitle",Map.of("width",w.width,"height",w.height));
        text(c,fit(c,sub,461),33,ownFont(sub)?24:19,MINT);
        for(int px=0;px<461;px++)c.fill(left+px,36,1,8,w.surfaceBiome(px*w.width/461).color);
        c.fill(left+(int)(w.x/T*461/w.width),34,2,12,TEXT);
        c.fill(left,top,461,148,0xFF132331);
        for(int dy=0;dy<rows;dy++)for(int dx=0;dx<columns;dx++) {
            int tx=startX+dx,ty=startY+dy;
            if(w.seen[ty*w.width+tx]>0||ty<w.surface(tx)) {
                int t=w.tile(tx,ty);c.fill(left+(int)(dx*scale),top+(int)(dy*scale),2,2,
                        t==AIR?shade(Biome.at(w,tx,ty).sky,.65):solid(t)&&t!=PLANK?Biome.at(w,tx,ty).color:World.color(t));
            }
        }
        for(int i=0;i<3;i++)if(w.shrineX[i]>=startX&&w.shrineX[i]<startX+columns
                &&w.shrineY[i]>=startY&&w.shrineY[i]<startY+rows
                &&w.seen[(w.shrineY[i]-1)*w.width+w.shrineX[i]]>0)
            diamond(c,left+(int)((w.shrineX[i]-startX)*scale),top+(int)((w.shrineY[i]-startY)*scale),3,(w.wardens&(1<<i))!=0?MINT:GOLD);
        if(w.campTileX()>=startX&&w.campTileX()<startX+columns&&w.campTileY()>=startY&&w.campTileY()<startY+rows)
            diamond(c,left+(int)((w.campTileX()-startX)*scale),top+(int)((w.campTileY()-startY)*scale),3,MINT);
        if(w.x/T>=startX&&w.x/T<startX+columns&&w.y/T>=startY&&w.y/T<startY+rows)
            c.fill(left+(int)((w.x/T-startX)*scale)-1,top+(int)((w.y/T-startY)*scale)-2,3,5,TEXT);
        String legend=fit(c,m.text("map.legend"),c.width()-16);
        center(c,legend,c.width()/2,ownFont(legend)?211:Math.min(208,223-lineHeight(c,legend)),MUTED,1);
    }
    public void pause(SceneCanvas c,int cursor,ModMessages m) {
        c.fill(0,0,c.width(),224,0xAA132331);
        String title=m.text("pause.title");
        String[] choices={
                m.text("pause.resume"),m.text("pause.backpack"),m.text("pause.crafting"),
                m.text("pause.journal"),m.text("pause.map"),m.text("pause.recall"),
                m.text("pause.guide"),m.text("pause.save_title")
        };
        boolean compact=ownFont(title);
        int maxW=width(c,title);
        for(String ch:choices){if(!ownFont(ch))compact=false;maxW=Math.max(maxW,width(c,ch));}
        int boxW=Math.min(c.width()-20,Math.max(224,maxW+36));
        int boxY=compact?25:10,boxH=compact?170:204;
        int rowStep=compact?17:20,rowH=compact?15:18;
        int listTop=compact?46:34;
        pauseTop=listTop;pauseStep=rowStep;pauseHeight=rowH;pauseWidth=boxW-16;
        box(c,c.width()/2-boxW/2,boxY,boxW,boxH);
        center(c,fit(c,title,boxW-16),c.width()/2,compact?33:14,GOLD,1);
        for(int i=0;i<choices.length;i++) {
            String label=fit(c,choices[i],boxW-20);
            int ry=listTop+i*rowStep;
            if(i==cursor)c.fill(c.width()/2-boxW/2+8,ry,boxW-16,rowH,0xFF3B5059);
            int ty=compact?ry+4:ry+Math.max(0,(rowH-lineHeight(c,label))/2);
            center(c,label,c.width()/2,ty,i==cursor?GOLD:TEXT,1);
        }
    }
    public int help(SceneCanvas c,int requestedPage,ModMessages m) {
        String title=m.text("help.title");
        String[] raw=new String[12];
        boolean compact=ownFont(title);
        for(int i=0;i<12;i++){raw[i]=m.text("help.line."+i);if(!ownFont(raw[i]))compact=false;}
        String footer=m.text("help.autosave");
        if(!ownFont(footer))compact=false;
        int boxY=compact?30:12,boxH=compact?175:202;
        int bodyTop=overlay(c,title,m,boxY,boxH);
        int footH=lineHeight(c,footer);
        int footerY=boxY+boxH-footH-(compact?8:5);
        int availH=footerY-bodyTop-4;

        record Line(String text,int color,int h){}
        List<Line> flat=new ArrayList<>();
        for(int i=0;i<12;i++) {
            int color=i<6?TEXT:MUTED;
            List<String> wrapped=wrap(c,raw[i],444,m.languageTag());
            int lh=compact?11:lineHeight(c,raw[i])+1;
            for(String s:wrapped)flat.add(new Line(s,color,lh));
        }
        List<int[]> pages=new ArrayList<>();
        int idx=0;
        while(idx<flat.size()) {
            int start=idx,used=0;
            while(idx<flat.size()) {
                int h=flat.get(idx).h();
                if(idx>start&&used+h>availH)break;
                used+=h;
                idx++;
            }
            pages.add(new int[]{start,idx});
        }
        int page=Math.max(0,Math.min(pages.size()-1,requestedPage));
        int[] range=pages.get(page);
        int y=bodyTop;
        for(int i=range[0];i<range[1];i++) {
            Line l=flat.get(i);
            text(c,l.text(),42,y,l.color());
            y+=l.h();
        }
        String pageLabel=pages.size()>1?m.text("ui.page",Map.of("page",page+1,"total",pages.size())):"";
        int pageW=pageLabel.isEmpty()?0:width(c,pageLabel)+10;
        text(c,fit(c,footer,444-pageW),42,footerY,MINT);
        if(!pageLabel.isEmpty())text(c,pageLabel,486-width(c,pageLabel),footerY,GOLD);
        return page;
    }
    public void confirmNew(SceneCanvas c,WorldSize selected,boolean replacing,ModMessages m) {
        c.fill(0,0,c.width(),224,0xAA142332);box(c,42,30,444,175);
        String heading=m.text("new.title");
        String prompt=m.text(replacing?"new.replace_warning":"new.choose_size");
        center(c,fit(c,heading,420),c.width()/2,ownFont(heading)?40:34,GOLD,1);
        center(c,fit(c,prompt,420),c.width()/2,ownFont(prompt)?57:50,TEXT,1);
        WorldSize[] sizes=WorldSize.values();
        for(int i=0;i<sizes.length;i++) {
            int y=74+i*24;WorldSize size=sizes[i];boolean active=size==selected;
            if(active)box(c,60,y,408,22);
            String label=(active?"> ":"  ")+sizeName(m,size);
            String tiles=m.text("new.tiles",Map.of("width",size.width,"height",World.H));
            int tilesW=width(c,tiles);
            text(c,fit(c,label,380-tilesW),72,ownFont(label)?y+7:y+Math.max(1,(22-lineHeight(c,label))/2),active?GOLD:TEXT);
            text(c,tiles,456-tilesW,ownFont(tiles)?y+7:y+Math.max(1,(22-lineHeight(c,tiles))/2),active?MINT:MUTED);
        }
        String note=fit(c,m.text("new.scale_note"),420);
        center(c,note,c.width()/2,ownFont(note)?150:148,MINT,1);
        String begin=m.text("new.begin");
        int btnW=Math.min(408,Math.max(180,width(c,begin)+28));
        beginWidth=btnW;
        box(c,c.width()/2-btnW/2,168,btnW,19);
        center(c,fit(c,begin,btnW-12),c.width()/2,ownFont(begin)?174:168+Math.max(1,(19-lineHeight(c,begin))/2),GOLD,1);
        String controls=fit(c,m.text("new.controls"),420);
        center(c,controls,c.width()/2,ownFont(controls)?194:Math.min(191,203-lineHeight(c,controls)),MUTED,1);
    }
    public void icon(SceneCanvas c,Content.Item i,int x,int y,int scale) {
        int color=i.color;
        if(art!=null&&(i==Content.Item.GEL||i==Content.Item.CRYSTAL||i==Content.Item.RELIC||i==Content.Item.SIGIL)) {
            SceneSpriteSet set=i==Content.Item.GEL?art.ring:art.emerald;
            SceneSprite sprite=set.frame(i==Content.Item.GEL?0:i==Content.Item.RELIC?0:i==Content.Item.SIGIL?1:4);
            float size=10f*scale/Math.max(sprite.width(),sprite.height());
            art.sprite(c,set,i==Content.Item.GEL?0:i==Content.Item.RELIC?0:i==Content.Item.SIGIL?1:4,x,y+5*scale,size,false);return;
        }
        if(i.tool()||i.weapon()) {
            for(int n=-4;n<=4;n++)c.fill(x+n*scale,y-n*scale,scale,scale,0xFFB29164);
            if(i==Content.Item.BOW){for(int n=-4;n<=4;n++)c.fill(x+(Math.abs(n)/2)*scale,y+n*scale,scale,scale,color);c.fill(x,y-4*scale,scale,8*scale,TEXT);}
            else if(i==Content.Item.STAFF)diamond(c,x+3*scale,y-3*scale,3*scale,color);
            else if(i==Content.Item.AXE){c.fill(x+scale,y-5*scale,5*scale,5*scale,color);c.fill(x+3*scale,y-5*scale,3*scale,scale,TEXT);}
            else if(i.weapon()) {
                for(int n=-1;n<6;n++){c.fill(x+n*scale,y-n*scale,2*scale,scale,color);}
                c.fill(x-3*scale,y-scale,5*scale,scale,GOLD);c.fill(x-scale,y-3*scale,scale,5*scale,GOLD);
            }else{c.fill(x-3*scale,y-4*scale,9*scale,2*scale,color);c.fill(x+5*scale,y-2*scale,scale,2*scale,color);}
        }else if(i==Content.Item.BENCH) {
            c.fill(x-5*scale,y-scale,10*scale,2*scale,color);c.fill(x-4*scale,y+scale,2*scale,4*scale,color);c.fill(x+3*scale,y+scale,2*scale,4*scale,color);
        }else if(i==Content.Item.FURNACE) {
            c.fill(x-4*scale,y-4*scale,8*scale,9*scale,0xFFA9A299);c.fill(x-2*scale,y,4*scale,4*scale,INK);c.fill(x-scale,y+scale,2*scale,3*scale,GOLD);
        }else if(i==Content.Item.ANVIL) {
            c.fill(x-5*scale,y-3*scale,10*scale,3*scale,color);c.fill(x-2*scale,y,4*scale,3*scale,color);c.fill(x-4*scale,y+3*scale,8*scale,scale,color);
        }else if(i==Content.Item.ARMOR) {
            c.fill(x-4*scale,y-3*scale,8*scale,7*scale,color);c.fill(x-6*scale,y-4*scale,3*scale,3*scale,color);c.fill(x+3*scale,y-4*scale,3*scale,3*scale,color);c.fill(x-scale,y-3*scale,2*scale,2*scale,INK);
        }else if(i==Content.Item.ARROW) {
            c.fill(x-5*scale,y,10*scale,scale,color);diamond(c,x+4*scale,y,2*scale,TEXT);c.fill(x-5*scale,y-2*scale,2*scale,5*scale,color);
        }else if(i==Content.Item.POTION) {
            c.fill(x-2*scale,y-5*scale,4*scale,2*scale,GOLD);c.fill(x-scale,y-3*scale,2*scale,2*scale,TEXT);c.fill(x-3*scale,y-scale,6*scale,6*scale,color);c.fill(x-2*scale,y,scale,3*scale,TEXT);
        }else if(i==Content.Item.HEART) {
            disk(c,x-2*scale,y-2*scale,3*scale,color);disk(c,x+2*scale,y-2*scale,3*scale,color);diamond(c,x,y+scale,4*scale,color);c.fill(x-3*scale,y-3*scale,2*scale,scale,TEXT);
        }else if(i==Content.Item.WALL) {
            c.fill(x-5*scale,y-4*scale,10*scale,8*scale,color);for(int n=-2;n<=2;n+=2)c.fill(x-5*scale,y+n*scale,10*scale,scale,shade(color,.7));
        }else if(i==Content.Item.TORCH){c.fill(x-scale,y-scale,2*scale,6*scale,0xFFB29164);diamond(c,x,y-3*scale,3*scale,color);}
        else if(i==Content.Item.CRYSTAL||i==Content.Item.RELIC||i==Content.Item.SIGIL||i==Content.Item.BEACON||i==Content.Item.HEART) {
            diamond(c,x,y,5*scale,color);c.fill(x-scale,y-3*scale,scale,3*scale,TEXT);
        }else if(i==Content.Item.BERRY||i==Content.Item.GEL||i==Content.Item.POTION||i==Content.Item.ACORN) {
            disk(c,x,y,4*scale,color);c.fill(x-scale,y-3*scale,2*scale,scale,TEXT);c.fill(x,y-5*scale,scale,2*scale,MINT);
        }else {c.fill(x-4*scale,y-3*scale,8*scale,7*scale,color);c.fill(x-3*scale,y-2*scale,6*scale,scale,shade(color,1.1));c.fill(x-3*scale,y+scale,6*scale,scale,shade(color,.7));}
    }
}
