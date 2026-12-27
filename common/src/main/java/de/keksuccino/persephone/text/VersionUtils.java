package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import java.util.Comparator;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compares version numbers like {@code 3.11.3}, {@code v2.0} or {@code 1.0.0-beta.2}. Works with every text and never throws exceptions.
 * <ul>
 *     <li>Missing parts count as 0, so {@code 1.0} and {@code 1.0.0} are the same.</li>
 *     <li>Versions that aren't finished are older than the finished one: {@code dev}, {@code nightly} and {@code snapshot}, then {@code alpha}, {@code beta},
 *     {@code milestone}, {@code pre} and {@code rc}. They can have an own number, like {@code beta.2}, {@code beta-2} or {@code rc1}.</li>
 *     <li>All other additions get ignored, like Minecraft versions, mod loaders, hashes and build numbers, so {@code 3.11.3-26.4-fabric}, {@code mc26.4-3.11.3}
 *     and {@code 3.11.3+build.5} are the same as {@code 3.11.3}.</li>
 * </ul>
 * Minecraft versions in front only get ignored with the {@code mc}, because they look like the version itself without it. Minecraft snapshots can't be told apart
 * from snapshots of the version, so {@code 3.11.3-26.4-snapshot-3} counts as unfinished.
 */
public final class VersionUtils {

    /** Works like {@link #compare(String, String)}. Different texts can count as equal, so don't use it for sorted sets and maps. */
    public static final Comparator<String> ORDER = VersionUtils::compare;

    // The patterns never give back parts of a match (++ and *+), because Java would run out of stack space for versions with thousands of parts
    private static final Pattern MINECRAFT_PREFIX = Pattern.compile("\\s*+mc\\d++(?:\\.\\d++)*+[-_ ]v?(?=\\d)", Pattern.CASE_INSENSITIVE);
    private static final Pattern RELEASE = Pattern.compile("\\d++(?:\\.\\d++)*+");
    /**
     * Finds the stage and its number. After a dash, underscore or space, the number can't have multiple parts, because then it is the Minecraft version, like in {@code beta-26.4}.
     * The single letters {@code a} and {@code b} need a number after them, and either the release or a separator in front of them. Otherwise, parts of hashes would count as stage.
     */
    private static final Pattern STAGE = Pattern.compile("(?<![a-z])(dev|nightly|snapshot|alpha|beta|milestone|pre-?release|preview|pre|rc|(?:\\G|(?<=[-._ ]))[ab](?=\\d++(?![a-z])))(?![a-z])(?:(?:\\.?|[-_ ](?!\\d++\\.\\d))(\\d++(?:\\.\\d++)*+))?", Pattern.CASE_INSENSITIVE);
    private static final int FINISHED_STAGE = 6;

    private VersionUtils() {
    }

    /**
     * @return A negative number if the first version is older, a positive number if it is newer, and 0 if both are the same.
     */
    public static int compare(@NotNull String first, @NotNull String second) {
        if (first.equals(second)) return 0;
        Version firstVersion = parse(first);
        Version secondVersion = parse(second);
        int result = compareNumbers(firstVersion.release(), secondVersion.release());
        if (result == 0) result = Integer.compare(firstVersion.stage(), secondVersion.stage());
        return (result != 0) ? result : compareNumbers(firstVersion.stageNumber(), secondVersion.stageNumber());
    }

    public static boolean isNewer(@NotNull String version, @NotNull String otherVersion) {
        return compare(version, otherVersion) > 0;
    }

    /**
     * @return If the version is the same as the minimum version or newer.
     */
    public static boolean isAtLeast(@NotNull String version, @NotNull String minimumVersion) {
        return compare(version, minimumVersion) >= 0;
    }

    @NotNull
    private static Version parse(@NotNull String text) {
        int buildStart = text.indexOf('+');
        String version = (buildStart >= 0) ? text.substring(0, buildStart) : text;
        Matcher minecraftPrefix = MINECRAFT_PREFIX.matcher(version);
        if (minecraftPrefix.lookingAt()) version = version.substring(minecraftPrefix.end());
        Matcher release = RELEASE.matcher(version);
        String releaseNumber = release.find() ? release.group() : "";
        Matcher stage = STAGE.matcher(version);
        // Starts right after the release instead of cutting it off, so the checks for what is in front of the stage still see it
        if (stage.find(releaseNumber.isEmpty() ? 0 : release.end())) return new Version(releaseNumber, getStageRank(stage.group(1)), StringUtils.emptyIfNull(stage.group(2)));
        // The stage can also be in front, like in "Beta 1.7.3". The number after it is the release then.
        return stage.find(0) ? new Version(releaseNumber, getStageRank(stage.group(1)), "") : new Version(releaseNumber, FINISHED_STAGE, "");
    }

    private static int getStageRank(@NotNull String stage) {
        return switch (stage.toLowerCase(Locale.ROOT)) {
            case "dev", "nightly", "snapshot" -> 0;
            case "alpha", "a" -> 1;
            case "beta", "b" -> 2;
            case "milestone" -> 3;
            case "pre", "preview", "prerelease", "pre-release" -> 4;
            default -> 5;
        };
    }

    /**
     * Compares numbers with multiple parts, like {@code 1.21.11}. Missing parts count as 0.
     */
    private static int compareNumbers(@NotNull String first, @NotNull String second) {
        int firstStart = 0;
        int secondStart = 0;
        while ((firstStart < first.length()) || (secondStart < second.length())) {
            int firstEnd = findPartEnd(first, firstStart);
            int secondEnd = findPartEnd(second, secondStart);
            int result = NaturalOrder.compareNumbers(first, firstStart, firstEnd, second, secondStart, secondEnd);
            if (result != 0) return result;
            firstStart = Math.min(firstEnd + 1, first.length());
            secondStart = Math.min(secondEnd + 1, second.length());
        }
        return 0;
    }

    private static int findPartEnd(@NotNull String number, int start) {
        int dot = number.indexOf('.', start);
        return (dot >= 0) ? dot : number.length();
    }

    private record Version(@NotNull String release, int stage, @NotNull String stageNumber) {
    }

}
