package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import java.lang.Character.UnicodeScript;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What a text in a language looks like, and which old encodings files in this language have. Tells how unlikely it is that somebody wrote a text in this language, so the right encoding of a file is the one with the most likely
 * text.<br><br>
 *
 * All numbers are bits: a character that is half as likely costs one bit more. Letters outside of ASCII tell the most, and every group of them costs one bit more than the one before. The first one costs 1 for alphabets, and
 * {@link #FIRST_IDEOGRAPH_COST} for languages with thousands of characters. ASCII is the same in all encodings, but it helps to recognize the language.
 */
enum LanguageModel {

    // The order decides if two of them fit equally well, for example if a file only has quotation marks. Languages of Western Europe are the most common ones then.
    FRENCH(0.035, "é||èàê|||âîô|ç|ûù|œë|ïü|ÿ", "de la le les je pas vous et est un une que en il ne ce tu nous on qui", "windows-1252"),
    GERMAN(0.02, "ü|äö|ß||||||é", "ich sie das ist du nicht die und es der wir zu ein er in mir was den mit wie", "windows-1252"),
    SPANISH(0.025, "ó|áíé|úñ||||||||ü", "que de no la el es en lo un por una te los me se con para mi est si", "windows-1252"),
    PORTUGUESE(0.042, "|ãçé|áí|óê|õú||à|ôâ", "que de um para eu se me uma os da do com te por na em mas no ele isso", "windows-1252"),
    ITALIAN(0.02, "è|à|òé|ù||ì||||", "che di non la il un per sono una mi si ti lo ma ha le cosa se in no", "windows-1252"),
    DUTCH(0.02, "é|ë|ï|ö|óè|á|ü", "ik je het de is dat een niet en van we in ze op te hij zijn er maar wat", "windows-1252"),
    SWEDISH(0.06, "ä|öå|||||é", "det att jag du och en inte som har vi med ett dig kan om den vad av han till", "windows-1252"),
    DANISH(0.03, "|øæå||||é|||||", "det jeg er du ikke en at og har vi til med der hvad den kan af vil han de", "windows-1252"),
    FINNISH(0.06, "ä||ö||||||å", "on ja ei se en mutta ole mit olen nyt niin ett kun sen oli hyv kuin sin", "windows-1252"),
    ICELANDIC(0.115, "|ðá|íó|úæö|þé|ý", "er ekki og hann til sem ert en hef var um vi af mig", "windows-1252"),
    POLISH(0.075, "|ł|żąśęó|ć|ń|ź", "nie to jest na do co jak tak ale mam za ty dla go tu od", "windows-1250", "ISO-8859-2"),
    CZECH(0.13, "|íá|řč|ýéžě|šů||ú|ó|ň|ďť", "je to se na co ale jak tak jsem mi si do by za ne jste ho pro", "windows-1250", "ISO-8859-2"),
    SLOVAK(0.115, "|á|čúíý|éľžť|š|ô|óä|ňĺ|ďŕ", "je to sa na nie som ale tak ako si mi do by za ho", "windows-1250", "ISO-8859-2"),
    HUNGARIAN(0.11, "á|é|óí|őö|ü|úű", "nem ez hogy az egy is van de mi csak itt meg igen ha vagy volt mit", "windows-1250", "ISO-8859-2"),
    ROMANIAN(0.07, "ă||şţî||â", "nu este ce am sunt mai de la un cu pe din dar se te ai asta ca", "windows-1250", "ISO-8859-2"),
    CROATIAN(0.032, "|čšž|ć|đ", "je da ne se to sam na si za li ali bi su smo ti ima ga ko in", "windows-1250", "ISO-8859-2"),
    TURKISH(0.115, "ı||çüş|ğö||İ||||â", "bir bu ne ve var mi da de evet ama ben sen bunu iyi benim daha", "windows-1254"),
    ESTONIAN(0.045, "õä|ü|||ö|š|ž", "on ei see ma sa ja mis kui oli ta aga siin seda mu", "windows-1257"),
    LITHUANIAN(0.055, "|šė|ųą|įžū|čę", "ir ne tai kad yra jis bet kaip tu su mes mano dar", "windows-1257"),
    LATVIAN(0.09, "|āēī|š|ūļ|ņ|ķ||žģ|||č", "ir un es ne tas ka to vai tu bet par kas man no", "windows-1257"),
    // The accents for the tones are characters of their own in this encoding
    VIETNAMESE(0.32, "|\u0323|\u0301ôê||\u0300ưđ\u0309ơâ\u0303|ă", "anh em ta con cho ng th kh nh trong", "windows-1258"),
    RUSSIAN(Set.of(UnicodeScript.CYRILLIC), "||ое|аинтрс|лвкдпмзу|ыяьйбч|фжгюхш|цщэ||ё|", "windows-1251", "KOI8-R", "IBM866", "ISO-8859-5"),
    UKRAINIAN(Set.of(UnicodeScript.CYRILLIC), "|||аониевтір|кдлспумзя|чйб|ьгфжюєх|цшщї|||ґ", "windows-1251", "KOI8-U"),
    BELARUSIAN(Set.of(UnicodeScript.CYRILLIC), "||а|ныер|клдітязпвмсцоу|ўэьчбгй|фхш|юж||ё|", "windows-1251"),
    BULGARIAN(Set.of(UnicodeScript.CYRILLIC), "||ае|инотр|вспдлкзм|ъчйябу|фгжш|цщх|ю|ь|", "windows-1251"),
    SERBIAN(Set.of(UnicodeScript.CYRILLIC), "||ае|ионрт|спудквмјз|лгшб|њчцљж|ћ|хђф|џ|", "windows-1251"),
    MACEDONIAN(Set.of(UnicodeScript.CYRILLIC), "||аео|тнир|дквпмслу|згбј|шчцњж||ф|ѓ|ќх", "windows-1251"),
    GREEK(Set.of(UnicodeScript.GREEK), "||α|οετινρσ|ηπμυκίλςδγή|έχόάθΆ|ύωφ|ώβ|ξψζ|ϊ|ϋΐ", "windows-1253", "ISO-8859-7"),
    HEBREW(Set.of(UnicodeScript.HEBREW), "||יו|התבאמלשר|קנגםעפ|חדכסצןט|ץז|ך|ף|", "windows-1255"),
    ARABIC(Set.of(UnicodeScript.ARABIC), "||ال|ميرت|عفنودةبس|قحأغخصجكط|هشإىء|ذزثضئ|ظؤآ", "windows-1256"),
    PERSIAN(Set.of(UnicodeScript.ARABIC), "||ايی|نردهوتم|بشسکك|پخزلگعج|فطقصح|چظ|غآض|ژذث", "windows-1256"),
    THAI(Set.of(UnicodeScript.THAI), "|||่าอรม|้กดงนเัไิีตลบยทข|สแวหคพปะชำ์|จืใู็ฟถุผ|ณโซ|ธึญ|ๆ|ภฝษศฉ", "x-windows-874"),
    JAPANESE(Set.of(UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.HAN), "いのてたんなかにしとはるがっ|をもすれうまこらおさくじきあよりだけつせえどそち|ろやめわばみゃょトンルスイラドリクシマレッむべひふびぼずぐげごぎねゆへほぶょゅ|アタコプロジバフテカサニデムオキエウナィモダミハセメガソグャュョェブベパボポビギチノゼツケ人何私今日事見行言思気時自分前大本出来間手者子生会|彼女男方上中下年長心知話殺死君俺僕達先戦力名国家父母食待入員少立帰向", "windows-31j", "EUC-JP"),
    KOREAN(Set.of(UnicodeScript.HANGUL), "이다는가에을하고지한니나|의어도로요그아사거게네있들은리자안서기해만내시라정|너무일대당말수인보것면야전를없우러여마스제부오우했상습잖까데친신어장구주모생진게으겠실|좋괜찮미않알았죽할된되된럼처왜원저소세조비려방와님또합성많게계란드든때경연선치관금발", "x-windows-949"),
    SIMPLIFIED_CHINESE(Set.of(UnicodeScript.HAN), "的我你了是不|一在他这有们么那来好人就会说到要都没什|为上个大和去知道看想可以得她过吧能很吗还自己时出后下心里给把对也只样|让真事从现小天家见些跟谁走这开怎再听叫生点子多话做起死找先然定呢啊吃被经觉已几别果因爱明打回妈爸|用无间学发意进动方法老头年手问情两地最高应该件成身日直它帮中国面力长", "GB18030"),
    TRADITIONAL_CHINESE(Set.of(UnicodeScript.HAN), "的我你了是不|一在他這有們麼那來好人就會說到要都沒什|為上個大和去知道看想可以得她過吧能很嗎還自己時出後下心裡給把對也只樣|讓真事從現小天家見些跟誰走這開怎再聽叫生點子多話做起死找先然定呢啊吃被經覺已幾別果因愛明打回媽爸|用無間學發意進動方法老頭年手問情兩地最高應該件成身日直它幫中國面力長", "x-windows-950", "Big5-HKSCS");

    private static final int FIRST_IDEOGRAPH_COST = 5;
    /** Characters that all languages use. */
    private static final String PUNCTUATION = "\u201C\u201D\u201E\u2018\u2019\u201A\u2013\u2014\u2026\u00AB\u00BB\u00A0\u00A1\u00BF\u266A\u2022\u00B0\u20AC\u00B7\u3001\u3002\uFF0C\uFF01\uFF1F\uFF1A\u300C\u300D\u300E\u300F\u30FC\uFF5E\u3000\u060C\u061F";
    private static final int PUNCTUATION_COST = 6;
    /** How much cheaper the text gets with every common word. */
    private static final double WORD_GAIN = 3.0;
    private static final int MAX_WORD_LENGTH = 5;
    /** Letters of the right alphabet that are rare, or not even part of the language. */
    private static final int RARE_LETTER_COST = 12;
    private static final int RARE_IDEOGRAPH_COST = 13;
    /** Symbols, and letters of other alphabets. */
    private static final int OTHER_COST = 16;
    /** Control characters, and bytes that don't mean anything in the encoding. */
    private static final int INVALID_COST = 24;
    /** For the first letter of a word, and for the ones after another upper case letter. */
    private static final int UPPER_CASE_COST = 3;
    private static final int ALL_UPPER_CASE_COST = 1;
    /** For an upper case letter directly after a lower case one. */
    private static final int MIXED_CASE_COST = 8;
    /** For every letter of ASCII, if the language doesn't use the Latin alphabet. */
    private static final double FOREIGN_LETTER_COST = 2.0;
    /** For a letter next to one of ASCII, if the language doesn't use the Latin alphabet. */
    private static final int MIXED_ALPHABET_COST = 7;

    /** The alphabets of the language. */
    private final Set<UnicodeScript> scripts;
    /** What every letter of ASCII costs, and what every other one costs in addition. Tells languages with few accents apart from the ones that have them in nearly every word. */
    private final double plainLetterCost;
    private final double accentCost;
    /** In lower case. */
    private final Set<String> words;
    private final List<String> charsets;
    private final Map<Character, Integer> costs = new HashMap<>();
    private final int rareLetterCost;

    /**
     * For the Latin alphabet.
     *
     * @param accentRate How many of all letters aren't part of ASCII, from 0 to 1. Only counts lines that have at least one, so it's never very low.
     * @param letters The common ones of these letters in lower case, from the most to the least common ones. Bars separate the groups.
     * @param words Common short words without accents. They help if a text is very short.
     * @param charsets Names of the encodings, the most common one first.
     */
    LanguageModel(double accentRate, String letters, String words, String... charsets) {
        this.scripts = Set.of(UnicodeScript.LATIN, UnicodeScript.INHERITED);
        this.plainLetterCost = getBits(1.0 - accentRate);
        this.accentCost = getBits(accentRate);
        this.rareLetterCost = RARE_LETTER_COST;
        this.words = Set.of(words.split(" "));
        this.charsets = List.of(charsets);
        this.addLetters(letters, 1);
    }

    /**
     * For all other alphabets.
     */
    LanguageModel(Set<UnicodeScript> scripts, String letters, String... charsets) {
        boolean ideographs = scripts.contains(UnicodeScript.HAN) || scripts.contains(UnicodeScript.HANGUL);
        this.scripts = scripts;
        this.plainLetterCost = FOREIGN_LETTER_COST;
        this.accentCost = 0.0;
        this.rareLetterCost = ideographs ? RARE_IDEOGRAPH_COST : RARE_LETTER_COST;
        this.words = Set.of();
        this.charsets = List.of(charsets);
        this.addLetters(letters, ideographs ? FIRST_IDEOGRAPH_COST : 1);
    }

    private static double getBits(double probability) {
        return -Math.log(probability) / Math.log(2.0);
    }

    private void addLetters(String letters, int cost) {
        for (String group : letters.split("\\|")) {
            for (int i = 0; i < group.length(); i++) this.costs.putIfAbsent(group.charAt(i), cost);
            cost++;
        }
    }

    @NotNull
    List<String> getCharsets() {
        return this.charsets;
    }

    /**
     * How unlikely the text is in this language.
     *
     * @param limit As soon as the result is at least this high, the rest of the text doesn't matter anymore.
     */
    double getCost(@NotNull String text, double limit) {
        boolean latin = this.scripts.contains(UnicodeScript.LATIN);
        // Tags are no text
        boolean tags = false;
        double cost = 0.0;
        int wordStart = 0;
        char previous = ' ';
        for (int i = 0, length = text.length(); (i < length) && (cost < limit); i++) {
            char character = text.charAt(i);
            if (character >= 0x80) {
                cost += this.getCost(character, previous);
                if (Character.isLetter(character)) cost += this.accentCost;
                if (!latin && isLatinLetter(previous) && Character.isLetter(character)) cost += MIXED_ALPHABET_COST;
                wordStart = i + 1;
            } else if (isLatinLetter(character)) {
                if (!tags) cost += this.plainLetterCost;
                if (!latin && (previous >= 0x80) && Character.isLetter(previous)) cost += MIXED_ALPHABET_COST;
            } else {
                int wordLength = i - wordStart;
                // The first letter after an accent isn't the start of a word
                if (!tags && (wordLength > 1) && (wordLength <= MAX_WORD_LENGTH) && ((wordStart == 0) || (text.charAt(wordStart - 1) < 0x80)) && this.words.contains(text.substring(wordStart, i).toLowerCase(Locale.ROOT))) cost -= WORD_GAIN;
                wordStart = i + 1;
                if ((character == '{') || (character == '<')) {
                    tags = true;
                } else if ((character == '}') || (character == '>') || (character == '\n')) {
                    tags = false;
                }
            }
            previous = character;
        }
        return cost;
    }

    private static boolean isLatinLetter(char character) {
        return ((character >= 'a') && (character <= 'z')) || ((character >= 'A') && (character <= 'Z'));
    }

    private int getCost(char character, char previous) {
        Integer known = this.costs.get(character);
        if (known != null) return known;
        if (PUNCTUATION.indexOf(character) >= 0) return PUNCTUATION_COST;
        char lowerCase = Character.toLowerCase(character);
        if (lowerCase != character) {
            int letterCost = this.costs.getOrDefault(lowerCase, this.getUnknownCost(character));
            return letterCost + (Character.isLowerCase(previous) ? MIXED_CASE_COST : (Character.isUpperCase(previous) ? ALL_UPPER_CASE_COST : UPPER_CASE_COST));
        }
        return this.getUnknownCost(character);
    }

    private int getUnknownCost(char character) {
        int type = Character.getType(character);
        if ((character == '\uFFFD') || (type == Character.CONTROL) || (type == Character.UNASSIGNED) || (type == Character.PRIVATE_USE)) return INVALID_COST;
        // Narrow Katakana is one byte, so all other texts would have a lot of it in Japanese encodings
        boolean narrow = (character >= '\uFF61') && (character <= '\uFF9F');
        return (!narrow && Character.isLetter(character) && this.scripts.contains(UnicodeScript.of(character))) ? this.rareLetterCost : OTHER_COST;
    }

}
