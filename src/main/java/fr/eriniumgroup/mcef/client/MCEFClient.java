/*
 *     MCEF (Minecraft Chromium Embedded Framework)
 *     Copyright (C) 2023 CinemaMod Group
 *
 *     This library is free software; you can redistribute it and/or
 *     modify it under the terms of the GNU Lesser General Public
 *     License as published by the Free Software Foundation; either
 *     version 2.1 of the License, or (at your option) any later version.
 *
 *     This library is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 *     Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public
 *     License along with this library; if not, write to the Free Software
 *     Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301
 *     USA
 */

// Fichier de MCEF 2.1.6 (CinemaMod Group) modifié par Erinium en décembre 2026 : voir THIRD_PARTY.md.

package fr.eriniumgroup.mcef.client;

import fr.eriniumgroup.mcef.client.web.WebBridge;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.callback.*;
import org.cef.handler.*;
import org.cef.misc.BoolRef;
import org.cef.network.CefRequest;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Function;

/**
 * One native handler per category, explicitly multiplexed by browser.
 * Prefer scoped registrations; legacy global handlers continue to receive all browser events.
 */
public class MCEFClient implements CefLoadHandler,CefContextMenuHandler,CefDisplayHandler {
    public interface Registration extends AutoCloseable{void close();}
    private final CefClient handle;
    private final java.util.concurrent.ConcurrentHashMap<CefBrowser,CefAudioHandler> audioHandlers=new java.util.concurrent.ConcurrentHashMap<>();
    private final ScopedHandlers<CefBrowser,CefLoadHandler> loadHandlers=new ScopedHandlers<>();
    private final ScopedHandlers<CefBrowser,CefContextMenuHandler> menuHandlers=new ScopedHandlers<>();
    private final ScopedHandlers<CefBrowser,CefDisplayHandler> displayHandlers=new ScopedHandlers<>();
    private final ScopedHandlers<CefBrowser,CefLifeSpanHandler> lifeHandlers=new ScopedHandlers<>();
    private final ScopedHandlers<CefBrowser,CefRequestHandler> requestHandlers=new ScopedHandlers<>();

    public MCEFClient(CefClient cefClient){
        handle=cefClient;
        cefClient.addLoadHandler(this);cefClient.addContextMenuHandler(this);cefClient.addDisplayHandler(this);
        cefClient.addAudioHandler(new CefAudioHandlerAdapter(){
            @Override public boolean getAudioParameters(CefBrowser b,org.cef.misc.CefAudioParameters p){
                var handler=audioHandlers.get(b);try{return handler!=null&&handler.getAudioParameters(b,p);}catch(RuntimeException ex){error(ex);return false;}
            }
            @Override public void onAudioStreamStarted(CefBrowser b,org.cef.misc.CefAudioParameters p,int channels){
                var handler=audioHandlers.get(b);if(handler!=null)try{handler.onAudioStreamStarted(b,p,channels);}catch(RuntimeException ex){error(ex);}
            }
            @Override public void onAudioStreamPacket(CefBrowser b,float[] data,int frames,long pts){
                var handler=audioHandlers.get(b);if(handler!=null)try{handler.onAudioStreamPacket(b,data,frames,pts);}catch(RuntimeException ex){error(ex);}
            }
            @Override public void onAudioStreamPacketInterleaved(CefBrowser b,float[] data,int frames,int channels,long pts){
                var handler=audioHandlers.get(b);if(handler!=null)try{handler.onAudioStreamPacketInterleaved(b,data,frames,channels,pts);}catch(RuntimeException ex){error(ex);}
            }
            @Override public void onAudioStreamStopped(CefBrowser b){var h=audioHandlers.get(b);if(h!=null)try{h.onAudioStreamStopped(b);}catch(RuntimeException ex){error(ex);}}
            @Override public void onAudioStreamError(CefBrowser b,String error){var h=audioHandlers.get(b);if(h!=null)try{h.onAudioStreamError(b,error);}catch(RuntimeException ex){MCEFClient.error(ex);}}
        });
        cefClient.addLifeSpanHandler(new CefLifeSpanHandlerAdapter(){
            @Override public boolean onBeforePopup(CefBrowser b,CefFrame f,String url,String name){
                return WebBridge.isManaged(b)||any(lifeHandlers.snapshot(b),h->h.onBeforePopup(b,f,url,name));
            }
            @Override public void onAfterCreated(CefBrowser b){each(lifeHandlers.snapshot(b),h->h.onAfterCreated(b));}
            @Override public void onAfterParentChanged(CefBrowser b){each(lifeHandlers.snapshot(b),h->h.onAfterParentChanged(b));}
            @Override public boolean doClose(CefBrowser b){return any(lifeHandlers.snapshot(b),h->h.doClose(b));}
            @Override public void onBeforeClose(CefBrowser b){
                WebBridge.browserClosed(b);audioHandlers.remove(b);if(b instanceof MCEFBrowser m)m.onNativeClosed();
                try{each(lifeHandlers.snapshot(b),h->h.onBeforeClose(b));}
                finally{loadHandlers.clear(b);menuHandlers.clear(b);displayHandlers.clear(b);lifeHandlers.clear(b);requestHandlers.clear(b);}
            }
        });
        cefClient.addRequestHandler(new CefRequestHandlerAdapter(){
            private boolean forbidden(CefBrowser b,String url){return WebBridge.isManaged(b)&&!ModSchemePaths.isLocal(url);}
            @Override public boolean onBeforeBrowse(CefBrowser b,CefFrame f,CefRequest req,boolean gesture,boolean redirect){
                if(forbidden(b,req.getURL()))return true;
                return any(requestHandlers.snapshot(b),h->h.onBeforeBrowse(b,f,req,gesture,redirect));
            }
            @Override public boolean onOpenURLFromTab(CefBrowser b,CefFrame f,String url,boolean gesture){
                if(forbidden(b,url))return true;
                return any(requestHandlers.snapshot(b),h->h.onOpenURLFromTab(b,f,url,gesture));
            }
            @Override public CefResourceRequestHandler getResourceRequestHandler(CefBrowser b,CefFrame f,CefRequest req,boolean navigation,boolean download,String initiator,BoolRef disabled){
                if(WebBridge.isManaged(b)){
                    // Native managed pages are local-only. data/blob assets can remain local, never external navigation or downloads.
                    String url=req.getURL();
                    boolean local=ModSchemePaths.isLocal(url)||(url!=null&&(url.startsWith("data:")||url.startsWith("blob:"))&&!navigation);
                    if(!local||download)return new CefResourceRequestHandlerAdapter(){
                        @Override public boolean onBeforeResourceLoad(CefBrowser browser,CefFrame frame,CefRequest request){return true;}
                    };
                }
                return first(requestHandlers.snapshot(b),h->h.getResourceRequestHandler(b,f,req,navigation,download,initiator,disabled));
            }
            @Override public boolean getAuthCredentials(CefBrowser b,String origin,boolean proxy,String host,int port,String realm,String scheme,CefAuthCallback cb){
                return !WebBridge.isManaged(b)&&any(requestHandlers.snapshot(b),h->h.getAuthCredentials(b,origin,proxy,host,port,realm,scheme,cb));
            }
            @Override public boolean onCertificateError(CefBrowser b,CefLoadHandler.ErrorCode code,String url,CefCallback cb){
                return !WebBridge.isManaged(b)&&any(requestHandlers.snapshot(b),h->h.onCertificateError(b,code,url,cb));
            }
            @Override public void onRenderProcessTerminated(CefBrowser b,TerminationStatus status){
                WebBridge.contextClosed(b);each(requestHandlers.snapshot(b),h->h.onRenderProcessTerminated(b,status));
            }
        });
    }
    public CefClient getHandle(){return handle;}
    private static void error(RuntimeException ex){MCEF.LOGGER.warn("MCEF event listener failed: {}",ex.getClass().getSimpleName());}
    private static <T> void each(List<T> handlers,Consumer<T> action){for(T h:handlers)try{action.accept(h);}catch(RuntimeException ex){error(ex);}}
    private static <T> boolean any(List<T> handlers,Predicate<T> action){for(T h:handlers)try{if(action.test(h))return true;}catch(RuntimeException ex){error(ex);}return false;}
    private static <T,R> R first(List<T> handlers,Function<T,R> action){for(T h:handlers)try{R result=action.apply(h);if(result!=null)return result;}catch(RuntimeException ex){error(ex);}return null;}
    private static Registration lease(ScopedHandlers.Lease lease){return lease::close;}
    /** One explicit PCM consumer per managed local browser. Register before navigation.
     * The audio callbacks are native audio-thread callbacks, not game-thread events.
     * Close/stop the page before releasing an active audio lease.
     */
    public Registration addAudioHandler(MCEFBrowser browser,CefAudioHandler handler){
        java.util.Objects.requireNonNull(browser);java.util.Objects.requireNonNull(handler);
        if(!WebBridge.isManaged(browser)||browser.getClient()!=handle||browser.isPageClosed()||audioHandlers.putIfAbsent(browser,handler)!=null)
            throw new IllegalStateException("Audio handler already present or browser not managed");
        return ()->audioHandlers.remove(browser,handler);
    }
    public void addLoadHandler(CefLoadHandler h){loadHandlers.addGlobal(h);}
    public Registration addLoadHandler(CefBrowser b,CefLoadHandler h){return lease(loadHandlers.add(b,h));}
    public void addContextMenuHandler(CefContextMenuHandler h){menuHandlers.addGlobal(h);}
    public Registration addContextMenuHandler(CefBrowser b,CefContextMenuHandler h){return lease(menuHandlers.add(b,h));}
    public void addDisplayHandler(CefDisplayHandler h){displayHandlers.addGlobal(h);}
    public Registration addDisplayHandler(CefBrowser b,CefDisplayHandler h){return lease(displayHandlers.add(b,h));}
    public void addLifeSpanHandler(CefLifeSpanHandler h){lifeHandlers.addGlobal(h);}
    public Registration addLifeSpanHandler(CefBrowser b,CefLifeSpanHandler h){return lease(lifeHandlers.add(b,h));}
    public void addRequestHandler(CefRequestHandler h){requestHandlers.addGlobal(h);}
    public Registration addRequestHandler(CefBrowser b,CefRequestHandler h){return lease(requestHandlers.add(b,h));}

    @Override public void onLoadingStateChange(CefBrowser b,boolean loading,boolean back,boolean forward){each(loadHandlers.snapshot(b),h->h.onLoadingStateChange(b,loading,back,forward));}
    @Override public void onLoadStart(CefBrowser b,CefFrame f,CefRequest.TransitionType transition){each(loadHandlers.snapshot(b),h->h.onLoadStart(b,f,transition));}
    @Override public void onLoadEnd(CefBrowser b,CefFrame f,int status){each(loadHandlers.snapshot(b),h->h.onLoadEnd(b,f,status));}
    @Override public void onLoadError(CefBrowser b,CefFrame f,ErrorCode code,String text,String url){each(loadHandlers.snapshot(b),h->h.onLoadError(b,f,code,text,url));}
    @Override public void onBeforeContextMenu(CefBrowser b,CefFrame f,CefContextMenuParams params,CefMenuModel model){each(menuHandlers.snapshot(b),h->h.onBeforeContextMenu(b,f,params,model));}
    @Override public boolean onContextMenuCommand(CefBrowser b,CefFrame f,CefContextMenuParams params,int command,int flags){return any(menuHandlers.snapshot(b),h->h.onContextMenuCommand(b,f,params,command,flags));}
    @Override public void onContextMenuDismissed(CefBrowser b,CefFrame f){each(menuHandlers.snapshot(b),h->h.onContextMenuDismissed(b,f));}
    @Override public void onAddressChange(CefBrowser b,CefFrame f,String url){each(displayHandlers.snapshot(b),h->h.onAddressChange(b,f,url));}
    @Override public void onTitleChange(CefBrowser b,String title){each(displayHandlers.snapshot(b),h->h.onTitleChange(b,title));}
    @Override public boolean onTooltip(CefBrowser b,String text){return any(displayHandlers.snapshot(b),h->h.onTooltip(b,text));}
    @Override public void onStatusMessage(CefBrowser b,String value){each(displayHandlers.snapshot(b),h->h.onStatusMessage(b,value));}
    @Override public boolean onConsoleMessage(CefBrowser b,CefSettings.LogSeverity level,String message,String source,int line){return any(displayHandlers.snapshot(b),h->h.onConsoleMessage(b,level,message,source,line));}
    @Override public boolean onCursorChange(CefBrowser b,int cursor){return any(displayHandlers.snapshot(b),h->h.onCursorChange(b,cursor));}
}
