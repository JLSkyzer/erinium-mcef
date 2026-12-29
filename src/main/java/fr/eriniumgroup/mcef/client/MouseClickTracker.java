package fr.eriniumgroup.mcef.client;

/** Per-browser click series using monotonic time and CSS-pixel distance. */
public final class MouseClickTracker {
    static final long DEFAULT_INTERVAL_NS=500_000_000L;
    static final int DEFAULT_DISTANCE=4;
    private int lastButton=-1,lastX,lastY,count;
    private long lastNs;
    private final int[] pressed=new int[3];
    public int press(int button,int x,int y,long now){
        if(button<0||button>=pressed.length)return 0;
        if(lastButton==button&&now>=lastNs&&now-lastNs<=DEFAULT_INTERVAL_NS&&Math.abs((long)x-lastX)<=DEFAULT_DISTANCE&&Math.abs((long)y-lastY)<=DEFAULT_DISTANCE)count=Math.min(3,count+1);else count=1;
        lastButton=button;lastX=x;lastY=y;lastNs=now;return pressed[button]=count;
    }
    public void reset(){lastButton=-1;count=0;lastNs=0;java.util.Arrays.fill(pressed,0);}
    public int release(int button){if(button<0||button>=pressed.length)return 0;int n=pressed[button];pressed[button]=0;return n;}
}
