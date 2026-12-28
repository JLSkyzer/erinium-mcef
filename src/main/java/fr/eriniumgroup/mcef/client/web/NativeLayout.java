package fr.eriniumgroup.mcef.client.web;

import com.google.gson.*;
import java.util.*;

/** A bounded whole-page CSS geometry snapshot. Coordinates are CSS viewport pixels, not device pixels. */
public record NativeLayout(long revision,double viewportWidth,double viewportHeight,List<Element> elements,boolean truncated){
    public static final int MAX_ELEMENTS=96;
    private static final double MAX_COORD=10_000_000;
    public enum Layer { BEHIND, FRONT }
    public record Rect(double x,double y,double width,double height){
        public Rect{finite(x);finite(y);finite(width);finite(height);if(width<0||height<0)throw new IllegalArgumentException("negative size");}
        public boolean empty(){return width<=0||height<=0;}
        public boolean contains(double px,double py){return !empty()&&px>=x&&py>=y&&px<x+width&&py<y+height;}
        public Rect intersect(Rect other){double l=Math.max(x,other.x),t=Math.max(y,other.y),r=Math.min(x+width,other.x+other.width),b=Math.min(y+height,other.y+other.height);return new Rect(l,t,Math.max(0,r-l),Math.max(0,b-t));}
        public Rect scale(double sx,double sy){return new Rect(x*sx,y*sy,width*sx,height*sy);}
    }
    public record Element(String key,String kind,Layer layer,Rect bounds,Rect clip,boolean interactive,Map<String,String> attributes){
        public Element{if(key==null||key.isBlank()||key.length()>96||kind==null||kind.isBlank()||kind.length()>48)throw new IllegalArgumentException("native element identity");Objects.requireNonNull(layer);Objects.requireNonNull(bounds);Objects.requireNonNull(clip);clip=clip.intersect(bounds);attributes=Map.copyOf(attributes);if(attributes.size()>6||attributes.entrySet().stream().anyMatch(e->!ATTRS.contains(e.getKey())||e.getValue().length()>256))throw new IllegalArgumentException("native element attributes");}
        public Element scale(double sx,double sy){return new Element(key,kind,layer,bounds.scale(sx,sy),clip.scale(sx,sy),interactive,attributes);}
    }
    private static final Set<String> ATTRS=Set.of("id","index","uuid","structure","rotate","data-mcef-key");
    private static void finite(double v){if(!Double.isFinite(v)||Math.abs(v)>MAX_COORD)throw new IllegalArgumentException("coordinate outside bounds");}
    public NativeLayout(long revision,double viewportWidth,double viewportHeight,List<Element> elements){this(revision,viewportWidth,viewportHeight,elements,false);}
    public NativeLayout{
        finite(viewportWidth);finite(viewportHeight);if(revision<1||revision>9_007_199_254_740_991L||viewportWidth<1||viewportHeight<1||viewportWidth>32768||viewportHeight>32768||elements.size()>MAX_ELEMENTS)throw new IllegalArgumentException("layout limits");
        var viewport=new Rect(0,0,viewportWidth,viewportHeight);var keys=new HashSet<String>();var copy=new ArrayList<Element>();
        for(var e:elements){if(!keys.add(e.key()))throw new IllegalArgumentException("duplicate native key");var clip=e.clip().intersect(viewport);if(!clip.empty())copy.add(new Element(e.key(),e.kind(),e.layer(),e.bounds(),clip,e.interactive(),e.attributes()));}
        elements=List.copyOf(copy);
    }
    /** Project both unclipped bounds and clipped hit area through the same screen transform. */
    public List<Element> projected(int guiWidth,int guiHeight){if(guiWidth<=0||guiHeight<=0)return List.of();double sx=guiWidth/viewportWidth,sy=guiHeight/viewportHeight;var out=new ArrayList<Element>();for(var e:elements){try{out.add(e.scale(sx,sy));}catch(IllegalArgumentException ignored){/* impossible-to-render extreme geometry is omitted */}}return List.copyOf(out);}
    /** Later entries on a layer draw last and win hits. Half-open edges avoid adjacent double hits. */
    public Optional<Element> hit(Layer layer,double x,double y){for(int i=elements.size()-1;i>=0;i--){var e=elements.get(i);if(e.layer()==layer&&e.interactive()&&e.clip().contains(x,y))return Optional.of(e);}return Optional.empty();}
    public static NativeLayout parse(JsonObject root){
        double v=num(root,"revision");if(v!=Math.rint(v)||v<1||v>9_007_199_254_740_991d)throw new IllegalArgumentException("revision");
        var rows=root.getAsJsonArray("elements");if(rows==null||rows.size()>MAX_ELEMENTS)throw new IllegalArgumentException("element limit");var out=new ArrayList<Element>();
        for(var row:rows){var e=row.getAsJsonObject();var attrs=new HashMap<String,String>();var a=e.getAsJsonObject("attributes");if(a!=null){if(a.size()>6)throw new IllegalArgumentException("attribute limit");for(var entry:a.entrySet())attrs.put(entry.getKey(),string(entry.getValue()));}
            var interactive=e.get("interactive");if(interactive==null||!interactive.isJsonPrimitive()||!interactive.getAsJsonPrimitive().isBoolean())throw new IllegalArgumentException("interactive flag");
            out.add(new Element(string(e.get("key")),string(e.get("kind")),Layer.valueOf(string(e.get("layer"))),rect(e.getAsJsonArray("bounds")),rect(e.getAsJsonArray("clip")),interactive.getAsBoolean(),attrs));}
        var truncated=root.get("truncated");if(truncated!=null&&(!truncated.isJsonPrimitive()||!truncated.getAsJsonPrimitive().isBoolean()))throw new IllegalArgumentException("truncated flag");return new NativeLayout((long)v,num(root,"viewportWidth"),num(root,"viewportHeight"),out,truncated!=null&&truncated.getAsBoolean());
    }
    private static String string(JsonElement e){if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isString())throw new IllegalArgumentException("expected string");return e.getAsString();}
    public static double num(JsonObject e,String key){return number(e.get(key));}
    private static double number(JsonElement e){if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException("expected number");double n=e.getAsDouble();if(!Double.isFinite(n))throw new IllegalArgumentException("non-finite number");return n;}
    private static Rect rect(JsonArray a){if(a==null||a.size()!=4)throw new IllegalArgumentException("rect shape");return new Rect(number(a.get(0)),number(a.get(1)),number(a.get(2)),number(a.get(3)));}
}
