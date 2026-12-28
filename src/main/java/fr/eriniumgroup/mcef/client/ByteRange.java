package fr.eriniumgroup.mcef.client;

import java.util.Optional;
import java.util.regex.Pattern;

/** Single RFC-style byte range; multi-range is deliberately unsupported. */
record ByteRange(long first,long last,long total){
    private static final Pattern SYNTAX=Pattern.compile("bytes=([0-9]{0,19})-([0-9]{0,19})");
    long length(){return last-first+1;}
    String header(){return "bytes "+first+"-"+last+"/"+total;}
    static Optional<ByteRange> resolve(String raw,long total){
        if(raw==null||raw.length()>64||total<=0)return Optional.empty();
        var match=SYNTAX.matcher(raw.trim());if(!match.matches())return Optional.empty();
        String a=match.group(1),b=match.group(2);
        if(a.isEmpty()&&b.isEmpty())return Optional.empty();
        try{
            if(a.isEmpty()){
                long suffix=Long.parseLong(b);if(suffix<=0)return Optional.empty();
                return Optional.of(new ByteRange(Math.max(0,total-suffix),total-1,total));
            }
            long start=Long.parseLong(a),end=b.isEmpty()?total-1:Long.parseLong(b);
            if(start>=total||end<start)return Optional.empty();
            return Optional.of(new ByteRange(start,Math.min(end,total-1),total));
        }catch(NumberFormatException e){return Optional.empty();}
    }
}
