package fr.eriniumgroup.mcef.client;

import java.awt.Rectangle;

/** Physical paint target and logical CEF view. Mouse input is normalized into the same view. */
public record ViewportScale(int pixelWidth,int pixelHeight,double factor){
    public ViewportScale{
        if(pixelWidth<1||pixelHeight<1||pixelWidth>8192||pixelHeight>8192||
                (long)pixelWidth*pixelHeight>32_000_000L||!Double.isFinite(factor)||factor<.5||factor>4)
            throw new IllegalArgumentException("Invalid MCEF viewport");
    }
    public int viewWidth(){return Math.max(1,(int)Math.ceil(pixelWidth/factor));}
    public int viewHeight(){return Math.max(1,(int)Math.ceil(pixelHeight/factor));}
    public int x(int pixel){return (int)Math.floor((double)pixel*viewWidth()/pixelWidth);}
    public int y(int pixel){return (int)Math.floor((double)pixel*viewHeight()/pixelHeight);}
    public Rectangle popup(Rectangle dip,int actualPaintWidth,int actualPaintHeight){
        return new Rectangle((int)Math.floor(dip.x*factor),(int)Math.floor(dip.y*factor),actualPaintWidth,actualPaintHeight);
    }
}
