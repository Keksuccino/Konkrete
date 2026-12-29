package de.keksuccino.persephone.text;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * The text of a search bar. Every word of it has to match, in any order, so {@code stone brick} finds "Mossy Bricks (Stone)". Ignores case and accents.
 * <ul>
 *     <li>{@link #matches(String...)} is for filtering a list that keeps its order. It can look into multiple texts of an entry, like its name and description, but doesn't allow typos.</li>
 *     <li>{@link #rank(Collection, Function)} is for search results. It puts the best ones first and allows typos, but only looks into one text of every entry.</li>
 * </ul>
 * Create it once per search and use it for all entries:
 *
 * <pre>{@code
 * SearchQuery query = SearchQuery.of(searchBar.getValue());
 * entries.removeIf(entry -> !query.matches(entry.name(), entry.description()));
 * }</pre>
 */
public final class SearchQuery {

    /** Words need at least this many letters to allow a typo. Shorter ones would match nearly everything. */
    private static final int MIN_LENGTH_FOR_TYPO = 4;
    private static final int MIN_LENGTH_FOR_TWO_TYPOS = 8;
    /** Even one typo has to be worse than all words of the query being in the middle of other ones. */
    private static final int TYPO_PENALTY = 1_000;

    private final List<String> words;

    private SearchQuery(@NotNull List<String> words) {
        this.words = words;
    }

    /**
     * @param text What the user searches for. NULL and blank text match everything.
     */
    @NotNull
    public static SearchQuery of(@Nullable String text) {
        String normalizedText = TextCleaner.collapseWhitespace(TextSimilarity.normalize(StringUtils.emptyIfNull(text)));
        return new SearchQuery(List.copyOf(TextSplitter.splitTrimmed(normalizedText, " ")));
    }

    /**
     * @return If there is nothing to search for, so everything matches.
     */
    public boolean isEmpty() {
        return this.words.isEmpty();
    }

    /**
     * Checks if an entry fits to the query, without allowing typos.
     *
     * @param texts All texts of the entry, like its name and description. Every word has to be in at least one of them. NULL counts as empty text.
     */
    public boolean matches(@Nullable String... texts) {
        for (String word : this.words) {
            if (!isInAny(word, texts)) return false;
        }
        return true;
    }

    private static boolean isInAny(@NotNull String word, @Nullable String @NotNull [] texts) {
        for (String text : texts) {
            if (text == null) continue;
            // Comparing without creating a normalized text is a lot faster, and only text with special letters needs more than that
            if (StringUtils.containsIgnoreCase(text, word)) return true;
            if (!TextCleaner.isAscii(text) && TextSimilarity.normalize(text).contains(word)) return true;
        }
        return false;
    }

    /**
     * Finds all matching entries and sorts them, with the best ones first. Words can have one typo from 4 letters on, and two from 8 letters on. Entries that only match because of that come after all
     * exact matches.
     *
     * @param entries The entries to search in, which don't change.
     * @param toText Returns the text of an entry, usually its name. NULL counts as empty text.
     * @return A new list. Equally good entries stay in their order, so an empty query returns all entries the way they were.
     */
    @NotNull
    public <T> List<T> rank(@NotNull Collection<? extends T> entries, @NotNull Function<? super T, String> toText) {
        if (this.isEmpty()) return new ArrayList<>(entries);
        List<RankedEntry<T>> rankedEntries = new ArrayList<>();
        for (T entry : entries) {
            String text = TextSimilarity.normalize(StringUtils.emptyIfNull(toText.apply(entry)));
            int penalty = getPenalty(this.words, text, splitWords(text));
            if (penalty >= 0) rankedEntries.add(new RankedEntry<>(entry, penalty, text.length()));
        }
        // Shorter text is closer to the query if everything else is the same
        rankedEntries.sort(Comparator.<RankedEntry<T>>comparingInt(RankedEntry::penalty).thenComparingInt(RankedEntry::textLength));
        List<T> result = new ArrayList<>(rankedEntries.size());
        for (RankedEntry<T> rankedEntry : rankedEntries) result.add(rankedEntry.entry());
        return result;
    }

    /**
     * @return How bad the text matches, starting with 0 for a perfect match, or -1 if it doesn't match.
     */
    private static int getPenalty(@NotNull List<String> words, @NotNull String text, @NotNull List<String> textWords) {
        int penalty = 0;
        for (String word : words) {
            int wordPenalty = getWordPenalty(word, text, textWords);
            if (wordPenalty < 0) return -1;
            penalty += wordPenalty;
        }
        return penalty;
    }

    private static int getWordPenalty(@NotNull String word, @NotNull String text, @NotNull List<String> textWords) {
        int exactPenalty = getExactPenalty(word, text);
        if (exactPenalty >= 0) return exactPenalty;
        List<String> parts = splitWords(word);
        // Without its punctuation, "oak_plnaks" consists of two words that can have typos
        if ((parts.size() != 1) || !parts.getFirst().equals(word)) {
            int partsPenalty = parts.isEmpty() ? -1 : getPenalty(parts, text, textWords);
            return (partsPenalty >= 0) ? (partsPenalty + TYPO_PENALTY) : -1;
        }
        if (word.length() < MIN_LENGTH_FOR_TYPO) return -1;
        int allowedTypos = (word.length() < MIN_LENGTH_FOR_TWO_TYPOS) ? 1 : 2;
        int typos = allowedTypos + 1;
        for (String textWord : textWords) {
            // Too short words can't match, so there is no need to compare them
            if ((textWord.length() + allowedTypos) >= word.length()) typos = Math.min(typos, TextSimilarity.getDistance(word, textWord, true));
        }
        return (typos <= allowedTypos) ? (typos * TYPO_PENALTY) : -1;
    }

    /**
     * @return 0 for a complete word, 1 for the start of a word, 2 for everything else, or -1 if the text doesn't contain the word.
     */
    private static int getExactPenalty(@NotNull String word, @NotNull String text) {
        int penalty = -1;
        for (int start = text.indexOf(word); start >= 0; start = text.indexOf(word, start + 1)) {
            int end = start + word.length();
            boolean startsWord = (start == 0) || !isWordCharacter(text.codePointBefore(start));
            if (startsWord && ((end == text.length()) || !isWordCharacter(text.codePointAt(end)))) return 0;
            if (startsWord) {
                penalty = 1;
            } else if (penalty < 0) {
                penalty = 2;
            }
        }
        return penalty;
    }

    @NotNull
    private static List<String> splitWords(@NotNull String text) {
        List<String> words = new ArrayList<>();
        int start = 0;
        int index = 0;
        while (index < text.length()) {
            int character = text.codePointAt(index);
            int next = index + Character.charCount(character);
            if (!isWordCharacter(character)) {
                if (index > start) words.add(text.substring(start, index));
                start = next;
            }
            index = next;
        }
        if (index > start) words.add(text.substring(start));
        return words;
    }

    private static boolean isWordCharacter(int character) {
        // Some languages write vowels as marks
        return Character.isLetterOrDigit(character) || TextCleaner.isMark(character);
    }

    private record RankedEntry<T>(T entry, int penalty, int textLength) {
    }

}
