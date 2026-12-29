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

import fr.eriniumgroup.mcef.client.listeners.MCEFCursorChangeListener;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefBrowserOsr;
import org.cef.callback.CefDragData;
import org.cef.event.CefKeyEvent;
import org.cef.event.CefMouseEvent;
import org.cef.event.CefMouseWheelEvent;
import org.cef.misc.CefCursorType;
import org.lwjgl.glfw.GLFW;

import java.awt.*;
import java.nio.ByteBuffer;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL11.*;

/**
 * An instance of an "Off-screen rendered" Chromium web browser.
 * Complete with a renderer, keyboard and mouse inputs, optional
 * browser control shortcuts, cursor handling, drag & drop support.
 */
public class MCEFBrowser extends CefBrowserOsr {
    /**
     * The renderer for the browser.
     */
    private final MCEFRenderer renderer;
    /**
     * Stores information about drag & drop.
     */
    private final MCEFDragContext dragContext = new MCEFDragContext();
    /**
     * A listener that defines that happens when a cursor changes in the browser.
     * E.g. when you've hovered over a button, an input box, are selecting text, etc...
     * A default listener is created in the constructor that sets the cursor type to
     * the appropriate cursor based on the event.
     */
    private MCEFCursorChangeListener cursorChangeListener;
    /**
     * Whether MCEF should mimic the controls of a typical web browser.
     * E.g. CTRL+R for reload, CTRL+Left for back, CTRL+Right for forward, etc...
     */
    private boolean browserControls = true;
    /**
     * Used to track when a full repaint should occur.
     */
    private int lastWidth = 0, lastHeight = 0;
    /**
     * A bitset representing what mouse buttons are currently pressed.
     * CEF is a bit odd and implements mouse buttons as a part of modifier flags.
     */
    private int btnMask = 0;
    private final MouseClickTracker clicks=new MouseClickTracker();
    // GLFW lock bits overlap the legacy CEF mouse-button flags; only keyboard modifiers here.
    private static int keyboardModifiers(int modifiers){return modifiers&(GLFW_MOD_SHIFT|GLFW_MOD_CONTROL|GLFW_MOD_ALT|GLFW_MOD_SUPER);}
    public static int currentMouseModifiers(){long window=Minecraft.getInstance().getWindow().getWindow();int result=0;
        if(glfwGetKey(window,GLFW_KEY_LEFT_SHIFT)==GLFW_PRESS||glfwGetKey(window,GLFW_KEY_RIGHT_SHIFT)==GLFW_PRESS)result|=GLFW_MOD_SHIFT;
        if(glfwGetKey(window,GLFW_KEY_LEFT_CONTROL)==GLFW_PRESS||glfwGetKey(window,GLFW_KEY_RIGHT_CONTROL)==GLFW_PRESS)result|=GLFW_MOD_CONTROL;
        if(glfwGetKey(window,GLFW_KEY_LEFT_ALT)==GLFW_PRESS||glfwGetKey(window,GLFW_KEY_RIGHT_ALT)==GLFW_PRESS)result|=GLFW_MOD_ALT;
        if(glfwGetKey(window,GLFW_KEY_LEFT_SUPER)==GLFW_PRESS||glfwGetKey(window,GLFW_KEY_RIGHT_SUPER)==GLFW_PRESS)result|=GLFW_MOD_SUPER;
        return result;
    }
    /** Peintures de la page sur la dernière seconde (Erinium : mesure de la cadence réelle). */
    private final PaintRateMeter paintMeter = new PaintRateMeter();
    private boolean guiFrameRateApplied = false;
    private volatile int pageFrameRateCap = 120;
    /** A consumer can lower one page independently; never raises the player's global setting. */
    public void setPageFrameRateCap(int cap){
        clientThread();if(cap!=30&&cap!=60&&cap!=120)throw new IllegalArgumentException("page frame rate cap");
        if(pageFrameRateCap==cap)return;pageFrameRateCap=cap;externalFramePacer.reset();
        applyGuiFrameRate(MCEF.getGuiFrameRate());
    }
    public int getPageFrameRateCap(){return pageFrameRateCap;}
    private final ExternalFramePacer externalFramePacer = new ExternalFramePacer();
    private volatile boolean suspended;
    private boolean desiredMuted;
    private final java.util.Set<Integer> mappedPhysicalKeys=new java.util.HashSet<>();
    private static boolean physicalKey(int key){return key==GLFW_KEY_ENTER||(key>=GLFW_KEY_KP_0&&key<=GLFW_KEY_KP_EQUAL);}
    private final java.util.concurrent.atomic.AtomicBoolean closed=new java.util.concurrent.atomic.AtomicBoolean();
    public boolean isSuspended(){return suspended;}
    public boolean isPageClosed(){return closed.get()||super.isClosed();}
    private void clientThread(){if(!Minecraft.getInstance().isSameThread())throw new IllegalStateException("MCEF client thread required");}
    /** Muting a page never changes Minecraft or the device's global volume. */
    public boolean setPageAudioMuted(boolean muted){
        clientThread();if(closed.get())return false;
        if(!setBrowserAudioMuted(suspended||muted))return false;
        desiredMuted=muted;return true;
    }
    /** Hide the actual OSR browser without destruction; old natives fail closed. */
    public boolean suspend(){
        clientThread();if(closed.get()||getTotalPaints()==0)return false;if(suspended)return true;
        if(!setOsrHidden(true))return false;
        if(!setBrowserAudioMuted(true)){setOsrHidden(false);return false;}
        suspended=true;setFocus(false);externalFramePacer.reset();btnMask=0;clicks.reset();mappedPhysicalKeys.clear();
        if(dragContext.isDragging())cancelDrag();
        fr.eriniumgroup.mcef.client.web.WebBridge.contextClosed(this);
        return true;
    }
    /** Restore the same browser and last texture, with no navigation or reload. */
    public boolean resume(){
        clientThread();if(closed.get())return false;if(!suspended)return true;
        if(!setOsrHidden(false))return false;
        if(!setBrowserAudioMuted(desiredMuted)){setOsrHidden(true);return false;}
        suspended=false;externalFramePacer.reset();setFocus(true);fr.eriniumgroup.mcef.client.web.WebBridge.browserResumed(this);return true;
    }

    // Data relating to popups and graphics
    // Marked as protected in-case a mod wants to extend MCEFBrowser and override the repaint logic
    protected ByteBuffer popupGraphics;
    protected Rectangle popupSize;
    protected boolean showPopup = false;
    protected boolean popupDrawn = false;

    public MCEFBrowser(MCEFClient client, String url, boolean transparent) {
        super(client.getHandle(), url, transparent, null);
        renderer = new MCEFRenderer(transparent);
        cursorChangeListener = (cefCursorID) -> setCursor(CefCursorType.fromId(cefCursorID));

        MCEF.register(this);
        Minecraft.getInstance().submit(renderer::initialize);
    }

    /**
     * Applique la cadence maximale des peintures de ce navigateur. Ne lève jamais : un navigateur en cours de
     * fermeture ou un natif ancien laisse simplement la cadence inchangée.
     */
    public void applyGuiFrameRate(GuiFrameRate rate) {
        // En pilotage externe des images, CEF ignore cette cadence : le métronome (pumpExternalFrame) la porte.
        if (MCEF.isExternalFrames()) return;
        try {
            setWindowlessFrameRate(Math.min(pageFrameRateCap,GuiFrameRate.effective(rate, false).fps()));
        } catch (RuntimeException e) {
            MCEF.getLogger().warn("Could not set the GUI frame rate to " + rate.fps(), e);
        }
    }

    /**
     * Pilotage externe des images : à appeler à chaque rendu du jeu ; demande une image à Chromium quand la cadence
     * voulue l'exige. Ne lève jamais (un navigateur en cours de fermeture ignore la demande).
     */
    void pumpExternalFrame(long nowNanos, int fps) {
        if (closed.get()||suspended||!externalFramePacer.tick(nowNanos, Math.min(fps,pageFrameRateCap))) return;
        try {
            sendExternalBeginFrame();
        } catch (RuntimeException e) {
            MCEF.getLogger().warn("Could not send an external begin frame", e);
        }
    }

    /** @return le nombre de peintures reçues de Chromium sur la dernière seconde. */
    public double getPaintsPerSecond() {
        return paintMeter.paintsPerSecond(System.nanoTime());
    }

    /** @return le nombre de peintures reçues de Chromium depuis la création du navigateur. */
    public long getTotalPaints() {
        return paintMeter.totalPaints();
    }

    public MCEFRenderer getRenderer() {
        return renderer;
    }

    public MCEFCursorChangeListener getCursorChangeListener() {
        return cursorChangeListener;
    }

    public void setCursorChangeListener(MCEFCursorChangeListener cursorChangeListener) {
        this.cursorChangeListener = cursorChangeListener;
    }

    public boolean usingBrowserControls() {
        return browserControls;
    }

    /**
     * Enabling browser controls tells MCEF to mimic the behavior of an actual browser.
     * CTRL+R for reload, CTRL+Left for back, CTRL+Right for forward, etc...
     *
     * @param browserControls whether browser controls should be enabled
     * @return the browser instance
     */
    public MCEFBrowser useBrowserControls(boolean browserControls) {
        this.browserControls = browserControls;
        return this;
    }

    public MCEFDragContext getDragContext() {
        return dragContext;
    }

    private ViewportScale viewport=new ViewportScale(1,1,1);
    private Rectangle popupDip;
    private Rectangle popupRestore;
    private static final long MAX_PAINT_BYTES=128_000_000L;

    @Override public void onPopupShow(CefBrowser browser,boolean show){
        super.onPopupShow(browser,show);showPopup=show;
        if(!show){popupRestore=popupSize;popupDrawn=false;popupGraphics=null;popupSize=null;popupDip=null;invalidate();}
    }
    @Override public void onPopupSize(CefBrowser browser,Rectangle size){
        super.onPopupSize(browser,size);
        if(popupSize!=null){popupRestore=new Rectangle(popupSize);invalidate();}
        popupDip=new Rectangle(size);popupSize=null;popupDrawn=false;popupGraphics=null;
    }
    private static int paintBytes(ByteBuffer buffer,int w,int h){
        long size=(long)w*h*4;
        return w>0&&h>0&&size<=MAX_PAINT_BYTES&&size<=buffer.remaining()?(int)size:0;
    }
    private void upload(ByteBuffer pixels,int stride,Rectangle destination,Rectangle source){
        if(destination.isEmpty()||source.isEmpty())return;
        RenderSystem.pixelStore(GL_UNPACK_ROW_LENGTH,stride);
        RenderSystem.pixelStore(GL_UNPACK_SKIP_PIXELS,source.x);
        RenderSystem.pixelStore(GL_UNPACK_SKIP_ROWS,source.y);
        renderer.onPaint(pixels,destination.x,destination.y,destination.width,destination.height);
    }
    private void drawPopup(){
        if(!showPopup||!popupDrawn||popupGraphics==null||popupSize==null)return;
        var clipped=popupSize.intersection(new Rectangle(0,0,lastWidth,lastHeight));
        if(clipped.isEmpty())return;
        upload(popupGraphics,popupSize.width,clipped,new Rectangle(clipped.x-popupSize.x,clipped.y-popupSize.y,clipped.width,clipped.height));
    }
    @Override public void onPaint(CefBrowser browser,boolean popup,Rectangle[] dirtyRects,ByteBuffer buffer,int width,int height){
        if(closed.get()||suspended||dirtyRects.length==0||paintBytes(buffer,width,height)==0||renderer.getTextureID()==0)return;
        if(!popup){
            paintMeter.onPaint(System.nanoTime());
            if(!guiFrameRateApplied){guiFrameRateApplied=true;applyGuiFrameRate(MCEF.getGuiFrameRate());}
        }
        // Keep row/skip state from leaking into native item and HUD texture uploads.
        int oldRow=glGetInteger(GL_UNPACK_ROW_LENGTH),oldX=glGetInteger(GL_UNPACK_SKIP_PIXELS),oldY=glGetInteger(GL_UNPACK_SKIP_ROWS);
        try{
            RenderSystem.bindTexture(renderer.getTextureID());
            if(!popup){
                if(lastWidth!=width||lastHeight!=height){lastWidth=width;lastHeight=height;renderer.onPaint(buffer,width,height);popupRestore=null;}
                else{
                    var page=new Rectangle(0,0,width,height);
                    for(Rectangle rect:dirtyRects){var clipped=rect.intersection(page);upload(buffer,width,clipped,clipped);}
                    if(popupRestore!=null){var clipped=popupRestore.intersection(page);upload(buffer,width,clipped,clipped);popupRestore=null;}
                }
                drawPopup();
            }else if(showPopup&&popupDip!=null){
                int bytes=paintBytes(buffer,width,height);if(bytes>16_777_216)return;
                popupSize=viewport.popup(popupDip,width,height);
                if(popupGraphics==null||popupGraphics.capacity()!=bytes)popupGraphics=ByteBuffer.allocateDirect(bytes);
                var from=buffer.duplicate();from.limit(from.position()+bytes);popupGraphics.clear();popupGraphics.put(from);popupGraphics.flip();
                popupDrawn=true;drawPopup();
            }
        }finally{
            RenderSystem.pixelStore(GL_UNPACK_ROW_LENGTH,oldRow);RenderSystem.pixelStore(GL_UNPACK_SKIP_PIXELS,oldX);RenderSystem.pixelStore(GL_UNPACK_SKIP_ROWS,oldY);
        }
    }

    /** Legacy physical-pixel view at the default factor. */
    public void resize(int width,int height){resize(width,height,viewport.factor());}
    /** Opt-in logical scale; false when the loaded native cannot change the screen info. */
    public boolean resize(int width,int height,double factor){
        clientThread();
        var next=new ViewportScale(width,height,factor);var previous=viewport;
        if(next.equals(previous))return true;
        viewport=next;browser_rect_.setBounds(0,0,next.viewWidth(),next.viewHeight());
        if(Double.compare(factor,previous.factor())!=0&&!setOsrDeviceScaleFactor(factor)){
            viewport=previous;browser_rect_.setBounds(0,0,previous.viewWidth(),previous.viewHeight());return false;
        }
        popupRestore=popupSize;popupSize=null;popupDip=null;popupGraphics=null;popupDrawn=false;showPopup=false;
        wasResized(next.viewWidth(),next.viewHeight());return true;
    }

    // Inputs
    public void sendKeyPress(int keyCode, long scanCode, int modifiers) {
        if(suspended||closed.get())return;
        if (browserControls) {
            if (modifiers == GLFW_MOD_CONTROL) {
                if (keyCode == GLFW_KEY_R) {
                    reload();
                    return;
                } else if (keyCode == GLFW_KEY_EQUAL) {
                    if (getZoomLevel() < 9) setZoomLevel(getZoomLevel() + 1);
                    return;
                } else if (keyCode == GLFW_KEY_MINUS) {
                    if (getZoomLevel() > -9) setZoomLevel(getZoomLevel() - 1);
                    return;
                } else if (keyCode == GLFW_KEY_0) {
                    setZoomLevel(0);
                    return;
                }
            } else if (modifiers == GLFW_MOD_ALT) {
                if (keyCode == GLFW_KEY_LEFT && canGoBack()) {
                    goBack();
                    return;
                } else if (keyCode == GLFW_KEY_RIGHT && canGoForward()) {
                    goForward();
                    return;
                }
            }
        }

        if(MCEFPlatform.getPlatform().isWindows()&&physicalKey(keyCode)&&
                sendWindowsPhysicalKey(keyCode,false,modifiers,mappedPhysicalKeys.contains(keyCode))){mappedPhysicalKeys.add(keyCode);return;}
        CefKeyEvent e = new CefKeyEvent(CefKeyEvent.KEY_PRESS, keyCode, (char) keyCode, modifiers);
        e.scancode = scanCode;
        sendKeyEvent(e);
        // GLFW does not emit a character callback for Enter. Windows OSR needs WM_CHAR for text insertion.
        if ((keyCode == GLFW_KEY_ENTER || keyCode == GLFW_KEY_KP_ENTER)
                && (modifiers & (GLFW_MOD_CONTROL | GLFW_MOD_ALT | GLFW_MOD_SUPER)) == 0
                && MCEFPlatform.getPlatform().isWindows()) sendKeyTyped((char) 13, modifiers);
    }

    public void sendKeyRelease(int keyCode, long scanCode, int modifiers) {
        if(suspended||closed.get())return;
        if (browserControls) {
            if (modifiers == GLFW_MOD_CONTROL) {
                if (keyCode == GLFW_KEY_R) return;
                else if (keyCode == GLFW_KEY_EQUAL) return;
                else if (keyCode == GLFW_KEY_MINUS) return;
                else if (keyCode == GLFW_KEY_0) return;
            } else if (modifiers == GLFW_MOD_ALT) {
                if (keyCode == GLFW_KEY_LEFT && canGoBack()) return;
                else if (keyCode == GLFW_KEY_RIGHT && canGoForward()) return;
            }
        }

        if(mappedPhysicalKeys.remove(keyCode)&&sendWindowsPhysicalKey(keyCode,true,modifiers,false))return;
        CefKeyEvent e = new CefKeyEvent(CefKeyEvent.KEY_RELEASE, keyCode, (char) keyCode, modifiers);
        e.scancode = scanCode;
        sendKeyEvent(e);
    }

    public void sendKeyTyped(char c, int modifiers) {
        if(suspended||closed.get())return;
        if (browserControls) {
            if (modifiers == GLFW_MOD_CONTROL) {
                if ((int) c == GLFW_KEY_R) return;
                else if ((int) c == GLFW_KEY_EQUAL) return;
                else if ((int) c == GLFW_KEY_MINUS) return;
                else if ((int) c == GLFW_KEY_0) return;
            } else if (modifiers == GLFW_MOD_ALT) {
                if ((int) c == GLFW_KEY_LEFT && canGoBack()) return;
                else if ((int) c == GLFW_KEY_RIGHT && canGoForward()) return;
            }
        }

        CefKeyEvent e = new CefKeyEvent(CefKeyEvent.KEY_TYPE, c, c, modifiers);
        sendKeyEvent(e);
    }

    public void sendMouseMove(int mouseX, int mouseY) {sendMouseMove(mouseX,mouseY,currentMouseModifiers());}
    public void sendMouseMove(int mouseX,int mouseY,int modifiers) {
        if(suspended||closed.get())return;mouseX=viewport.x(mouseX);mouseY=viewport.y(mouseY);
        CefMouseEvent e = new CefMouseEvent(CefMouseEvent.MOUSE_MOVED, mouseX, mouseY, 0, 0, dragContext.getVirtualModifiers(btnMask)|keyboardModifiers(modifiers));
        sendMouseEvent(e);

        if (dragContext.isDragging())
            this.dragTargetDragOver(new Point(mouseX, mouseY), keyboardModifiers(modifiers), dragContext.getMask());
    }

    public void sendMousePress(int mouseX, int mouseY, int button) {sendMousePress(mouseX,mouseY,button,currentMouseModifiers());}
    public void sendMousePress(int mouseX,int mouseY,int button,int modifiers) {
        if(suspended||closed.get())return;mouseX=viewport.x(mouseX);mouseY=viewport.y(mouseY);
        final int count=clicks.press(button,mouseX,mouseY,System.nanoTime());if(count==0)return;
        // for some reason, middle and right are swapped in MC
        if (button == 1) button = 2;
        else if (button == 2) button = 1;

        if (button == 0) btnMask |= CefMouseEvent.BUTTON1_MASK;
        else if (button == 1) btnMask |= CefMouseEvent.BUTTON2_MASK;
        else if (button == 2) btnMask |= CefMouseEvent.BUTTON3_MASK;

        CefMouseEvent e = new CefMouseEvent(GLFW_PRESS, mouseX, mouseY, count, button, btnMask|keyboardModifiers(modifiers));
        sendMouseEvent(e);
    }

    public void sendMouseRelease(int mouseX, int mouseY, int button) {sendMouseRelease(mouseX,mouseY,button,currentMouseModifiers());}
    public void sendMouseRelease(int mouseX,int mouseY,int button,int modifiers) {
        if(suspended||closed.get())return;mouseX=viewport.x(mouseX);mouseY=viewport.y(mouseY);
        final int count=clicks.release(button);if(count==0)return;
        // For some reason, middle and right are swapped in MC
        if (button == 1) button = 2;
        else if (button == 2) button = 1;

        if (button == 0 && (btnMask & CefMouseEvent.BUTTON1_MASK) != 0) btnMask ^= CefMouseEvent.BUTTON1_MASK;
        else if (button == 1 && (btnMask & CefMouseEvent.BUTTON2_MASK) != 0) btnMask ^= CefMouseEvent.BUTTON2_MASK;
        else if (button == 2 && (btnMask & CefMouseEvent.BUTTON3_MASK) != 0) btnMask ^= CefMouseEvent.BUTTON3_MASK;

        CefMouseEvent e = new CefMouseEvent(GLFW_RELEASE, mouseX, mouseY, count, button, btnMask|keyboardModifiers(modifiers));
        sendMouseEvent(e);

        // drag&drop
        if (dragContext.isDragging()) {
            if (button == 0) {
                finishDraggingDip(mouseX,mouseY);
            }
        }
    }

    // TODO: smooth scrolling
    public void sendMouseWheel(int mouseX, int mouseY, double amount, int modifiers) {
        if(suspended||closed.get())return;mouseX=viewport.x(mouseX);mouseY=viewport.y(mouseY);
        if (browserControls) {
            if ((modifiers & GLFW_MOD_CONTROL) != 0) {
                if (amount > 0) {
                    if (getZoomLevel() < 9) setZoomLevel(getZoomLevel() + 1);
                } else if (getZoomLevel() > -9) setZoomLevel(getZoomLevel() - 1);
                return;
            }
        }

        // macOS generally has a slow scroll speed that feels more natural with their magic mice / trackpads
        if (!MCEFPlatform.getPlatform().isMacOS()) {
            // This removes the feeling of "smooth scroll"
            if (amount < 0) {
                amount = Math.floor(amount);
            } else {
                amount = Math.ceil(amount);
            }

            // This feels about equivalent to chromium with smooth scrolling disabled -ds58
            amount = amount * 3;
        }

        CefMouseWheelEvent e = new CefMouseWheelEvent(CefMouseWheelEvent.WHEEL_UNIT_SCROLL, mouseX, mouseY, amount, btnMask|keyboardModifiers(modifiers));
        sendMouseWheelEvent(e);
    }

    // Drag & drop
    @Override
    public boolean startDragging(CefBrowser browser, CefDragData dragData, int mask, int x, int y) {
        dragContext.startDragging(dragData, mask);
        this.dragTargetDragEnter(dragContext.getDragData(), new Point(x, y), btnMask, dragContext.getMask());
        // Indicates to CEF to not handle the drag event natively
        // reason: native drag handling doesn't work with off screen rendering
        return false;
    }

    @Override
    public void updateDragCursor(CefBrowser browser, int operation) {
        if (dragContext.updateCursor(operation))
            // If the cursor to display for the drag event changes, then update the cursor
            this.onCursorChange(this, dragContext.getVirtualCursor(dragContext.getActualCursor()));

        super.updateDragCursor(browser, operation);
    }

    // Expose drag & drop functions
    public void startDragging(CefDragData dragData, int mask, int x, int y) { // Overload since the JCEF method requires a browser, which then goes unused
        startDragging(this,dragData,mask,viewport.x(x),viewport.y(y));
    }

    public void finishDragging(int x,int y){finishDraggingDip(viewport.x(x),viewport.y(y));}
    private void finishDraggingDip(int x,int y) {
        dragTargetDrop(new Point(x, y), btnMask);
        dragTargetDragLeave();
        dragContext.stopDragging();
        this.onCursorChange(this, dragContext.getActualCursor());
    }

    public void cancelDrag() {
        dragTargetDragLeave();
        dragContext.stopDragging();
        this.onCursorChange(this, dragContext.getActualCursor());
    }

    // Closing
    public void close() {
        if(!closed.compareAndSet(false,true))return;
        fr.eriniumgroup.mcef.client.web.WebBridge.browserClosed(this);
        MCEF.unregister(this);
        renderer.cleanup();
        cursorChangeListener.onCursorChange(0);
        super.close(true);
    }

    void onNativeClosed(){if(closed.compareAndSet(false,true)){MCEF.unregister(this);Minecraft.getInstance().tell(renderer::cleanup);}}
    @Override
    protected void finalize() throws Throwable {
        Minecraft.getInstance().submit(renderer::cleanup);
        super.finalize();
    }

    // Cursor handling
    @Override
    public boolean onCursorChange(CefBrowser browser, int cursorType) {
        cursorType = dragContext.getVirtualCursor(cursorType);
        cursorChangeListener.onCursorChange(cursorType);
        return super.onCursorChange(browser, cursorType);
    }

    public void setCursor(CefCursorType cursorType) {
        if (cursorType == CefCursorType.NONE) {
            GLFW.glfwSetInputMode(Minecraft.getInstance().getWindow().getWindow(), GLFW_CURSOR, GLFW_CURSOR_HIDDEN);
        } else {
            GLFW.glfwSetInputMode(Minecraft.getInstance().getWindow().getWindow(), GLFW_CURSOR, GLFW_CURSOR_NORMAL);
            GLFW.glfwSetCursor(Minecraft.getInstance().getWindow().getWindow(), MCEF.getGLFWCursorHandle(cursorType));
        }
    }
}
