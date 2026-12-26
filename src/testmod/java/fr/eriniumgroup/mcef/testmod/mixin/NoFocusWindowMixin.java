package fr.eriniumgroup.mcef.testmod.mixin;

import com.mojang.blaze3d.platform.Window;
import fr.eriniumgroup.mcef.testmod.SecondScreenWindow;
import fr.eriniumgroup.mcef.testmod.TestFlag;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Essai seulement. La fenêtre de l'essai ne prend jamais le premier plan : créée cachée et sans focus, placée sur le
 * second écran s'il y en a un, puis montrée sans être activée.
 */
@Mixin(value = Window.class, remap = false)
public abstract class NoFocusWindowMixin {

    @Shadow
    @Final
    private long window;

    @Redirect(method = "<init>", remap = false,
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwDefaultWindowHints()V", remap = false))
    private void eriniumMcef$sansFocus() {
        GLFW.glfwDefaultWindowHints();
        if (TestFlag.active()) {
            GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
            GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
            GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
        }
    }

    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void eriniumMcef$montrer(CallbackInfo ci) {
        if (TestFlag.active()) {
            SecondScreenWindow.montrer(window);
        }
    }
}
