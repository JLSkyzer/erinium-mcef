package fr.eriniumgroup.mcef.testmod.mixin;

import fr.eriniumgroup.mcef.testmod.TestFlag;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Essai seulement. Pendant l'essai, le jeu n'écoute pas la souris de la machine et ne capture pas le curseur : la
 * personne qui passe sur sa fenêtre le piloterait et fausserait le résultat.
 */
@Mixin(value = MouseHandler.class, remap = false)
public abstract class NoMouseMixin {

    @Inject(method = {"onMove", "onPress", "onScroll", "onDrop", "grabMouse"}, at = @At("HEAD"), cancellable = true,
            remap = false, require = 5)
    private void eriniumMcef$sourde(CallbackInfo ci) {
        if (TestFlag.active()) {
            ci.cancel();
        }
    }
}
