package fr.eriniumgroup.mcef.client.web;

import com.google.gson.*;
import fr.eriniumgroup.mcef.client.MCEFBrowser;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Opt-in native elements embedded in a local web page. This API only handles local display and hit mapping.
 * Owners must validate every server-side action independently; page data is not authority. */
public abstract class NativeMappedWebScreen extends WebScreen {
    private static final String PREFIX="mcef.native-layout:";
    private static final String SCRIPT=readScript();
    private String token;
    private NativeLayout layout;private long lastRevision;
    private int layoutWidth,layoutHeight;
    private final Set<Integer> nativeButtons=new HashSet<>();
    protected NativeMappedWebScreen(ModPages mod,Component title,String path,Listener listener){super(mod,title,path,listener);}
    @Override protected boolean transparent(){return true;}
    private static String readScript(){try(InputStream in=NativeMappedWebScreen.class.getResourceAsStream("/assets/erinium_mcef/native/layout.js")){if(in==null)throw new IllegalStateException("native layout helper missing");return new String(in.readAllBytes(),StandardCharsets.UTF_8);}catch(IOException e){throw new UncheckedIOException(e);}}
    /** True when the page exceeded the transport or element count budget. */
    public final boolean layoutTruncated(){return layout!=null&&layout.truncated();}
    /** Last accepted layout (CSS viewport units). Null during navigation or until first snapshot. */
    public final Optional<NativeLayout> nativeLayout(){return Optional.ofNullable(layout);}
    @Override protected void onMainPageLoading(){invalidate();token=null;lastRevision=0;}
    @Override protected void onMainPageLoaded(MCEFBrowser loaded,String url){invalidate();lastRevision=0;token=UUID.randomUUID().toString();loaded.executeJavaScript(SCRIPT.replace("__MCEF_NATIVE_TOKEN__",new Gson().toJson(token)),url,0);}
    private void invalidate(){layout=null;}
    @Override protected void init(){super.init();if(layoutWidth!=width||layoutHeight!=height){layout=null;layoutWidth=width;layoutHeight=height;if(browser()!=null&&token!=null)browser().executeJavaScript("window.__mcefNativeLayout&&window.__mcefNativeLayout.refresh()",browser().getURL(),0);}}
    @Override public void removed(){invalidate();nativeButtons.clear();token=null;lastRevision=0;super.removed();}
    @Override protected void onPageResumed(MCEFBrowser resumed){super.onPageResumed(resumed);onMainPageLoaded(resumed,resumed.getURL());}
    @Override protected final void onWebQuery(WebQuery q){
        if(!q.request().startsWith(PREFIX)){super.onWebQuery(q);return;}
        if(q.persistent()||token==null){q.failure(400,"layout context unavailable");return;}
        try{
            JsonObject message=JsonParser.parseString(q.request().substring(PREFIX.length())).getAsJsonObject();
            if(!token.equals(message.get("token").getAsString())){q.failure(409,"old page layout");return;}
            String type=message.get("type").getAsString();
            if(type.equals("layout")){
                NativeLayout candidate=NativeLayout.parse(message);
                if(candidate.revision()<=lastRevision){q.failure(409,"old layout revision");return;}
                layout=candidate;lastRevision=candidate.revision();layoutWidth=width;layoutHeight=height;q.success("");return;
            }
            if(type.equals("press")&&layout!=null&&layoutWidth==width&&layoutHeight==height){
                double revision=NativeLayout.num(message,"revision"),x=NativeLayout.num(message,"x"),y=NativeLayout.num(message,"y"),button=NativeLayout.num(message,"button");
                String key=message.get("key").getAsString();
                if(revision==layout.revision()&&button>=0&&button<=2&&button==Math.rint(button)){
                    var match=layout.elements().stream().filter(e->e.key().equals(key)&&e.layer()==NativeLayout.Layer.BEHIND&&e.interactive()&&e.clip().contains(x,y)).findFirst();
                    if(match.isPresent()){
                        var e=match.get();nativePressed(e.scale(width/layout.viewportWidth(),height/layout.viewportHeight()),x*width/layout.viewportWidth(),y*height/layout.viewportHeight(),(int)button);q.success("");return;
                    }
                }
            }
            q.failure(409,"native layout changed or hit refused");
        }catch(RuntimeException invalid){q.failure(400,"invalid native layout request");}
    }
    /** Draw using the full bounds; clipping to the page and scrolling ancestors is already active. */
    protected abstract void drawNative(GuiGraphics graphics,NativeLayout.Element element,float partialTick);
    /** Receives a validated local hit, in GUI screen coordinates, not a permission or server interaction. */
    protected void nativePressed(NativeLayout.Element element,double x,double y,int button){}
    protected void nativeReleased(int button,double x,double y){}
    /** Use this for any normal native background; behind layers are rendered after it. */
    protected void drawNativeBackground(GuiGraphics graphics,float partialTick){super.renderUnder(graphics,partialTick);}
    @Override protected final void renderUnder(GuiGraphics graphics,float partialTick){drawNativeBackground(graphics,partialTick);drawLayer(graphics,partialTick,NativeLayout.Layer.BEHIND);}
    @Override protected final void renderOver(GuiGraphics graphics,float partialTick){drawLayer(graphics,partialTick,NativeLayout.Layer.FRONT);}
    private List<NativeLayout.Element> current(){return layout!=null&&layoutWidth==width&&layoutHeight==height&&browser()!=null&&browser().getTotalPaints()>0?layout.projected(width,height):List.of();}
    private void drawLayer(GuiGraphics g,float partial,NativeLayout.Layer layer){for(var e:current())if(e.layer()==layer){var c=e.clip();int l=(int)Math.floor(c.x()),t=(int)Math.floor(c.y()),r=(int)Math.ceil(c.x()+c.width()),b=(int)Math.ceil(c.y()+c.height());if(r<=l||b<=t)continue;g.enableScissor(l,t,r,b);g.pose().pushPose();try{drawNative(g,e,partial);g.flush();}finally{g.pose().popPose();g.disableScissor();}}}
    @Override public boolean mouseClicked(double x,double y,int button){var rows=current();for(int i=rows.size()-1;i>=0;i--){var e=rows.get(i);if(e.layer()==NativeLayout.Layer.FRONT&&e.interactive()&&e.clip().contains(x,y)){nativeButtons.add(button);nativePressed(e,x,y,button);return true;}}return super.mouseClicked(x,y,button);}
    @Override public boolean mouseReleased(double x,double y,int button){if(nativeButtons.remove(button)){nativeReleased(button,x,y);return true;}return super.mouseReleased(x,y,button);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){if(nativeButtons.contains(button))return true;return super.mouseDragged(x,y,button,dx,dy);}
}
