package fr.eriniumgroup.mcef.client.web;

import org.lwjgl.glfw.GLFW;

/** Game screens must not surrender state to browser reload/zoom shortcuts. */
public final class BrowserShortcutPolicy {
    private BrowserShortcutPolicy(){}
    static boolean blocked(int key,int modifiers){
        boolean ctrl=(modifiers&(GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_SUPER))!=0&&(modifiers&GLFW.GLFW_MOD_ALT)==0;
        return key==GLFW.GLFW_KEY_F5||ctrl&&(key==GLFW.GLFW_KEY_R||key==GLFW.GLFW_KEY_EQUAL||key==GLFW.GLFW_KEY_MINUS||key==GLFW.GLFW_KEY_0||key==GLFW.GLFW_KEY_KP_ADD||key==GLFW.GLFW_KEY_KP_SUBTRACT||key==GLFW.GLFW_KEY_KP_0);
    }
}
