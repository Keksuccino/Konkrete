package de.keksuccino.persephone.hud.find;

import org.jetbrains.annotations.NotNull;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Creates the IDs of parts out of the names in the code of their mod. So the same part gets the same ID on every computer, no matter where it is, how it looks, or what was visible first.
 */
final class PartNamer {

    /** These only tell that something gets drawn, but not what it is. */
    private static final Set<String> GENERIC = words("""
            render draw extract submit paint display show state hud overlay gui ui layer layers screen element elements widget module modules mod on init initialize client common impl abstract base default
            event events handler handle manager callback callbacks renderer renderers mixin mixins in game ingame post pre after before all the main internal helper helpers utils util component components
            custom register lambda static clinit run call invoke accept apply get set do with to of and by content contents context graphics tick frame new instance vanilla minecraft fabric neoforge forge
            constructor drawer view controller service provider factory entry entries object item items part parts status info platform proxy api core function functions method compat compatibility hook hooks begin blit
            string strings text texts rect rectangle quad box textured texture textures modal sprite sprites image blitk fill layered""");
    /** What most HUD mods show. A method with one of these words in its name says more than all others. */
    private static final Set<String> SUBJECTS = words("""
            armor armour equipment durability potion potions effect effects buff minimap map radar waypoint waypoints compass direction coordinates coords position biome fps tps ping cps memory cpu gpu ram
            clock time day date season weather temperature thirst speed speedometer elevation light inventory hotbar hand keystrokes keys mouse crosshair target tooltip health hearts hunger food saturation
            exhaustion oxygen mount vehicle boat doll paper player players scoreboard tab boss bossbar combo reach damage indicator pickup notification toast followers offers trades trade music song lyrics
            voice group guide timer timers counter deaths arrows experience chat subtitle title movement sprint sneak server resources upgrades generator pack sign distance playtime entities totem""");
    /** Nearly every method that draws something starts with one of these. */
    private static final Set<String> VERBS = words("render draw extract submit paint display show on do before after handle");
    private static final Pattern WORD_BORDER = Pattern.compile("[^A-Za-z0-9]+|(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])|(?<=[A-Z0-9])(?=HUD)");
    static final String NAMELESS = PartFinder.NAMELESS;

    private PartNamer() {
    }

    @NotNull
    private static Set<String> words(@NotNull String text) {
        return Set.of(text.split("\\s+"));
    }

    /**
     * @param names the first one that isn't taken becomes the ID
     * @param isTaken tells if another part already has an ID
     */
    @NotNull
    static String createId(@NotNull String modId, @NotNull List<String> names, @NotNull Predicate<? super String> isTaken) {
        for (String name : names) if (!isTaken.test(modId + ":" + name)) return modId + ":" + name;
        String id = modId + ":" + names.getFirst();
        int number = 2;
        while (isTaken.test(id + "_" + number)) number++;
        return id + "_" + number;
    }

    /**
     * Returns names for everything that a mod draws at one place, where the first one is the best one.
     */
    @NotNull
    static List<String> getHostNames(@NotNull CodePath path) {
        String host = CodePath.removeNamespace(path.host());
        // Somebody chose this name on purpose, so it's better than everything that the code says
        if (CodePath.isLayer(path.host())) return List.of(host);
        Set<String> names = new LinkedHashSet<>();
        List<String> methodWords = getTellingWords(path.modId(), path.steps().getFirst().code());
        if (isSubject(methodWords)) addName(names, methodWords);
        names.add(NAMELESS);
        // Something that a mod adds to the food bar is most likely not another food bar, so this is only better than a number
        addName(names, getTellingWords(path.modId(), host));
        addName(names, methodWords);
        return List.copyOf(names);
    }

    /**
     * @param object the ID of the object, or its class
     */
    @NotNull
    static List<String> getObjectNames(@NotNull String modId, @NotNull String object) {
        List<String> words = split(CodePath.removeNamespace(object));
        Set<String> names = new LinkedHashSet<>();
        // Also single letters, because some mods have one object for every axis
        addName(names, words.stream().filter(word -> !GENERIC.contains(word) && !isFromMod(modId, word)).toList());
        addName(names, words);
        names.add(NAMELESS);
        return List.copyOf(names);
    }

    /**
     * @param code classes and methods, like {@code ArmorHud#draw}
     */
    @NotNull
    static List<String> getMethodNames(@NotNull String modId, @NotNull List<String> code) {
        List<List<String>> telling = code.stream().map(name -> getTellingWords(modId, name)).filter(words -> !words.isEmpty()).toList();
        Set<String> names = new LinkedHashSet<>();
        telling.stream().filter(PartNamer::isSubject).findFirst().ifPresent(words -> addName(names, words));
        if (!telling.isEmpty()) addName(names, telling.getLast());
        if (names.isEmpty()) {
            // Better than nothing, and always the same
            List<String> lastWords = split(code.getLast().substring(code.getLast().indexOf('#') + 1));
            addName(names, lastWords.stream().dropWhile(VERBS::contains).toList());
            addName(names, lastWords);
            names.add(NAMELESS);
        }
        return List.copyOf(names);
    }

    private static boolean isSubject(@NotNull List<String> words) {
        return words.stream().anyMatch(SUBJECTS::contains);
    }

    private static void addName(@NotNull Set<String> names, @NotNull List<String> words) {
        if (!words.isEmpty()) names.add(toId(words));
    }

    /**
     * Returns the words that say something about the part. The mod ID is already in front of every ID, so its words don't have to be there again.
     */
    @NotNull
    private static List<String> getTellingWords(@NotNull String modId, @NotNull String name) {
        return split(name).stream().filter(word -> (word.length() > 1) && !GENERIC.contains(word) && !isFromMod(modId, word)).distinct().toList();
    }

    private static boolean isFromMod(@NotNull String modId, @NotNull String word) {
        return (word.length() > 2) && modId.contains(word);
    }

    /** Turns {@code drawArmorHUD} into {@code draw}, {@code armor} and {@code hud}. */
    @NotNull
    private static List<String> split(@NotNull String name) {
        return Stream.of(WORD_BORDER.split(name)).filter(word -> !word.isEmpty()).map(word -> word.toLowerCase(Locale.ROOT)).toList();
    }

    @NotNull
    private static String toId(@NotNull List<String> words) {
        return words.stream().collect(Collectors.joining("_"));
    }

}
