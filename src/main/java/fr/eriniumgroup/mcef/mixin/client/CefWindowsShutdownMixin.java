// Fichier de MCEF 2.1.6 (CinemaMod Group) modifié par Erinium en décembre 2026 : voir THIRD_PARTY.md.
package fr.eriniumgroup.mcef.mixin.client;

import fr.eriniumgroup.mcef.client.MCEF;
import fr.eriniumgroup.mcef.client.JcefProcesses;
import fr.eriniumgroup.mcef.client.MCEFPlatform;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;


/**
 * Mixin justifie : aucun evenement Forge ne passe apres la fermeture complete du client ;
 * il faut achever les processus jcef_helper restes ouverts sous Windows. Cible : Minecraft#close (Forge 47, 1.20.1).
 * Source : MCEF 2.1.6 (CinemaMod), LGPL-2.1, modifié dans erinium_mcef (voir THIRD_PARTY.md).
 */
@Mixin(Minecraft.class)
public class CefWindowsShutdownMixin {
    /**
     * Solution provisoire contre les processus JCEF restés ouverts sous Windows (idée de Blobanium, MCEF).
     * Modifié par Erinium : l'original achevait par nom (taskkill /IM) tous les jcef_helper.exe du PC,
     * y compris ceux d'un autre Minecraft lancé en même temps. On n'achève plus que les enfants de ce jeu.
     */
    @Inject(at = @At("TAIL"), method = "close")
    public void close(CallbackInfo ci) {
        if (MCEFPlatform.getPlatform().isWindows()) {
            try {
                JcefProcesses.killOwnHelpers();
            } catch (Exception e) {
                MCEF.getLogger().error("Unable to stop the JCEF helper processes. There may be lingering processes.", e);
            }
        }
    }
}
