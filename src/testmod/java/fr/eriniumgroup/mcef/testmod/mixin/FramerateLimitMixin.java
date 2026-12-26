package fr.eriniumgroup.mcef.testmod.mixin;

import fr.eriniumgroup.mcef.testmod.TestFlag;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Essai seulement. Minecraft plafonne à 60 images par seconde tant qu'aucun monde n'est chargé : la mesure de cadence
 * des pages ne distinguerait pas « 120 atteint » d'un jeu plafonné.
 */
@Mixin(value = Minecraft.class, remap = false)
public abstract class FramerateLimitMixin {

    @Inject(method = "getFramerateLimit", at = @At("HEAD"), cancellable = true, remap = false)
    private void eriniumMcef$sansPlafond(CallbackInfoReturnable<Integer> cir) {
        if (TestFlag.active()) {
            // 260 = « illimite » dans les options du jeu : RenderSystem.limitDisplayFPS n'attend plus.
            cir.setReturnValue(260);
        }
    }
}
