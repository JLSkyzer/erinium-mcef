package fr.eriniumgroup.mcef.client.web;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Bounded, per-page request lifecycle, independent from JNI for deterministic tests. */
final class QueryRegistry {
    static final int MAX_PENDING=64,MAX_REQUEST_CHARS=65_536,MAX_RESPONSE_CHARS=262_144,MAX_QUEUED_UPDATES=16;
    interface Sink {void success(String response);void failure(int code,String message);}
    private final Map<Long,Pending> queries=new ConcurrentHashMap<>();
    private final Executor defer;
    private final ScheduledExecutorService timer;
    private final long timeoutMillis;
    private final Consumer<RuntimeException> errors;
    private boolean closed;
    QueryRegistry(Executor defer,ScheduledExecutorService timer,long timeoutMillis,Consumer<RuntimeException> errors){
        this.defer=Objects.requireNonNull(defer);this.timer=Objects.requireNonNull(timer);
        this.timeoutMillis=timeoutMillis;this.errors=Objects.requireNonNull(errors);
        if(timeoutMillis<1)throw new IllegalArgumentException("Invalid timeout");
    }
    synchronized Pending register(long id,String request,boolean persistent,Sink sink){
        if(closed||queries.size()>=MAX_PENDING||queries.containsKey(id)||request==null||request.length()>MAX_REQUEST_CHARS)return null;
        Pending next=new Pending(id,request,persistent,Objects.requireNonNull(sink));
        queries.put(id,next);
        if(!persistent){
            try{next.setTimer(timer.schedule(()->next.failure(408,"query timed out"),timeoutMillis,TimeUnit.MILLISECONDS));}
            catch(RejectedExecutionException error){next.cancel();return null;}
        }
        return next;
    }
    void cancel(long id){Pending q=queries.get(id);if(q!=null)q.cancel();}
    void cancelAll(){
        List<Pending> copy;
        synchronized(this){copy=List.copyOf(queries.values());}
        for(Pending p:copy)p.cancel();
    }
    void close(){
        List<Pending> copy;
        synchronized(this){closed=true;copy=List.copyOf(queries.values());}
        for(Pending p:copy)p.cancel();
    }
    int size(){return queries.size();}
    private void safe(Runnable task){try{task.run();}catch(RuntimeException ex){errors.accept(ex);}}
    final class Pending implements WebQuery {
        private final long id;
        private final String request;
        private final boolean persistent;
        private Sink sink;
        private ScheduledFuture<?> timerTask;
        private int queued;
        private boolean terminalQueued,closed;
        private final List<Runnable> completion=new ArrayList<>();
        private Pending(long id,String request,boolean persistent,Sink sink){this.id=id;this.request=request;this.persistent=persistent;this.sink=sink;}
        private synchronized void setTimer(ScheduledFuture<?> task){if(closed)task.cancel(false);else timerTask=task;}
        @Override public String request(){return request;}
        @Override public boolean persistent(){return persistent;}
        @Override public synchronized boolean isActive(){return !closed&&!terminalQueued;}
        @Override public boolean success(String response){
            if(response==null||response.length()>MAX_RESPONSE_CHARS)return failure(413,"response exceeds limit");
            return enqueue(!persistent,0,response);
        }
        @Override public boolean failure(int code,String message){
            if(code<=0)code=500;if(message==null)message="query failed";
            if(message.length()>4096)message="query failed";
            return enqueue(true,code,message);
        }
        private synchronized boolean enqueue(boolean terminal,int error,String text){
            if(closed||terminalQueued||(!terminal&&queued>=MAX_QUEUED_UPDATES))return false;
            if(terminal)terminalQueued=true;
            queued++;
            // Caller-provided queue must defer, never invoke inline inside CEF onQuery.
            try{defer.execute(()->deliver(terminal,error,text));}
            catch(RuntimeException ex){cancel();errors.accept(ex);return false;}
            return true;
        }
        private void deliver(boolean terminal,int error,String text){
            List<Runnable> done=List.of();Sink callback;
            synchronized(this){
                if(closed)return;
                queued--;
                callback=sink;
                if(terminal)done=finishLocked();
            }
            // CEF documents asynchronous callbacks and cancellation. Do not retain frame objects or hold Java locks across JNI.
            // Any cancellation already observed before dispatch clears the sink and prevents this delivery.
            try{if(error==0)callback.success(text);else callback.failure(error,text);}
            catch(RuntimeException ex){errors.accept(ex);if(!terminal)cancel();}
            finally{for(Runnable listener:done)safe(listener);}
        }
        private List<Runnable> finishLocked(){
            closed=true;sink=null;queries.remove(id,this);
            if(timerTask!=null)timerTask.cancel(false);timerTask=null;
            var callbacks=List.copyOf(completion);completion.clear();return callbacks;
        }
        void cancel(){
            List<Runnable> callbacks;
            synchronized(this){if(closed)return;callbacks=finishLocked();}
            for(Runnable listener:callbacks)defer.execute(()->safe(listener));
        }
        @Override public void onClosed(Runnable callback){
            Objects.requireNonNull(callback);
            synchronized(this){if(!closed){if(completion.size()>=8)throw new IllegalStateException("query close callback limit");completion.add(callback);return;}}
            defer.execute(()->safe(callback));
        }
    }
}
