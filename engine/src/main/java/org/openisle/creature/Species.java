package org.openisle.creature;

/**
 * Every creature there is, in the order scripts number them, then the Ogre's other shapes. Files, voices and numbers are
 * the game's. What each likes to eat is our own starting point, not the game's data.
 */
public enum Species {
    APE("Ape", "Bape", "bape", 3, 0.9f, 0.35f, 0.15f), COW("Cow", "Bcow", "bcow", 13, 1, 0.05f, 0), TIGER("Tiger", "btiger", "btiger", 5, 0.1f, 0.9f, 0.4f),
    LEOPARD("Leopard", "bleopard", "btiger", 5, 0.1f, 0.9f, 0.4f), WOLF("Wolf", "bwolf", "bwolf", 4, 0.1f, 1, 0.4f), LION("Lion", "Blion", "btiger", 5, 0.1f, 0.9f, 0.4f),
    HORSE("Horse", "Bhorse", "bhorse", 7, 1, 0.05f, 0), TORTOISE("Tortoise", "btort", "btort", 28, 1, 0.1f, 0), ZEBRA("Zebra", "bzebra", "bhorse", 7, 1, 0.05f, 0),
    BEAR("Bear", "bbear", "bbear", 10, 0.6f, 0.6f, 0.2f), POLAR("Polar Bear", "BPolarBear", "bbear", 10, 0.2f, 0.9f, 0.3f), SHEEP("Sheep", "bsheep", "bsheep", 29, 1, 0, 0),
    CHIMP("Chimp", "bchimp", "bape", 3, 0.9f, 0.35f, 0.1f), OGRE("Ogre", "Bgreek", "bgreek", 43, 0.3f, 0.9f, 0.6f), MANDRILL("Mandrill", "bmandrill", "bape", 3, 0.9f, 0.4f, 0.15f),
    RHINO("Rhino", "brhino", "brhino", 44, 1, 0.05f, 0), GORILLA("Gorilla", "bgorilla", "bape", 3, 1, 0.2f, 0.05f), CHICKEN("Chicken", "bchicken", "bchicken", 38, 0.8f, 0.2f, 0),
    CROCODILE("Crocodile", "bcroc", "btort", 28, 0.05f, 1, 0.5f),
    OGRE_ORIGINAL("Ogre, original", "Bgreek1", "bgreek", 43, 0.3f, 0.9f, 0.6f), OGRE_ALIEN("Ogre, alien", "Bgreek2", "bgreek", 43, 0.3f, 0.9f, 0.6f), OGRE_GREMLIN("Ogre, gremlin", "Bgreek3", "bgreek", 43, 0.3f, 0.9f, 0.6f);

    public final String title, file;
    /** The bank its voice is in, and the number there of whoever the bank was made for. */
    public final String voice;
    public final int speaker;
    /** How much it likes the idea of eating each, before being taught anything. */
    final float trees, animals, villagers;

    Species(String title, String file, String voice, int speaker, float trees, float animals, float villagers) {
        this.title = title;
        this.file = file;
        this.voice = voice;
        this.speaker = speaker;
        this.trees = trees;
        this.animals = animals;
        this.villagers = villagers;
    }

    /** By the number scripts use; null if it isn't one of these. */
    public static Species numbered(int type) { return type >= 0 && type <= CROCODILE.ordinal() ? values()[type] : null; }
    public int number() { return ordinal() > CROCODILE.ordinal() ? OGRE.ordinal() : ordinal(); }
    public boolean ogre() { return number() == OGRE.ordinal(); }
    /** What info.dat calls it. */
    public String known() { return (this == SHEEP ? "Nice sheep" : this == POLAR ? "Polar bear" : ogre() ? "Ogre" : title) + " creature"; }
}
