package org.openisle.creature;

/** Those of the game's 40 desires that are here so far. dataName is the record in info.dat; number is its place in the game's texts. */
public enum Desire {
    HUNGER("Hunger", "hunger", 5, 2, 0.5f),
    THIRST("DesireForWater", "thirst", 15, 1.7f, 0.43f),
    TIREDNESS("Tiredness", "tiredness", 9, 2, 0.5f),
    POO("UrgeToPoo", "needing to poo", 8, 1, 0.25f),
    CURIOSITY("Curiosity", "curiosity", 7, 0.3f, 0.08f),
    IMPRESS("DesireToImpress", "wanting to impress", 1, 0.8f, 0.2f),
    KINDNESS("DesireToBeNice", "kindness", 2, 0.8f, 0.2f),
    ANGER("Anger", "anger", 3, 0.8f, 0.2f),
    PLAY("Playfulness", "playfulness", 4, 0.75f, 0.19f),
    FEAR("Fear", "fear", 6, 0.92f, 0.23f),
    HEAL("UrgeToHealMyself", "being hurt", 16, 3, 0.75f),
    ATTENTION("DesireToAttractPlayersAttention", "wanting your attention", 18, 1, 0.25f),
    SHOW("DesireToManifestState", "wanting to be understood", 19, 0.45f, 0.11f),
    SCRATCH("DesireToScratch", "an itch", 22, 1, 0.25f),
    REST("DesireToRestWhenBored", "having nothing to do", 24, 0.5f, 0.13f),
    FRIENDS("DesireToBeFriends", "wanting company", 17, 0.85f, 0.21f),
    TEACH("EducateFriend", "wanting to teach", 33, 0.7f, 0.18f),
    MISS("MissFriend", "missing a friend", 38, 0.9f, 0.23f),
    OBEY("DesireToObeyPlayer", "doing as it is told", 25, 1, 0.25f),
    MIMIC("MimicPlayerDesire", "copying you", 34, 1, 0.25f);

    public final String dataName, title;
    public final int number;
    final float strength, trigger;                 // Ultimate's values, used if the file can't be read

    Desire(String dataName, String title, int number, float strength, float trigger) {
        this.dataName = dataName;
        this.title = title;
        this.number = number;
        this.strength = strength;
        this.trigger = trigger;
    }
}
