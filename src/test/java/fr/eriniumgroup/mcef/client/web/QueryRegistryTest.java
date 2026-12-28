package fr.eriniumgroup.mcef.client.web;

import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class QueryRegistryTest {
    private static final class Fixture implements AutoCloseable{
        final Queue<Runnable> queue=new ConcurrentLinkedQueue<>();
        final ScheduledThreadPoolExecutor timer=new ScheduledThreadPoolExecutor(1);
        final List<String> messages=new ArrayList<>();
        final QueryRegistry registry=new QueryRegistry(queue::add,timer,30_000,ex->{throw ex;});
        final QueryRegistry.Sink sink=new QueryRegistry.Sink(){
            public void success(String s){messages.add(s);}
            public void failure(int code,String s){messages.add(code+":"+s);}
        };
        void drain(){for(Runnable task;(task=queue.poll())!=null;)task.run();}
        public void close(){registry.close();drain();timer.shutdownNow();}
    }
    @Test void oneShotDeferredAndTerminal(){
        try(var f=new Fixture()){
            var q=f.registry.register(1,"request",false,f.sink);assertNotNull(q);
            int[] closed={0};q.onClosed(()->closed[0]++);
            assertTrue(q.success("actual reply"));assertFalse(q.success("duplicate"));assertEquals(List.of(),f.messages);
            f.drain();assertEquals(List.of("actual reply"),f.messages);assertEquals(1,closed[0]);assertEquals(0,f.registry.size());
        }
    }
    @Test void persistentUpdatesCancelSuppressesQueuedAndLate(){
        try(var f=new Fixture()){
            var q=f.registry.register(2,"subscribe",true,f.sink);int[] cleanup={0};q.onClosed(()->cleanup[0]++);
            assertTrue(q.success("one"));assertTrue(q.success("two"));f.drain();assertEquals(List.of("one","two"),f.messages);
            assertTrue(q.success("pending"));f.registry.cancel(2);assertFalse(q.success("late"));f.drain();
            assertEquals(List.of("one","two"),f.messages);assertEquals(1,cleanup[0]);assertEquals(0,f.registry.size());
        }
    }
    @Test void pageAndQueueBudgetsAndExplicitFailure(){
        try(var f=new Fixture()){
            var q=f.registry.register(0,"subscribe",true,f.sink);
            for(int i=0;i<QueryRegistry.MAX_QUEUED_UPDATES;i++)assertTrue(q.success("v"));
            assertFalse(q.success("overflow"));assertTrue(q.failure(422,"bad"));
            for(int i=1;i<QueryRegistry.MAX_PENDING;i++)assertNotNull(f.registry.register(i,"x",false,f.sink));
            assertNull(f.registry.register(100,"x",false,f.sink));assertNull(f.registry.register(101,"x".repeat(QueryRegistry.MAX_REQUEST_CHARS+1),false,f.sink));
            f.drain();assertEquals(QueryRegistry.MAX_QUEUED_UPDATES+1,f.messages.size());assertEquals("422:bad",f.messages.get(f.messages.size()-1));
            f.registry.close();assertNull(f.registry.register(200,"x",false,f.sink));assertEquals(0,f.registry.size());
        }
    }
}
