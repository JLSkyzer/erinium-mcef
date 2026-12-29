package fr.eriniumgroup.mcef.client;

/** Closed by default, only an explicit local developer session can enable DevTools. */
public final class DevToolsPortPolicy{
    private DevToolsPortPolicy(){}
    public static int port(boolean production,String value){
        if(production||value==null||!value.matches("[0-9]{1,5}"))return 0;
        int n=Integer.parseInt(value);return n>=1024&&n<=65535?n:0;
    }
}
