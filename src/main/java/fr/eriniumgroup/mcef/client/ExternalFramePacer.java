package fr.eriniumgroup.mcef.client;

/**
 * Métronome des images demandées à Chromium en pilotage externe : dit à chaque passage du rendu du jeu s'il faut
 * demander une image. Au plus une image par passage (deux demandes dans le même passage n'afficheraient qu'une image),
 * et jamais de rafale de rattrapage après un gel. Non synchronisé : un seul fil (le fil de rendu).
 */
public final class ExternalFramePacer {
    private static final long SECONDE = 1_000_000_000L;
    /** Au-delà de ce retard (1/30 s), on repart de l'instant présent au lieu de rattraper. */
    private static final long RETARD_MAX = SECONDE / 30;

    private long prochain;
    private boolean demarre;

    /**
     * @param nowNanos instant du passage ({@code System.nanoTime()})
     * @param fps cadence voulue, 1 ou plus
     * @return vrai s'il faut demander une image à ce passage
     */
    public void reset(){demarre=false;prochain=0;}
    public boolean tick(long nowNanos, int fps) {
        long intervalle = SECONDE / Math.max(1, fps);
        if (!demarre) {
            demarre = true;
            prochain = nowNanos + intervalle;
            return true;
        }
        if (nowNanos < prochain) return false;
        prochain += intervalle;
        if (prochain < nowNanos - RETARD_MAX) prochain = nowNanos + intervalle;
        return true;
    }
}
