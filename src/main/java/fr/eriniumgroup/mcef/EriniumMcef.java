package fr.eriniumgroup.mcef;

import net.minecraftforge.fml.common.Mod;

/**
 * Point d'entrée de la bibliothèque. Il est volontairement vide : tout se passe côté client, par les mixins de
 * {@code mixin/client} et par l'API de {@code client}. Sur un serveur dédié, le mod se charge et ne fait rien.
 * Cette classe ne doit donc jamais référencer {@code client} ni {@code org.cef}.
 */
@Mod(EriniumMcef.MOD_ID)
public final class EriniumMcef {
    public static final String MOD_ID = "erinium_mcef";
}
