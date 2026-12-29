package fr.eriniumgroup.mcef.client;

import net.minecraftforge.fml.loading.FMLEnvironment;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.ConcurrentHashMap;

/** Explicit, local developer-only HTML roots. Never reads a URL as a filesystem path. */
public final class DevPageResources {
    private static final ConcurrentHashMap<String,Path> ROOTS=new ConcurrentHashMap<>();
    private DevPageResources(){}
    public static boolean enabled(){return !FMLEnvironment.production&&Boolean.getBoolean("mcef.dev.resources");}
    public static void register(String namespace,Path directory)throws IOException{
        if(!enabled())throw new IllegalStateException("MCEF development resources disabled");
        if(!ModSchemePaths.isSafe(namespace,"index.html")||!namespace.equals(namespace.toLowerCase(java.util.Locale.ROOT)))throw new IllegalArgumentException("invalid namespace");
        Path root=directory.toRealPath();if(!Files.isDirectory(root))throw new IOException("HTML root is not a directory");
        if(ROOTS.size()>=64&&!ROOTS.containsKey(namespace))throw new IllegalStateException("developer roots limit");ROOTS.put(namespace,root);
    }
    public static void unregister(String namespace){ROOTS.remove(namespace);}
    static Path locate(Path root,String path)throws IOException{
        if(!ModSchemePaths.isSafe("testmod",path))throw new IOException("invalid HTML resource path");
        Path candidate=root.resolve(path).normalize();if(!candidate.startsWith(root))throw new IOException("HTML path escape");
        if(!Files.exists(candidate,LinkOption.NOFOLLOW_LINKS))return null;
        Path real=candidate.toRealPath();if(!real.startsWith(root)||!Files.isRegularFile(real,LinkOption.NOFOLLOW_LINKS))throw new IOException("HTML resource outside root or not a file");return real;
    }
    static InputStream open(String namespace,String path)throws IOException{
        if(!enabled())return null;Path root=ROOTS.get(namespace);if(root==null)return null;Path file=locate(root,path);return file==null?null:Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS);
    }
}
