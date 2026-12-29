package fr.eriniumgroup.mcef.client;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.*;
import java.util.Comparator;
import java.util.List;

/** Same-volume installation, recoverable if preparation is interrupted.
 * Only the application-owned platform directory and transaction directory are affected. */
final class NativeInstallTransaction {
    @FunctionalInterface interface Extractor { void extract(Path output,Path checksumPin) throws IOException; }
    private NativeInstallTransaction(){}
    static boolean complete(Path dir,String platform){
        if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(dir))return false;
        List<String> needed=platform.startsWith("windows_")?List.of("jcef.dll","libcef.dll","jcef_helper.exe","icudtl.dat","resources.pak"):
            platform.startsWith("linux_")?List.of("libjcef.so","libcef.so","jcef_helper","icudtl.dat"):
            List.of("libjcef.dylib","jcef_app.app/Contents/Frameworks/jcef Helper.app/Contents/MacOS/jcef Helper");
        for(String name:needed){Path path=dir.resolve(name);try{if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||!path.toRealPath().startsWith(dir.toRealPath())||Files.size(path)==0)return false;}catch(IOException e){return false;}}
        return true;
    }
    static void install(Path root,String platform,Path checksum,Path pendingChecksum,Extractor extract)throws IOException{
        root=root.toRealPath();if(!platform.matches("(windows|linux|macos)_(amd64|arm64)"))throw new IOException("invalid platform");
        Path live=root.resolve(platform),txn=root.resolve("."+platform+".installing"),lock=root.resolve("."+platform+".install.lock");
        if(Files.isSymbolicLink(lock))throw new IOException("unsafe install lock");
        try(FileChannel channel=FileChannel.open(lock,StandardOpenOption.CREATE,StandardOpenOption.WRITE);FileLock ignored=channel.tryLock()){
            if(ignored==null)throw new IOException("another native installation is active");
            recover(root,platform);
            if(Files.isSymbolicLink(live)||Files.isSymbolicLink(checksum)||Files.isSymbolicLink(pendingChecksum))throw new IOException("unsafe native install path");
            Files.createDirectory(txn);Path staging=txn.resolve("new");Files.createDirectory(staging);
            try{
                Path pin=txn.resolve("new.sha256");Path expected=Files.exists(pendingChecksum,LinkOption.NOFOLLOW_LINKS)?pendingChecksum:checksum;Files.copy(expected,pin);extract.extract(staging,pin);Path next=staging.resolve(platform);
                if(!complete(next,platform))throw new IOException("Native archive does not contain a complete platform runtime");
                try(var entries=Files.list(staging)){if(entries.count()!=1)throw new IOException("unexpected native archive root member");}
                if(Files.exists(checksum,LinkOption.NOFOLLOW_LINKS))Files.copy(checksum,txn.resolve("old.sha256"));
                if(Files.exists(live,LinkOption.NOFOLLOW_LINKS)){
                    if(!Files.isDirectory(live,LinkOption.NOFOLLOW_LINKS))throw new IOException("Native platform is not a directory");
                    Files.writeString(txn.resolve("had-old"),"true",StandardOpenOption.CREATE_NEW);
                }
                Files.writeString(txn.resolve("swapping"),"true",StandardOpenOption.CREATE_NEW);
                if(Files.exists(live,LinkOption.NOFOLLOW_LINKS))move(live,txn.resolve("old"));
                move(next,live);
                move(pin,checksum);
                if(!complete(live,platform)||!Files.isRegularFile(checksum,LinkOption.NOFOLLOW_LINKS))throw new IOException("Native install verification failed");
                Files.writeString(txn.resolve("committed"),"true",StandardOpenOption.CREATE_NEW);
                if(Files.exists(pendingChecksum,LinkOption.NOFOLLOW_LINKS)&&Files.mismatch(pendingChecksum,checksum)==-1)Files.deleteIfExists(pendingChecksum);
            }catch(IOException|RuntimeException failure){
                try{recover(root,platform);}catch(IOException cleanup){failure.addSuppressed(cleanup);}
                throw failure;
            }
            recover(root,platform);
        }
    }
    /** Called even on offline startup before checking an installed runtime. */
    static void recoverBeforeUse(Path root,String platform)throws IOException{
        root=root.toRealPath();Path lock=root.resolve("."+platform+".install.lock");
        if(Files.isSymbolicLink(lock))throw new IOException("unsafe install lock");
        try(FileChannel channel=FileChannel.open(lock,StandardOpenOption.CREATE,StandardOpenOption.WRITE);FileLock ignored=channel.tryLock()){
            if(ignored==null)throw new IOException("another native installation is active");
            recover(root,platform);
        }
    }
    private static void recover(Path root,String platform)throws IOException{
        if(!platform.matches("(windows|linux|macos)_(amd64|arm64)"))throw new IOException("invalid platform");
        Path txn=root.resolve("."+platform+".installing"),live=root.resolve(platform),checksum=root.resolve(platform+".tar.gz.sha256");
        if(!Files.exists(txn,LinkOption.NOFOLLOW_LINKS))return;
        if(!Files.isDirectory(txn,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(txn)||Files.isSymbolicLink(live)||Files.isSymbolicLink(checksum))throw new IOException("unsafe native transaction");
        if(Files.exists(txn.resolve("swapping"))&&!Files.exists(txn.resolve("committed"))){
            Path old=txn.resolve("old"),oldChecksum=txn.resolve("old.sha256");
            boolean hadOld=Files.exists(txn.resolve("had-old"));
            if(Files.exists(old,LinkOption.NOFOLLOW_LINKS)){
                if(Files.isSymbolicLink(old))throw new IOException("unsafe previous runtime");
                if(Files.exists(live,LinkOption.NOFOLLOW_LINKS))move(live,txn.resolve("failed-runtime"));
                move(old,live);
            }else if(!hadOld&&Files.exists(live,LinkOption.NOFOLLOW_LINKS))move(live,txn.resolve("failed-runtime"));
            // If had-old and old is absent, the old directory was never moved or already restored.
            if(Files.exists(oldChecksum,LinkOption.NOFOLLOW_LINKS))Files.copy(oldChecksum,checksum,StandardCopyOption.REPLACE_EXISTING);
            else Files.deleteIfExists(checksum);
        }
        // Never follow symlinks. Delete only the fixed transaction directory created by this helper.
        try(var stream=Files.walk(txn)){for(Path child:stream.sorted(Comparator.reverseOrder()).toList()){
            if(!child.toAbsolutePath().normalize().startsWith(txn))throw new IOException("transaction path escape");
            Files.deleteIfExists(child);
        }}
    }
    private static void move(Path from,Path to)throws IOException{Files.move(from,to,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
}
