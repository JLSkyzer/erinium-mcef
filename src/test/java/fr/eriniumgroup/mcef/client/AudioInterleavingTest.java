package fr.eriniumgroup.mcef.client;
import org.cef.browser.CefBrowser;
import org.cef.handler.CefAudioHandlerAdapter;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class AudioInterleavingTest{
    @Test void oldHandlerStillReceivesOnlyChannelZero(){
        var values=new java.util.concurrent.atomic.AtomicReference<float[]>();
        var handler=new CefAudioHandlerAdapter(){
            @Override public void onAudioStreamPacket(CefBrowser b,float[] data,int frames,long pts){assertEquals(3,frames);assertEquals(17,pts);values.set(data);}
        };
        handler.onAudioStreamPacketInterleaved(null,new float[]{1,10,2,20,3,30},3,2,17);
        assertArrayEquals(new float[]{1,2,3},values.get());
        values.set(null);handler.onAudioStreamPacketInterleaved(null,new float[]{1,2},3,2,17);
        assertNull(values.get());
    }
}
