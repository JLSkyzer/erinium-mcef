package fr.eriniumgroup.mcef.client;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ByteRangeTest {
    @Test void boundedInclusiveOpenSuffixAndClamp(){
        var x=ByteRange.resolve("bytes=2-5",10).orElseThrow();assertEquals(4,x.length());assertEquals("bytes 2-5/10",x.header());
        assertEquals("bytes 2-9/10",ByteRange.resolve("bytes=2-",10).orElseThrow().header());
        assertEquals("bytes 7-9/10",ByteRange.resolve("bytes=-3",10).orElseThrow().header());
        assertEquals("bytes 0-9/10",ByteRange.resolve("bytes=-99",10).orElseThrow().header());
        assertEquals("bytes 1-9/10",ByteRange.resolve("bytes=1-999",10).orElseThrow().header());
    }
    @Test void invalidAndMultipleRangesNeverOverflow(){
        for(String bad:new String[]{"bytes=-","bytes=10-","bytes=9-1","bytes=1-2,4-5","bytes=-0","items=1-3","bytes=9999999999999999999-","garbage"})
            assertTrue(ByteRange.resolve(bad,10).isEmpty(),bad);
        assertTrue(ByteRange.resolve("bytes=0-",0).isEmpty());
    }
}
