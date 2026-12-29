package de.keksuccino.persephone.media.subtitle.ass.script;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class TextDecoderTest {

    private static String decode(byte[] data) {
        return new String(TextDecoder.toUtf8(data), StandardCharsets.UTF_8);
    }

    /**
     * Short dialogues, as a file and inside of a script.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            windows-1252                                 | Grüß dich! Wie geht's dir?/Schön, dass du da bist. Ich hab dich überall gesucht./Wir müssen jetzt gehen, es wird spät.
            windows-1252                                 | Où étais-tu ? Je t'ai cherché partout./Ça va, ne t'inquiète pas. Je suis là maintenant./On doit y aller, la fête a déjà commencé.
            windows-1252                                 | ¿Dónde estabas? Te he buscado por todas partes./Tranquilo, no pasa nada. Aquí estoy./¡Vámonos, que la fiesta ya empezó y mañana hay que trabajar!
            windows-1252                                 | Onde você estava? Não consegui te encontrar./Está tudo bem, não se preocupe. Já estou aqui./Então vamos, a festa começou há uma hora.
            windows-1252                                 | Dov'eri? Ti ho cercato perché è già tardi./Va tutto bene, non ti preoccupare, sono qui./Però dobbiamo andare, la festa è cominciata e lui è là da solo.
            windows-1252                                 | Var har du varit? Jag har letat överallt efter dig./Det är ingen fara, jag är här nu./Vi måste gå, festen har redan börjat för länge sedan.
            windows-1252                                 | Missä sinä olit? Etsin sinua kaikkialta tänään./Ei hätää, minä olen täällä nyt./Meidän täytyy lähteä, juhlat alkoivat jo.
            windows-1250,ISO-8859-2                      | Gdzie byłeś? Szukałem cię wszędzie, już myślałem, że coś się stało./Spokojnie, wszystko w porządku. Jestem tutaj./Musimy już iść, impreza się zaczęła, a jeszcze trzeba kupić coś do picia.
            windows-1250,ISO-8859-2                      | Kde jsi byl? Hledal jsem tě všude, už jsem si myslel, že se něco stalo./To je dobrý, nic se neděje. Teď jsem tady./Musíme jít, večírek už začal a ještě potřebujeme něco koupit.
            windows-1250                                 | Hol voltál? Mindenhol kerestelek, már azt hittem, történt valami./Nyugi, nincs semmi baj, itt vagyok./Mennünk kell, a buli már elkezdődött, és még innivalót is kell vennünk.
            windows-1250                                 | Unde ai fost? Te-am căutat peste tot, credeam că s-a întâmplat ceva./Stai liniştit, totul e bine, sunt aici./Trebuie să mergem, petrecerea a început şi mai avem de cumpărat ceva de băut.
            windows-1254                                 | Neredeydin? Her yerde seni aradım, başına bir şey geldi sandım./Merak etme, her şey yolunda, buradayım işte./Artık gitmemiz lazım, parti çoktan başladı.
            windows-1257                                 | Kur tu buvai? Visur tavęs ieškojau, jau maniau, kad kažkas nutiko./Nesijaudink, viskas gerai, aš čia./Mums reikia eiti, vakarėlis jau prasidėjo.
            windows-1251,KOI8-R,IBM866                   | Где ты был? Я тебя везде искал, уже думал, что-то случилось./Не волнуйся, всё в порядке. Я здесь./Нам пора идти, вечеринка уже началась.
            windows-1251,KOI8-U                          | Де ти був? Я тебе всюди шукав, уже думав, що щось трапилося./Не хвилюйся, усе гаразд. Я тут./Нам треба йти, вечірка вже почалася.
            windows-1253,ISO-8859-7                      | Πού ήσουν; Σε έψαχνα παντού, νόμιζα πως κάτι έγινε./Μην ανησυχείς, όλα είναι εντάξει. Εδώ είμαι./Πρέπει να φύγουμε, το πάρτι έχει ήδη αρχίσει.
            windows-1255                                 | איפה היית? חיפשתי אותך בכל מקום./אל תדאג, הכול בסדר. אני כאן./אנחנו צריכים ללכת, המסיבה כבר התחילה.
            windows-1256                                 | أين كنت؟ لقد بحثت عنك في كل مكان./لا تقلق، كل شيء على ما يرام. أنا هنا الآن./يجب أن نذهب، لقد بدأت الحفلة بالفعل.
            x-windows-874                                | ไปไหนมา ผมหาคุณทั่วเลย/ไม่ต้องห่วง ทุกอย่างเรียบร้อยดี ผมอยู่ที่นี่แล้ว/เราต้องไปกันแล้ว งานเลี้ยงเริ่มไปแล้ว
            windows-31j,EUC-JP,ISO-2022-JP               | どこに行ってたの?ずっと探してたんだよ。/大丈夫、心配しないで。もうここにいるから。/早く行こう、パーティーはもう始まってるよ。
            GB18030                                      | 你去哪儿了?我到处找你。/别担心,没什么事。我现在在这里。/我们该走了,聚会已经开始了。
            x-windows-950                                | 你去哪裡了?我到處找你。/別擔心,沒什麼事。我現在在這裡。/我們該走了,聚會已經開始了。
            x-windows-949                                | 어디 있었어? 한참 찾았잖아./걱정하지 마, 아무 일도 없었어. 지금 여기 있잖아./이제 가야 해, 파티가 벌써 시작했어.
            """)
    void detectsLanguages(String charsets, String text) {
        String subtitles = "1\r\n00:00:01,000 --> 00:00:02,000\r\n<i>" + text.replace("/", "</i>\r\n\r\n2\r\n00:00:03,000 --> 00:00:04,000\r\n<i>");
        String script = "[Events]\nDialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,{\\an8\\fad(200,200)}" + text.replace("/", "\nDialogue: 0,0:00:03.00,0:00:04.00,Default,,0,0,0,,{\\an8\\fad(200,200)}");
        for (String charset : charsets.split(",")) {
            assertEquals(subtitles, decode(subtitles.getBytes(Charset.forName(charset))), charset);
            assertEquals(script, decode(script.getBytes(Charset.forName(charset))), charset);
        }
    }

    @Test
    void detectsUnicode() {
        String text = "1\n00:00:01,000 --> 00:00:02,000\nWas für ein schöner Tag \u2665 \uD83D\uDE00\n";
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        assertSame(utf8, TextDecoder.toUtf8(utf8));
        assertEquals(text, decode(text.getBytes(StandardCharsets.UTF_16LE)));
        assertEquals(text, decode(text.getBytes(StandardCharsets.UTF_16BE)));
        assertEquals("\uFEFF" + text, decode(("\uFEFF" + text).getBytes(StandardCharsets.UTF_16LE)));
        assertEquals("\uFEFF" + text, decode(("\uFEFF" + text).getBytes(StandardCharsets.UTF_16BE)));
        assertEquals(text, decode(("\uFEFF" + text).getBytes(Charset.forName("UTF-32LE"))));
        String japanese = "1\n00:00:01,000 --> 00:00:02,000\n今日はいい天気ですね。\n";
        assertEquals(japanese, decode(japanese.getBytes(StandardCharsets.UTF_16LE)));
    }

    @Test
    void acceptsDamagedUtf8() {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        data.writeBytes("Ein schöner Tag für große Bären".getBytes(StandardCharsets.UTF_8));
        data.write(0xE2);
        assertSame(StandardCharsets.UTF_8, TextDecoder.detect(data.toByteArray()));
        // English texts only have a few characters that tell anything
        data.reset();
        data.writeBytes("\u266A La la la \u266A".getBytes(StandardCharsets.UTF_8));
        data.write(0xE2);
        assertSame(StandardCharsets.UTF_8, TextDecoder.detect(data.toByteArray()));
    }

    @Test
    void usesTheWesternEncodingWithoutLetters() {
        assertEquals("\u201CIt\u2019s fine\u201D \u2014 really\u2026", decode("\u201CIt\u2019s fine\u201D \u2014 really\u2026".getBytes(Charset.forName("windows-1252"))));
        assertSame(StandardCharsets.UTF_8, TextDecoder.detect(new byte[0]));
        assertSame(StandardCharsets.UTF_8, TextDecoder.detect("abc".getBytes(StandardCharsets.US_ASCII)));
    }

}
