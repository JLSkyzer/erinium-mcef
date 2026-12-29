package fr.eriniumgroup.mcef.client.web;

import fr.eriniumgroup.mcef.client.MCEF;
import fr.eriniumgroup.mcef.client.MCEFBrowser;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefMessageRouter;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefMessageRouterHandlerAdapter;

/**
 * Per-browser JavaScript query routing. Only the owning local namespace may invoke Java.
 * The owner receives queries on the Minecraft client thread, after the CEF callback returns.
 */
public final class WebBridge {
    private static final Logger LOG=LogManager.getLogger("erinium-mcef");
    private static final int MAX_PAGES=128;
    private static final Map<CefBrowser,Page> PAGES=new ConcurrentHashMap<>();
    private static final Set<CefBrowser> RELOAD_ON_PACK=ConcurrentHashMap.newKeySet();
    private static final Set<CefBrowser> RELOAD_ON_RESUME=ConcurrentHashMap.newKeySet();
    private static final ScheduledThreadPoolExecutor TIMER=new ScheduledThreadPoolExecutor(1,r->{Thread t=new Thread(r,"MCEF-query-timeout");t.setDaemon(true);return t;});
    static {TIMER.setRemoveOnCancelPolicy(true);}
    private static CefMessageRouter router;
    private record Page(ModPages mod,Consumer<WebQuery> listener,boolean persistent,QueryRegistry registry){}
    private WebBridge(){}
    private static void defer(Runnable action){Minecraft.getInstance().tell(action);}
    private static void error(RuntimeException ex){LOG.warn("MCEF query handler failed: {}",ex.getClass().getSimpleName());}

    /** Legacy listener: sends an empty acknowledgement only after the owner has handled the request. */
    public static MCEFBrowser open(ModPages mod,String path,boolean transparent,Consumer<String> listener){
        Objects.requireNonNull(listener);return openQueries(mod,path,transparent,q->{listener.accept(q.request());q.success("");},false);
    }
    /** One-shot async response: the returned stage is not blocked on the client thread. */
    public static MCEFBrowser openAsync(ModPages mod,String path,boolean transparent,Function<String,? extends CompletionStage<String>> listener){
        Objects.requireNonNull(listener);
        return openQueries(mod,path,transparent,q->{
            var work=Objects.requireNonNull(listener.apply(q.request()));
            work.whenComplete((response,failure)->{if(failure==null)q.success(response);else{LOG.warn("MCEF async request failed: {}",failure.getClass().getSimpleName());q.failure(500,"request failed");}});
        },false);
    }
    /** Explicitly opt in to persistent subscriptions and their close callbacks. Called on Minecraft's client thread. */
    public static MCEFBrowser openQueries(ModPages mod,String path,boolean transparent,Consumer<WebQuery> listener,boolean persistent){
        return openQueries(mod,path,transparent,listener,persistent,b->{});
    }
    /** Configure browser-specific handlers before native creation, so the first navigation cannot race the registration. */
    public static MCEFBrowser openQueries(ModPages mod,String path,boolean transparent,Consumer<WebQuery> listener,boolean persistent,Consumer<MCEFBrowser> configure){
        Objects.requireNonNull(mod);Objects.requireNonNull(listener);
        if(PAGES.size()>=MAX_PAGES)throw new IllegalStateException("MCEF managed page limit");
        install();
        MCEFBrowser browser=new MCEFBrowser(MCEF.getClient(),mod.url(path),transparent);
        browser.setCloseAllowed();
        // Install routing BEFORE native creation; initial page scripts may query immediately.
        Page page=new Page(mod,listener,persistent,new QueryRegistry(WebBridge::defer,TIMER,30_000,WebBridge::error));
        PAGES.put(browser,page);
        try{Objects.requireNonNull(configure).accept(browser);browser.createImmediately();return browser;}
        catch(RuntimeException|LinkageError failure){browserClosed(browser);try{browser.close();}catch(RuntimeException|LinkageError cleanup){failure.addSuppressed(cleanup);}throw failure;}
    }
    public static boolean isManaged(CefBrowser browser){return browser!=null&&PAGES.containsKey(browser);}
    public static void close(MCEFBrowser browser){browserClosed(browser);browser.close();}
    /** Immediate close or native lifecycle callback; idempotent and safe on CEF's thread. */
    public static void browserClosed(CefBrowser browser){if(browser==null)return;RELOAD_ON_PACK.remove(browser);RELOAD_ON_RESUME.remove(browser);Page page=PAGES.remove(browser);if(page!=null)page.registry().close();}
    /** Opt-in only: by default resource reloads never discard a page's form/state. */
    public static void reloadOnResourcePack(CefBrowser browser,boolean enabled){if(browser==null||!PAGES.containsKey(browser))return;if(enabled)RELOAD_ON_PACK.add(browser);else RELOAD_ON_PACK.remove(browser);}
    public static void reloadNamespace(String namespace){Objects.requireNonNull(namespace);defer(()->PAGES.forEach((browser,page)->{if(page.mod().namespace().equals(namespace)&&page.mod().owns(browser.getURL()))reloadManaged(browser);}));}
    public static void resourcesReloaded(){defer(()->{for(CefBrowser browser:List.copyOf(RELOAD_ON_PACK)){Page page=PAGES.get(browser);if(page!=null&&page.mod().owns(browser.getURL()))reloadManaged(browser);}});}

    private static void reloadManaged(CefBrowser browser){
        Page page=PAGES.get(browser);if(page==null||!page.mod().owns(browser.getURL()))return;
        if(browser instanceof MCEFBrowser b){if(b.isPageClosed())return;if(b.isSuspended()){RELOAD_ON_RESUME.add(browser);return;}}
        RELOAD_ON_RESUME.remove(browser);browser.reloadIgnoreCache();
    }
    public static void browserResumed(CefBrowser browser){if(RELOAD_ON_RESUME.remove(browser))defer(()->reloadManaged(browser));}
    /** Renderer context terminated: pending requests are cancelled, while browser ownership remains. */
    public static void contextClosed(CefBrowser browser){Page page=browser==null?null:PAGES.get(browser);if(page!=null)page.registry().cancelAll();}
    public static void shutdown(){for(CefBrowser browser:List.copyOf(PAGES.keySet()))browserClosed(browser);router=null;}
    private static void install(){
        if(router==null){router=CefMessageRouter.create(new Handler());MCEF.getClient().getHandle().addMessageRouter(router);}
    }
    private static final class Handler extends CefMessageRouterHandlerAdapter {
        @Override public boolean onQuery(CefBrowser browser,CefFrame frame,long queryId,String request,boolean persistent,CefQueryCallback callback){
            Page page=browser==null?null:PAGES.get(browser);if(page==null)return false;
            if(browser instanceof MCEFBrowser b&&b.isSuspended()){callback.failure(409,"page suspended");return true;}
            if(frame==null||!page.mod().owns(frame.getURL())){callback.failure(403,"page refused");return true;}
            if(request==null||request.length()>QueryRegistry.MAX_REQUEST_CHARS){callback.failure(413,"request exceeds limit");return true;}
            if(persistent&&!page.persistent()){callback.failure(400,"persistent queries not enabled");return true;}
            var query=page.registry().register(queryId,request,persistent,new QueryRegistry.Sink(){
                public void success(String value){callback.success(value);}
                public void failure(int code,String message){callback.failure(code,message);}
            });
            if(query==null){callback.failure(429,"page query limit");return true;}
            // tell, never execute: closing a browser from inside its native callback can abort the JVM.
            defer(()->{
                if(PAGES.get(browser)!=page||!query.isActive())return;
                if(browser instanceof MCEFBrowser b&&b.isSuspended()){query.failure(409,"page suspended");return;}
                try{
                    if(!page.mod().owns(browser.getURL())){query.failure(403,"page refused");return;}
                    page.listener().accept(query);
                }catch(RuntimeException ex){error(ex);query.failure(500,"request failed");}
            });
            return true;
        }
        @Override public void onQueryCanceled(CefBrowser browser,CefFrame frame,long queryId){
            Page page=browser==null?null:PAGES.get(browser);if(page!=null)page.registry().cancel(queryId);
        }
    }
}
