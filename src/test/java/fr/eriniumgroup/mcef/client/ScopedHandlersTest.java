package fr.eriniumgroup.mcef.client;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ScopedHandlersTest {
 @Test void perPageAndLegacyGlobalNeverCross(){
    var h=new ScopedHandlers<String,String>();h.addGlobal("global");
    var a=h.add("a","A");var b=h.add("b","B");var a2=h.add("a","A2");
    assertEquals(List.of("A","A2","global"),h.snapshot("a"));assertEquals(List.of("B","global"),h.snapshot("b"));
    assertEquals(List.of("global"),h.snapshot("c"));a.close();a.close();assertEquals(List.of("A2","global"),h.snapshot("a"));
    h.clear("a");assertEquals(List.of("global"),h.snapshot("a"));assertEquals(List.of("B","global"),h.snapshot("b"));b.close();a2.close();
 }
}
