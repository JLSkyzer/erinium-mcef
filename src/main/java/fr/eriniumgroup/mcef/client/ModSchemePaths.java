package fr.eriniumgroup.mcef.client;

import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Strict local mod URL parsing shared by the resource handler and bridge. */
public final class ModSchemePaths {
    private static final Pattern MOD=Pattern.compile("[a-zA-Z][a-zA-Z0-9_]{1,63}");
    private static final Pattern PATH=Pattern.compile("[a-zA-Z0-9_./-]{1,1024}");
    private ModSchemePaths(){}
    record LocalPath(String namespace,String path){}
    static boolean isSafe(String mod,String loc){
        if(mod==null||loc==null||!MOD.matcher(mod).matches()||!PATH.matcher(loc).matches()||loc.startsWith("/")||loc.startsWith(".")||loc.contains(".."))return false;
        for(String part:loc.split("/",-1))if(part.isEmpty()||part.equals("."))return false;
        return true;
    }
    static Optional<LocalPath> parse(String value){
        if(value==null||value.length()>8192)return Optional.empty();
        try{
            URI u=URI.create(value);String host=u.getRawAuthority(),raw=u.getRawPath();
            if(!"mod".equalsIgnoreCase(u.getScheme())||host==null||raw==null||!raw.startsWith("/")||!isSafe(host,raw.substring(1)))return Optional.empty();
            return Optional.of(new LocalPath(host.toLowerCase(Locale.ROOT),raw.substring(1).toLowerCase(Locale.ROOT)));
        }catch(IllegalArgumentException ex){return Optional.empty();}
    }
    public static boolean isLocal(String url){return parse(url).isPresent();}
    public static boolean owns(String namespace,String url){
        return parse(url).map(p->p.namespace.equals(namespace)).orElse(false);
    }
    static String resourcePath(String mod,String loc){
        return "assets/"+mod.toLowerCase(Locale.ROOT)+"/html/"+loc.toLowerCase(Locale.ROOT);
    }
}
