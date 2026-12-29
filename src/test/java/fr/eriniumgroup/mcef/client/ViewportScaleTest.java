package fr.eriniumgroup.mcef.client;
import java.awt.Rectangle;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ViewportScaleTest{
 @Test void viewportAndClicksShareDips(){
   var v=new ViewportScale(1920,1080,2);
   assertEquals(960,v.viewWidth());assertEquals(540,v.viewHeight());
   assertEquals(480,v.x(960));assertEquals(270,v.y(540));
   assertEquals(new Rectangle(20,40,44,50),v.popup(new Rectangle(10,20,22,25),44,50));
   var odd=new ViewportScale(1919,1079,1.5);
   assertEquals(1280,odd.viewWidth());assertEquals(1279,odd.x(1918));
   assertThrows(IllegalArgumentException.class,()->new ViewportScale(0,1080,2));
 }
}
