package fr.eriniumgroup.mcef.client;

import fr.eriniumgroup.mcef.client.internal.MCEFDownloadListener;
import net.minecraft.client.Minecraft;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicReference;

/** First-use lifecycle. No download, no Chromium process and no vanilla screen interception before a request. */
public final class CefStartup {
    public enum State { IDLE, PREPARING, STARTING, READY, FAILED, STOPPED }
    private static final AtomicReference<State> STATE=new AtomicReference<>(State.IDLE);
    private static volatile Thread worker;
    private static volatile String failureReason;
    private CefStartup(){}
    public static State state(){return STATE.get();}
    public static String failureReason(){return failureReason;}
    public static void request(){
        Minecraft mc=Minecraft.getInstance();if(mc==null||!STATE.compareAndSet(State.IDLE,State.PREPARING))return;
        Thread task=new Thread(()->{
            try{
                prepare(mc.gameDirectory);
                if(STATE.get()!=State.PREPARING)return;
                MCEFDownloadListener.INSTANCE.setDone(true);
                mc.tell(()->{
                    if(!STATE.compareAndSet(State.PREPARING,State.STARTING))return;
                    boolean ok=MCEF.initialize();
                    if(STATE.compareAndSet(State.STARTING,ok?State.READY:State.FAILED)){
                        if(!ok){failureReason="native_initialization";MCEFDownloadListener.INSTANCE.setFailed(true);}
                        MCEF.notifyStartup(ok);
                    }
                });
            }catch(IOException|RuntimeException|LinkageError failure){
                if(STATE.compareAndSet(State.PREPARING,State.FAILED)){
                    failureReason=failure.getClass().getSimpleName();MCEF.LOGGER.error("MCEF native preparation failed; Minecraft remains usable.",failure);
                    MCEFDownloadListener.INSTANCE.setFailed(true);mc.tell(()->MCEF.notifyStartup(false));
                }
            }finally{worker=null;}
        },"MCEF-native-preparation");
        task.setDaemon(true);worker=task;
        try{task.start();}catch(RuntimeException failure){
            worker=null;failureReason=failure.getClass().getSimpleName();STATE.set(State.FAILED);MCEFDownloadListener.INSTANCE.setFailed(true);mc.tell(()->MCEF.notifyStartup(false));
        }
    }
    static void stop(){STATE.set(State.STOPPED);Thread t=worker;if(t!=null)t.interrupt();}
    private static void prepare(File game)throws IOException{
        File build=new File(game,"../build");
        String explicit=System.getProperty("mcef.libraries.path");
        File root=(explicit!=null?new File(explicit):build.isDirectory()?new File(build,"mcef-libraries"):new File(game,"mods/mcef-libraries")).getCanonicalFile();
        Files.createDirectories(root.toPath());
        MCEFPlatform platform=MCEFPlatform.getPlatform();
        File nativeDir=new File(root,platform.getNormalizedName()).getCanonicalFile();
        if(!nativeDir.toPath().startsWith(root.toPath()))throw new IOException("Native path escapes runtime root");
        System.setProperty("mcef.libraries.path",root.getPath());System.setProperty("jcef.path",nativeDir.getPath());
        String pin=MCEF.getJavaCefCommit();MCEF.LOGGER.info("java-cef commit: {}",pin);
        MCEFSettings settings=MCEF.getSettings();
        if(settings.isSkipDownload()){
            MCEF.LOGGER.info("skip-download: no network request for JCEF");
            if(!nativeDir.isDirectory())throw new IOException("Native platform directory missing");
            try(var entries=Files.list(nativeDir.toPath())){if(entries.findAny().isEmpty())throw new IOException("Native platform directory empty");}
            return;
        }
        NativeInstallTransaction.recoverBeforeUse(root.toPath(),platform.getNormalizedName());
        MCEFDownloader downloader=new MCEFDownloader(settings.getDownloadMirror(),pin,platform);
        boolean download;
        try{download=!downloader.downloadJavaCefChecksum();}
        catch(IOException unavailable){
            if(MCEFDownloader.nativesInstalledForCommit(root,platform.getNormalizedName(),pin)){
                MCEF.LOGGER.warn("Could not check JCEF checksum; using previously installed runtime.",unavailable);return;
            }
            throw unavailable;
        }
        download|=!MCEFDownloader.nativesInstalledForCommit(root,platform.getNormalizedName(),pin);
        if(download){downloader.downloadJavaCefBuild();downloader.extractJavaCefBuild(true);}
    }
}
