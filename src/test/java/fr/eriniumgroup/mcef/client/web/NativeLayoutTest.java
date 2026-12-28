package fr.eriniumgroup.mcef.client.web;
import com.google.gson.JsonParser;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class NativeLayoutTest {
 private static NativeLayout.Element row(String name,NativeLayout.Layer layer,NativeLayout.Rect bounds,NativeLayout.Rect clip){return new NativeLayout.Element(name,"eri-item",layer,bounds,clip,true,Map.of("id","minecraft:diamond"));}
 @Test void viewportAndAncestorClipsShareProjection(){var b=new NativeLayout.Rect(-10,20,50,80);var l=new NativeLayout(1,100,100,List.of(row("a",NativeLayout.Layer.FRONT,b,new NativeLayout.Rect(-5,30,30,30))));var p=l.projected(200,150).get(0);assertEquals(new NativeLayout.Rect(-20,30,100,120),p.bounds());assertEquals(new NativeLayout.Rect(0,45,50,45),p.clip());assertTrue(l.hit(NativeLayout.Layer.FRONT,0,30).isPresent());assertTrue(l.hit(NativeLayout.Layer.FRONT,25,30).isEmpty());}
 @Test void layerAndOrderAndDuplicate(){var b=new NativeLayout.Rect(0,0,10,10);var a=row("a",NativeLayout.Layer.FRONT,b,b);var c=row("c",NativeLayout.Layer.FRONT,b,b);var d=row("d",NativeLayout.Layer.BEHIND,b,b);var l=new NativeLayout(2,30,30,List.of(a,c,d));assertEquals("c",l.hit(NativeLayout.Layer.FRONT,1,1).orElseThrow().key());assertEquals("d",l.hit(NativeLayout.Layer.BEHIND,1,1).orElseThrow().key());assertThrows(IllegalArgumentException.class,()->new NativeLayout(2,30,30,List.of(a,a)));}
 @Test void rejectsBadNumbersAndStrings(){assertThrows(IllegalArgumentException.class,()->new NativeLayout.Rect(Double.NaN,0,3,3));assertThrows(IllegalArgumentException.class,()->new NativeLayout.Rect(0,0,-1,1));var json=JsonParser.parseString("{\"revision\":1.5,\"viewportWidth\":100,\"viewportHeight\":100,\"elements\":[]}").getAsJsonObject();assertThrows(IllegalArgumentException.class,()->NativeLayout.parse(json));json.addProperty("revision",1);json.addProperty("viewportWidth","100");assertThrows(IllegalArgumentException.class,()->NativeLayout.parse(json));}
 @Test void parseAndDropOutsideViewport(){var j=JsonParser.parseString("{\"revision\":4,\"viewportWidth\":100,\"viewportHeight\":100,\"elements\":[{\"key\":\"a\",\"kind\":\"eri-slot\",\"layer\":\"BEHIND\",\"bounds\":[110,0,10,10],\"clip\":[110,0,10,10],\"interactive\":true,\"attributes\":{\"index\":\"0\"}}]}").getAsJsonObject();assertTrue(NativeLayout.parse(j).elements().isEmpty());}
}
