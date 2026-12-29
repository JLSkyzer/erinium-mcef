package fr.eriniumgroup.mcef.client;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class MouseClickTrackerTest {
 @Test void seriesHasMatchingReleaseAndResets(){var c=new MouseClickTracker();assertEquals(1,c.press(0,20,20,1));assertEquals(1,c.release(0));assertEquals(2,c.press(0,22,21,200_000_001));assertEquals(2,c.release(0));assertEquals(3,c.press(0,22,21,300_000_001));assertEquals(3,c.release(0));assertEquals(1,c.press(0,40,40,400_000_001));assertEquals(1,c.release(0));assertEquals(1,c.press(0,40,40,1_000_000_001));assertEquals(1,c.release(0));assertEquals(1,c.press(1,40,40,1_100_000_001));assertEquals(0,c.release(0));assertEquals(1,c.release(1));assertEquals(0,c.press(5,0,0,1));}
}
