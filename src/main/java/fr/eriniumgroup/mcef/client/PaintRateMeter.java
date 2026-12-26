package fr.eriniumgroup.mcef.client;

import java.util.ArrayDeque;

/**
 * Compte les peintures reçues de Chromium sur la dernière seconde (fenêtre glissante).
 * Les horodatages viennent de {@code System.nanoTime()}. Non synchronisée : à utiliser depuis le seul fil de rendu.
 */
public final class PaintRateMeter {
    private static final long FENETRE_NANOS = 1_000_000_000L;

    private final ArrayDeque<Long> peintures = new ArrayDeque<>();
    private long total;

    public void onPaint(long nowNanos) {
        total++;
        peintures.addLast(nowNanos);
        purger(nowNanos);
    }

    /** @return le nombre de peintures des dernières {@value #FENETRE_NANOS} ns avant {@code nowNanos} (0 si aucune). */
    public double paintsPerSecond(long nowNanos) {
        purger(nowNanos);
        return peintures.size();
    }

    /** @return le nombre de peintures reçues depuis la création, sans fenêtre. */
    public long totalPaints() {
        return total;
    }

    private void purger(long nowNanos) {
        while (!peintures.isEmpty() && nowNanos - peintures.peekFirst() >= FENETRE_NANOS) {
            peintures.removeFirst();
        }
    }
}
