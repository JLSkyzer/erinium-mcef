package fr.eriniumgroup.mcef.client.web;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;
import static org.junit.jupiter.api.Assertions.*;
class BrowserShortcutPolicyTest{
 @Test void blockBrowserReloadAndZoomButNotTyping(){
  assertTrue(BrowserShortcutPolicy.blocked(GLFW.GLFW_KEY_F5,0));
  assertTrue(BrowserShortcutPolicy.blocked(GLFW.GLFW_KEY_R,GLFW.GLFW_MOD_CONTROL));
  assertTrue(BrowserShortcutPolicy.blocked(GLFW.GLFW_KEY_KP_ADD,GLFW.GLFW_MOD_CONTROL));
  assertFalse(BrowserShortcutPolicy.blocked(GLFW.GLFW_KEY_R,0));
  assertFalse(BrowserShortcutPolicy.blocked(GLFW.GLFW_KEY_EQUAL,GLFW.GLFW_MOD_CONTROL|GLFW.GLFW_MOD_ALT));
  assertFalse(BrowserShortcutPolicy.blocked(GLFW.GLFW_KEY_C,GLFW.GLFW_MOD_CONTROL));
 }
}
