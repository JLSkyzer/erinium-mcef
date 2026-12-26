package fr.eriniumgroup.mcef.testmod;

/** L'essai ne s'active que sur la propriété posée par les lancements testClient et testServer. */
public final class TestFlag {
    private TestFlag() {
    }

    public static boolean active() {
        return Boolean.getBoolean("erinium_mcef.test");
    }
}
