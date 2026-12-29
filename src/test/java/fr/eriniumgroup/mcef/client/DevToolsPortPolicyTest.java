package fr.eriniumgroup.mcef.client;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DevToolsPortPolicyTest{
    @Test void devOnlyExplicitPort(){
        assertEquals(0,DevToolsPortPolicy.port(true,"9222"));
        assertEquals(0,DevToolsPortPolicy.port(false,null));
        assertEquals(0,DevToolsPortPolicy.port(false,"0"));
        assertEquals(0,DevToolsPortPolicy.port(false,"65536"));
        assertEquals(0,DevToolsPortPolicy.port(false,"127.0.0.1:9222"));
        assertEquals(9222,DevToolsPortPolicy.port(false,"9222"));
    }
}
