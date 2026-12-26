package fr.eriniumgroup.mcef.client;

import java.util.Locale;

/** Chemins de ressources du schéma {@code mod://} (logique pure, sans classe de Minecraft ni de CEF). */
final class ModSchemePaths {
    private ModSchemePaths() {
    }

    /** Faux pour un chemin qui remonte l'arborescence : une page reste dans le dossier html/ de son mod. */
    static boolean isSafe(String mod, String loc) {
        return !mod.contains("..") && !loc.contains("..");
    }

    /** Chemin de ressource sans barre initiale : un ClassLoader renvoie null pour « /assets/... ». */
    static String resourcePath(String mod, String loc) {
        return "assets/" + mod.toLowerCase(Locale.US) + "/html/" + loc.toLowerCase(Locale.US);
    }
}
