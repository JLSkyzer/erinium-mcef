package fr.eriniumgroup.mcef.client;

import java.util.Locale;

/** Filtre des processus d'aide de Chromium (jcef_helper) à achever à la fermeture du jeu. */
public final class JcefProcesses {
    private static final String NOM_SOUS_WINDOWS = "jcef_helper.exe";

    private JcefProcesses() {
    }

    /** @return vrai si la ligne de commande désigne exactement l'exécutable jcef_helper.exe. */
    public static boolean isJcefHelper(String command) {
        if (command == null) return false;
        int coupure = Math.max(command.lastIndexOf('\\'), command.lastIndexOf('/'));
        String nom = command.substring(coupure + 1).toLowerCase(Locale.ROOT);
        return nom.equals(NOM_SOUS_WINDOWS);
    }

    /** Achève les processus jcef_helper enfants de ce jeu, et eux seuls. */
    public static void killOwnHelpers() {
        ProcessHandle.current().descendants()
                .filter(p -> isJcefHelper(p.info().command().orElse(null)))
                .forEach(ProcessHandle::destroyForcibly);
    }
}
