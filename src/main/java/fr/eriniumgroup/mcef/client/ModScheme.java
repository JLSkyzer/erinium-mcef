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

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.cef.callback.CefCallback;
import org.cef.handler.CefResourceHandler;
import org.cef.misc.IntRef;
import org.cef.misc.StringRef;
import org.cef.network.CefRequest;
import org.cef.network.CefResponse;
import org.slf4j.Logger;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.*;

/** Serves only resources in a mod's html namespace, with real HTTP-like errors. */
public class ModScheme implements CefResourceHandler {
    private static final Logger LOGGER=LogUtils.getLogger();
    private static final String LOCAL_CSP="default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; media-src 'self' data: blob:; font-src 'self' data:; connect-src 'self'; frame-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'";
    private final String url;
    private InputStream stream,pendingSource;
    private Path ownedTemp;
    private volatile long generation;
    private long remaining=-1;
    private long pendingRangeSkip;
    private String contentRange;
    private static final long RANGE_LIMIT=512L*1024*1024;
    private static final ThreadPoolExecutor RANGE_WORKERS=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(8),r->{Thread t=new Thread(r,"MCEF-local-range");t.setDaemon(true);return t;});
    private String contentType="application/octet-stream";
    private int status=200;
    private String statusText="OK";
    private boolean head;
    private int length=-1;
    public ModScheme(String url){this.url=url;}
    @Override public synchronized boolean processRequest(CefRequest request,CefCallback callback){
        cancel();long current=generation;head="HEAD".equalsIgnoreCase(request.getMethod());status=200;statusText="OK";length=-1;remaining=-1;pendingRangeSkip=0;contentRange=null;
        var path=ModSchemePaths.parse(url);
        if(!"GET".equalsIgnoreCase(request.getMethod())&&!head){error(405,"Method Not Allowed");}
        else if(path.isEmpty()){error(400,"Bad Request");}
        else{
            var p=path.get();
            try{
                var id=new ResourceLocation(p.namespace(),"html/"+p.path());
                // Reloadable resource manager first: resource packs may replace bundled assets.
                // Developer opt-in roots shadow packs only in development; production never reads disk roots.
                stream=DevPageResources.open(p.namespace(),p.path());
                if(stream==null){var resource=Minecraft.getInstance().getResourceManager().getResource(id);
                    if(resource.isPresent())stream=resource.get().open();
                    else stream=ModScheme.class.getClassLoader().getResourceAsStream(ModSchemePaths.resourcePath(p.namespace(),p.path()));}
                if(stream==null)error(404,"Not Found");
                else{
                    int dot=p.path().lastIndexOf('.');
                    String mime=dot>=0?MIMEUtil.mimeFromExtension(p.path().substring(dot+1)):null;
                    contentType=mime==null?"application/octet-stream":mime;
                }
            }catch(IOException|RuntimeException ex){LOGGER.warn("Could not open local mod page resource",ex);error(500,"Resource Error");}
        }
        String range=request.getHeaderByName("Range"),ifRange=request.getHeaderByName("If-Range");
        if(status==200&&!head&&range!=null&&!range.isBlank()&&(ifRange==null||ifRange.isBlank())){
            InputStream source=stream;stream=null;pendingSource=source;
            try{RANGE_WORKERS.execute(()->prepareRange(current,source,range,callback));return true;}
            catch(RejectedExecutionException busy){closePending();error(503,"Resource Busy");}
        }
        if(head){closeStream();length=0;}
        callback.Continue();return true;
    }
    /** Pack streams need not expose their size or support seeking. Spool only a range request, off the CEF IO thread.
     * Each owned temporary file is bounded and retired on completion/cancellation; non-range GET stays streaming.
     */
    private void prepareRange(long current,InputStream source,String header,CefCallback callback){
        Path temp=null;boolean retained=false,notify=false;
        try{
            temp=Files.createTempFile("mcef-local-range-",".tmp");
            long total=0;byte[] buffer=new byte[65536];
            try(InputStream in=source;OutputStream out=Files.newOutputStream(temp)){
                int n;
                while((n=in.read(buffer))!=-1){
                    if(generation!=current)return;
                    total+=n;if(total>RANGE_LIMIT)throw new RangeTooLarge();
                    out.write(buffer,0,n);
                }
            }
            synchronized(this){
                if(generation!=current)return;pendingSource=null;
                var selected=ByteRange.resolve(header,total);
                if(selected.isEmpty()){error(416,"Range Not Satisfiable");contentRange="bytes */"+total;}
                else{
                    ByteRange bytes=selected.get();FileInputStream data=new FileInputStream(temp.toFile());
                    // CEF 116 asks Skip before GetResponseHeaders when Range has an explicit
                    // start; leave the channel at zero to avoid seeking twice. Suffix
                    // ranges have no explicit start in the CEF loader, so seek here.
                    boolean suffix=header.trim().startsWith("bytes=-");
                    try{if(suffix)data.getChannel().position(bytes.first());}catch(IOException ex){data.close();throw ex;}
                    pendingRangeSkip=suffix?0:bytes.first();
                    stream=data;ownedTemp=temp;retained=true;status=206;statusText="Partial Content";length=(int)bytes.length();remaining=bytes.length();contentRange=bytes.header();
                }
                notify=true;
            }
        }catch(IOException|RuntimeException ex){
            synchronized(this){if(generation==current){pendingSource=null;error(ex instanceof RangeTooLarge?413:500,ex instanceof RangeTooLarge?"Resource Too Large":"Resource Error");notify=true;}}
        }finally{
            try{source.close();}catch(IOException ignored){}
            if(temp!=null&&!retained)try{Files.deleteIfExists(temp);}catch(IOException ex){LOGGER.warn("Could not retire local range file",ex);}
        }
        if(notify&&generation==current)callback.Continue();
    }
    private static final class RangeTooLarge extends IOException{}
    private void error(int code,String message){
        closeStream();status=code;statusText=message;contentType="text/plain";byte[] bytes=message.getBytes(StandardCharsets.UTF_8);length=bytes.length;stream=new ByteArrayInputStream(bytes);
    }
    /** Native CEF calls this before reading headers for an explicit Range start. */
    @Override public synchronized long skip(long bytesToSkip){
        if(status!=206||!(stream instanceof FileInputStream data)||bytesToSkip<=0||bytesToSkip>pendingRangeSkip)return -1;
        try{long before=data.getChannel().position();long after=Math.addExact(before,bytesToSkip);if(after>data.getChannel().size())return -1;data.getChannel().position(after);pendingRangeSkip-=bytesToSkip;return bytesToSkip;}
        catch(IOException|ArithmeticException ex){LOGGER.warn("Could not seek local range",ex);return -1;}
    }
    @Override public synchronized void getResponseHeaders(CefResponse response,IntRef contentLength,StringRef redir){
        if(status==206&&pendingRangeSkip!=0){error(500,"Range seek unavailable");contentRange=null;remaining=-1;pendingRangeSkip=0;}
        response.setMimeType(contentType);response.setStatus(status);response.setStatusText(statusText);
        response.setHeaderByName("Cache-Control","no-store",true);
        response.setHeaderByName("X-Content-Type-Options","nosniff",true);
        response.setHeaderByName("Content-Security-Policy",LOCAL_CSP,true);
        if(status==405)response.setHeaderByName("Allow","GET, HEAD",true);
        if(status==200||status==206||status==416)response.setHeaderByName("Accept-Ranges","bytes",true);
        if(contentRange!=null)response.setHeaderByName("Content-Range",contentRange,true);
        contentLength.set(length);
    }
    @Override public synchronized boolean readResponse(byte[] output,int bytesToRead,IntRef bytesRead,CefCallback callback){
        bytesRead.set(0);if(stream==null||bytesToRead<=0)return false;
        try{
            int wanted=Math.min(bytesToRead,output.length);if(remaining>=0)wanted=(int)Math.min(wanted,remaining);
            if(wanted==0){closeStream();return false;}
            int n=stream.read(output,0,wanted);if(n<=0){closeStream();return false;}
            bytesRead.set(n);if(remaining>=0){remaining-=n;if(remaining==0)closeStream();}return true;
        }
        catch(IOException ex){LOGGER.warn("Could not read local mod resource",ex);closeStream();return false;}
    }
    private void closeStream(){
        pendingRangeSkip=0;
        if(stream!=null){try{stream.close();}catch(IOException ignored){}finally{stream=null;}}
        if(ownedTemp!=null){try{Files.deleteIfExists(ownedTemp);}catch(IOException error){LOGGER.warn("Could not retire local range file",error);}finally{ownedTemp=null;}}
    }
    private void closePending(){if(pendingSource!=null)try{pendingSource.close();}catch(IOException ignored){}finally{pendingSource=null;}}
    @Override public synchronized void cancel(){generation++;closePending();closeStream();}
}
