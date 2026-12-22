package chaos;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.ui.*;
import java.text.BreakIterator;
import java.util.*;

/** Shared Chaos styling: navy/gold panels, severity colours and script-aware text. Draw-only helpers. */
public final class ChaosUi {
    private static final String COMPACT_GLYPHS="ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 .:-_/+=><!?%[]()*,'&;@$#";
    private ChaosUi() { }
    public static final int NAVY=0xF00C1A33,NAVY_DEEP=0xF8060E1E,EDGE=0xFF4F7FC8,GOLD=0xFFFFC94A,WHITE=0xFFFFFFFF,
            TEXT=0xFFDCE8F4,DIM=0xFF8CA6BE,CYAN=0xFF75DFFE,SHADOW=0xFF000000,GOOD=0xFF6CE07A,WARN=0xFFFFB13B,BAD=0xFFFF5A4E;

    /** Deferred localized message (ID + arguments) resolved at draw time so live language switches apply immediately. */
    public record Message(String id,Map<String,?> args,String fallback) {
        public Message {
            id=id==null?"":id;
            args=args==null?Map.of():Map.copyOf(args);
            fallback=fallback==null?"":fallback;
        }
        public static Message empty() {return new Message("",Map.of(),"");}
        public static Message of(String id,String fallback) {return new Message(id,Map.of(),fallback);}
        public static Message of(String id,Map<String,?> args,String fallback) {return new Message(id,args,fallback);}
        public static Message literal(String text) {return text==null || text.isEmpty()?empty():new Message("",Map.of(),text);}
        public boolean isEmpty() {return id.isEmpty() && fallback.isEmpty();}
        public String resolve(ModMessages messages) {
            if(isEmpty())return "";
            if(id.isEmpty() || messages==null)return fallback;
            String value=args.isEmpty()?messages.text(id):messages.text(id,args);
            return id.equals(value)?fallback:value;
        }
    }

    public static String msg(ModMessages messages,String id,String fallback) {
        return messages==null?fallback:messages.text(id);
    }
    public static String msg(ModMessages messages,String id,Map<String,?> args,String fallback) {
        return messages==null?fallback:messages.text(id,args);
    }
    public static String lang(ModMessages messages) {
        return messages==null?"en":messages.languageTag();
    }
    public static int severity(ChaosCatalog.Severity severity) {
        return switch(severity) {case ORDINARY->GOOD;case DISRUPTIVE->WARN;case MAJOR->BAD;};
    }
    public static int category(ChaosCatalog.Category category) {
        return switch(category) {case VISUAL->CYAN;case PHYSICS->0xFFC3A2FF;case DISPLACEMENT->0xFFFF8CC8;};
    }
    /** True when CompactFont can draw every character of {@code text} after {@link #safe}. */
    public static boolean compactSafe(String text) {
        if(text==null)return true;
        String s=safe(text);
        for(int i=0;i<s.length();i++) {
            char c=s.charAt(i);
            if(c>='a' && c<='z')c=(char)(c-32);
            if(COMPACT_GLYPHS.indexOf(c)<0)return false;
        }
        return true;
    }
    /** Rows from one line of {@link #tall} letters to the next. */
    public static final int TALL_LINE=15;
    /**
     * True for Arabic, Devanagari, Bengali and Thai, whose joined or stacked letters only the host draws. Every line's
     * {@code y} is the top of its 7-row capitals, whichever face draws it: {@link CompactFont}, {@link NameFont} for the
     * other letters that one lacks (accents reach 3 rows higher, tails 3 lower), or these, from 4 rows higher to 5 lower.
     */
    public static boolean tall(String text) {
        if(text==null)return false;
        for(int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if(c>=0x0590 && c<0x10A0 || Character.getType(c)==Character.FORMAT)return true;
        }
        return false;
    }
    /** Whether the player's language is written in {@link #tall(String) tall} letters. */
    public static boolean tall(ModMessages messages) {return tall(msg(messages,"hud.panel.title","CHAOS"));}
    /** Whether the line has Chinese, Japanese or Korean letters, which reach one row above and below the capitals. */
    public static boolean square(String text) {return text.chars().anyMatch(c->c>=0x2E80);}
    /** Width of one line that CompactFont does not draw. */
    public static int lineWidth(PixelCanvas canvas,String text) {
        if(!tall(text))return NameFont.width(text);
        return (canvas!=null?canvas:metricsCanvas()).textWidth(text);
    }
    /** CompactFont has no typographic dashes, curly quotes or multiplication sign. */
    public static String safe(String text) {
        var result=new StringBuilder(text.length());
        for(int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            switch(c) {
                case '–','—' -> result.append('-');
                case '‘','’','"','“','”' -> result.append('\'');
                case '×' -> result.append('X');
                case '…' -> result.append("...");
                default -> result.append(c);
            }
        }
        return result.toString();
    }
    /** True when CompactFont can draw every line of a multi-line block. */
    public static boolean allCompactSafe(List<String> lines) {
        for(String line:lines)if(!compactSafe(line))return false;
        return true;
    }
    public static List<String> wrap(String text,int width,int maxLines) {
        return wrap(null,text,width,maxLines,"en");
    }
    public static List<String> wrap(PixelCanvas canvas,String text,int width,int maxLines,String languageTag) {
        if(text==null || text.isEmpty() || maxLines<=0)return List.of();
        int maxW=Math.max(6,width);
        boolean allCompact=compactSafe(text);
        if(allCompact && isSpaceDelimited(languageTag)) {
            TextLayout.Metrics metrics=line->CompactFont.width(line,1);
            var lines=new ArrayList<>(TextLayout.wrap(safe(text),maxW,metrics));
            if(lines.size()>maxLines) {
                var kept=new ArrayList<>(lines.subList(0,maxLines));
                kept.set(maxLines-1,TextLayout.ellipsis(kept.get(maxLines-1)+" "+lines.get(maxLines),maxW,metrics));
                return kept;
            }
            return lines;
        }
        TextLayout.Metrics metrics=allCompact?line->CompactFont.width(safe(line),1):line->lineWidth(canvas,line);
        var locale=Locale.forLanguageTag(languageTag==null || languageTag.isBlank()?"en":languageTag);
        var lines=breakLines(text,maxW,locale,metrics);
        if(lines.size()>maxLines) {
            var kept=new ArrayList<>(lines.subList(0,maxLines));
            kept.set(maxLines-1,fitWithMetrics(kept.get(maxLines-1)+" "+lines.get(maxLines),maxW,locale,metrics));
            return kept;
        }
        return lines;
    }
    private static boolean isSpaceDelimited(String languageTag) {
        if(languageTag==null)return true;
        String low=languageTag.toLowerCase(Locale.ROOT);
        return !low.startsWith("ja") && !low.startsWith("zh") && !low.startsWith("th");
    }
    private static List<String> breakLines(String text,int maxWidth,Locale locale,TextLayout.Metrics metrics) {
        var out=new ArrayList<String>();
        for(String para:text.split("\n",-1)) {
            if(para.isEmpty()) {out.add("");continue;}
            if(metrics.width(para)<=maxWidth) {out.add(para);continue;}
            BreakIterator breaks=BreakIterator.getLineInstance(locale);
            breaks.setText(para);
            int lineStart=0,lastGood=-1,boundary=breaks.next();
            while(boundary!=BreakIterator.DONE) {
                String candidate=trimRight(para.substring(lineStart,boundary));
                if(metrics.width(candidate)<=maxWidth) {lastGood=boundary;boundary=breaks.next();}
                else if(lastGood>lineStart) {
                    out.add(trimRight(para.substring(lineStart,lastGood)));
                    lineStart=skipLeft(para,lastGood);lastGood=-1;
                    if(lineStart>=para.length())break;
                    if(boundary<=lineStart)boundary=breaks.following(lineStart);
                } else {
                    String piece=trimRight(para.substring(lineStart,boundary));
                    out.addAll(splitGrapheme(piece,maxWidth,locale,metrics));
                    lineStart=skipLeft(para,boundary);lastGood=-1;
                    if(lineStart>=para.length())break;
                    boundary=breaks.next();
                }
            }
            if(lineStart<para.length()) {
                String tail=trimRight(para.substring(lineStart));
                if(!tail.isEmpty())out.add(tail);
            }
        }
        return out;
    }
    private static List<String> splitGrapheme(String word,int maxWidth,Locale locale,TextLayout.Metrics metrics) {
        var out=new ArrayList<String>();
        BreakIterator chars=BreakIterator.getCharacterInstance(locale);
        chars.setText(word);
        int start=0,lastGood=0;
        for(int end=chars.next();end!=BreakIterator.DONE;end=chars.next()) {
            if(metrics.width(word.substring(start,end))<=maxWidth)lastGood=end;
            else {
                if(lastGood==start)lastGood=end;
                out.add(word.substring(start,lastGood));
                start=lastGood;
                if(metrics.width(word.substring(start,end))<=maxWidth)lastGood=end;
                else {out.add(word.substring(start,end));start=end;lastGood=end;}
            }
        }
        if(start<word.length())out.add(word.substring(start));
        return out;
    }
    private static String fitWithMetrics(String text,int maxWidth,Locale locale,TextLayout.Metrics metrics) {
        if(metrics.width(text)<=maxWidth)return text;
        String ell="...";int ellW=metrics.width(ell);
        if(ellW>maxWidth)return "";
        BreakIterator chars=BreakIterator.getCharacterInstance(locale);
        chars.setText(text);
        int best=0;
        for(int end=chars.next();end!=BreakIterator.DONE;end=chars.next()) {
            if(metrics.width(text.substring(0,end))+ellW<=maxWidth)best=end;
            else break;
        }
        return text.substring(0,best).stripTrailing()+ell;
    }
    private static String trimRight(String s) {int e=s.length();while(e>0 && s.charAt(e-1)==' ')e--;return s.substring(0,e);}
    private static int skipLeft(String s,int i) {while(i<s.length() && s.charAt(i)==' ')i++;return i;}
    public static String fit(String text,int width,int scale) {return fit(null,text,width,scale);}
    public static String fit(PixelCanvas canvas,String text,int width,int scale) {
        return fitLine(canvas,text,width,scale,!compactSafe(text));
    }
    /** Fits one line using a caller-chosen renderer so measurement matches the drawn font. */
    public static String fitLine(PixelCanvas canvas,String text,int width,int scale,boolean forceCanvas) {
        if(text==null || text.isEmpty() || width<=0)return "";
        if(!forceCanvas && compactSafe(text))return CompactFont.fit(safe(text),width,scale);
        return fitWithMetrics(text,width/scale,Locale.ROOT,line->lineWidth(canvas,line));
    }
    public static int width(String text,int scale) {return width(null,text,scale);}
    private static SceneCanvas metricsCanvas() {
        return new SceneCanvas() {
            @Override public int width() {return 0;}
            @Override public int height() {return 0;}
            @Override public void clear(int rgb) { }
            @Override public void fill(int x,int y,int w,int h,int argb) { }
            @Override public void draw(SceneImage image,float x,float y) { }
            @Override public void draw(SceneImage image,float x,float y,SceneDraw style) { }
            @Override public void draw(SceneSprite sprite,float x,float y,SceneDraw style) { }
            @Override public void drawRegion(SceneImage image,int sx,int sy,int sw,int sh,float dx,float dy,float dw,float dh,SceneDraw style) { }
            @Override public void text(String text,int x,int y,int argb) { }
            @Override public int textWidth(String text) {
                return new PixelCanvas() {
                    @Override public int width() {return 0;}
                    @Override public int height() {return 0;}
                    @Override public void fill(int x,int y,int w,int h,int argb) { }
                }.textWidth(text);
            }
            @Override public void clip(int x,int y,int w,int h) { }
            @Override public void unclip() { }
        };
    }
    public static int width(PixelCanvas canvas,String text,int scale) {
        if(text==null || text.isEmpty())return 0;
        if(compactSafe(text))return CompactFont.width(safe(text),scale);
        return tall(text)?lineWidth(canvas,text):lineWidth(canvas,text)*scale;
    }
    public static void text(PixelCanvas canvas,String text,int x,int y,int scale,int argb) {
        textLine(canvas,text,x,y,scale,argb,!compactSafe(text));
    }
    /** Draws one line using a caller-chosen renderer so multi-line blocks never alternate fonts. */
    public static void textLine(PixelCanvas canvas,String text,int x,int y,int scale,int argb,boolean forceCanvas) {
        if(text==null || text.isEmpty())return;
        if(!forceCanvas && compactSafe(text)) {
            CompactFont.shadowed(canvas,safe(text),x,y,scale,argb,alpha(SHADOW,argb>>>24));
            return;
        }
        if(!tall(text)) {
            nameLine(canvas,text,x+scale,y+scale,scale,alpha(SHADOW,argb>>>24));
            nameLine(canvas,text,x,y,scale,argb);
            return;
        }
        int cw=canvas.width();
        int availW=Math.max(0,cw-Math.max(0,x));
        if(availW<=0)return;
        String draw=fitWithMetrics(text,availW,Locale.ROOT,canvas::textWidth);
        if(draw.isEmpty())return;
        int clampedX=Math.clamp(x,0,Math.max(0,cw-canvas.textWidth(draw)));
        // The host's letters stand on row 14 of their line, and fill rows 3 to 18.
        canvas.text(draw,clampedX,Math.clamp(y-7,-3,canvas.height()-19),argb);
    }
    /** {@link NameFont} letters whose capitals start at {@code y}, as compact ones do; accents stand above it. */
    private static void nameLine(PixelCanvas canvas,String text,int x,int y,int scale,int argb) {
        NameFont.glyphs(text,0,7-NameFont.BASELINE,(rx,ry,w,h)->canvas.fill(x+rx*scale,y+ry*scale,w*scale,h*scale,argb));
    }
    public static void centred(PixelCanvas canvas,String text,int centre,int y,int scale,int argb) {
        centredLine(canvas,text,centre,y,scale,argb,!compactSafe(text));
    }
    /** Draws one centred line using a caller-chosen renderer so multi-line blocks never alternate fonts. */
    public static void centredLine(PixelCanvas canvas,String text,int centre,int y,int scale,int argb,boolean forceCanvas) {
        if(text==null || text.isEmpty())return;
        int w=!forceCanvas && compactSafe(text)?CompactFont.width(safe(text),scale):tall(text)?canvas.textWidth(text):NameFont.width(text)*scale;
        textLine(canvas,text,centre-w/2,y,scale,argb,forceCanvas);
    }
    public static void right(PixelCanvas canvas,String text,int right,int y,int scale,int argb) {
        text(canvas,text,right-width(canvas,text,scale),y,scale,argb);
    }
    /** Bevelled navy panel: light top/left edge, dark bottom/right edge, notched corners. */
    public static void panel(PixelCanvas canvas,int x,int y,int w,int h,int fill,int edge) {
        if(w<3 || h<3)return;
        canvas.fill(x,y,w,h,fill);
        canvas.fill(x+1,y,w-2,1,edge);canvas.fill(x,y+1,1,h-2,edge);
        int dark=mix(edge,0xFF000000,0.55);
        canvas.fill(x+1,y+h-1,w-2,1,dark);canvas.fill(x+w-1,y+1,1,h-2,dark);
    }
    public static void bar(PixelCanvas canvas,int x,int y,int w,int h,long value,long maximum,int background,int foreground) {
        if(w<=0 || h<=0)return;
        canvas.fill(x,y,w,h,background);
        int filled=maximum<=0?0:(int)(w*Math.clamp(value,0,maximum)/maximum);
        if(filled>0)canvas.fill(x,y,filled,h,foreground);
    }
    public static int alpha(int argb,int alpha) {return Math.clamp(alpha,0,255)<<24 | (argb&0xFFFFFF);}
    public static int fade(int argb,double amount) {return alpha(argb,(int)Math.round((argb>>>24)*Math.clamp(amount,0,1)));}
    public static int mix(int a,int b,double amount) {
        int result=0;
        for(int shift=0;shift<=24;shift+=8) {
            int x=(a>>>shift)&255,y=(b>>>shift)&255;
            result|=(int)Math.round(x+(y-x)*Math.clamp(amount,0,1))<<shift;
        }
        return result;
    }
    /** 0..1 triangle wave from a caller-owned logical clock; never a draw counter. */
    public static double pulse(long clock,int period) {
        int phase=(int)Math.floorMod(clock,(long)period);
        return 1-Math.abs(phase*2.0/period-1);
    }
    public static String seconds(long presentations) {return ((presentations+59)/60)+"S";}
}
