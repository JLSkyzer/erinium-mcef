package fr.eriniumgroup.mcef.client;

/**
 * Cadence maximale des pages web des GUI, choisie par le joueur.
 * CEF 116 plafonne le rendu hors écran à 60 images par seconde (30 par défaut) tant que Chromium compose par le GPU.
 * Le 120 passe par le pilotage externe des images et la composition logicielle :
 * il se décide au démarrage du jeu et coûte du processeur ; il ne peut donc pas s'appliquer à chaud.
 */
public enum GuiFrameRate {
    FPS_30(30),
    FPS_60(60),
    FPS_120(120);

    /** Plafond de {@code SetWindowlessFrameRate} dans CEF 116. */
    private static final int PLAFOND_CEF = 60;

    /** Valeur prise quand le réglage est absent ou illisible. */
    public static final GuiFrameRate DEFAULT = FPS_60;

    private final int fps;

    GuiFrameRate(int fps) {
        this.fps = fps;
    }

    public int fps() {
        return fps;
    }

    /** @return vrai si cette cadence exige le pilotage externe des images (donc un démarrage du jeu dans ce mode). */
    public boolean needsExternalFrames() {
        return fps > PLAFOND_CEF;
    }

    /**
     * @param externalFrames vrai si le jeu a démarré en pilotage externe des images
     * @return la cadence réellement produite pour la cadence demandée {@code wanted}
     */
    public static GuiFrameRate effective(GuiFrameRate wanted, boolean externalFrames) {
        if (externalFrames || !wanted.needsExternalFrames()) return wanted;
        return FPS_60;
    }

    /** @return la cadence désignée par {@code raw}, ou {@link #DEFAULT} si le texte est absent, illisible ou hors choix. */
    public static GuiFrameRate parse(String raw) {
        if (raw == null) return DEFAULT;
        String texte = raw.trim();
        for (GuiFrameRate valeur : values()) {
            if (Integer.toString(valeur.fps).equals(texte)) return valeur;
        }
        return DEFAULT;
    }
}
