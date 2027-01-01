package de.keksuccino.persephone.hud;

/**
 * Creates all parts that don't have to show up first. Everything that could ask for parts has to call {@link #load()} before.
 */
final class PartLoader {

    private static boolean loaded;

    private PartLoader() {
    }

    static synchronized void load() {
        if (loaded) return;
        loaded = true;
        VanillaHudParts.load();
        UsualPlaces.apply();
        HudFileParts.createAll();
        GuessedParts.load();
        PartStorage.load();
    }

}
