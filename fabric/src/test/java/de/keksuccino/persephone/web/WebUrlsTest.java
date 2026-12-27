package de.keksuccino.persephone.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.net.URI;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebUrlsTest {

    @ParameterizedTest
    @CsvSource(delimiter = '>', value = {
            "https://example.com/page?query=1#part > https://example.com/page?query=1#part",
            "'  HTTPS://Example.com/  ' > https://example.com/",
            "https://example.com/a b?filter=a|b > https://example.com/a%20b?filter=a%7Cb",
            "https://example.com/a%20b?x=%7C&y=100%off > https://example.com/a%20b?x=%7C&y=100%25off",
            "https://example.com/?list=[\"a\"] > https://example.com/?list=%5B%22a%22%5D",
            "https://example.com/über/😀 > https://example.com/%C3%BCber/%F0%9F%98%80",
            "https://müller.example/ > https://xn--mller-kva.example/",
            "https://straße.example/ > https://xn--strae-oqa.example/",
            "https://ΟΔΌΣ.example/ > https://xn--pxavn9a.example/",
            "https://οδός.example/ > https://xn--pxavk3b.example/",
            "https://münchen。example/ > https://xn--mnchen-3ya.example/",
            "https://my_server.example.com/ > https://my_server.example.com/",
            "https://evil.example\\@example.com/ > https://evil.example/@example.com/",
            "https://example.com/a/./b/../c?x=../y > https://example.com/a/c?x=../y",
            "https://example.com/../a/%2E%2e/.. > https://example.com/",
            "https://user:p@ss@example.com:8080/ > https://user:p%40ss@example.com:8080/",
            "http://[::1]:80/x > http://[::1]:80/x",
            "https://example.com: > https://example.com",
            "https://example.com/#a#b > https://example.com/#a%23b"
    })
    void parsesAndEscapesUrls(String input, String expected) {
        assertEquals(URI.create(expected), WebUrls.parse(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "example.com", "ftp://example.com", "file:///etc/passwd", "javascript:alert(1)", "https://", "https:///path", "https://?x", "https://exa mple.com", "https://example.com:99999/", "https://example.com:80a/", "https:/example.com", "https://<script>/", "https://...", "https://-", "https://a..b/"})
    void rejectsEverythingElse(String input) {
        assertNull(WebUrls.parse(input));
        assertFalse(WebUrls.isWebUrl(input));
    }

    @Test
    void rejectsNullAndHugeUrls() {
        assertNull(WebUrls.parse(null));
        assertNull(WebUrls.parseUserInput(null));
        assertNull(WebUrls.parse("https://example.com/" + "a".repeat(9000)));
    }

    @ParameterizedTest
    @CsvSource({
            "discord.gg/example, https://discord.gg/example",
            "//cdn.example.com/x, https://cdn.example.com/x",
            "http://example.com, http://example.com",
            "localhost:8080/x, https://localhost:8080/x",
            "192.168.0.1, https://192.168.0.1",
            "example.com/?next=http://other.example, https://example.com/?next=http://other.example"
    })
    void completesUserInput(String input, String expected) {
        assertEquals(URI.create(expected), WebUrls.parseUserInput(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"hello", "hello world.", "me@example.com", "mailto:me@example.com", "1.5", "1.2.3", "ftp://example.com", "/path", "C:\\file.txt", ""})
    void doesNotTurnOtherTextIntoUrls(String input) {
        assertNull(WebUrls.parseUserInput(input));
    }

    @ParameterizedTest
    @CsvSource({"https://example.com/socket, wss://example.com/socket", "http://example.com, ws://example.com", "example.com, wss://example.com", "ws://example.com, ws://example.com"})
    void parsesWebSocketUrls(String input, String expected) {
        assertEquals(URI.create(expected), WebUrls.parseWebSocketUrl(input));
    }

    @ParameterizedTest
    @CsvSource({
            "https://example.com/a/b?x=1, c, https://example.com/a/c",
            "https://example.com/a/b?x=1, ../c d, https://example.com/c%20d",
            "https://example.com/a/b?x=1, /c, https://example.com/c",
            "https://example.com/a/b?x=1, ?y=2, https://example.com/a/b?y=2",
            "https://example.com/a/b?x=1, #top, https://example.com/a/b?x=1#top",
            "https://example.com/a/b?x=1, //other.example/c, https://other.example/c",
            "https://example.com/a/b?x=1, http://other.example/, http://other.example/",
            "https://example.com, c, https://example.com/c",
            "https://example.com/a, ../../c, https://example.com/c",
            "https://example.com/a, /x/../y, https://example.com/y",
            "https://example.com/web/https://other.example/page, img.png, https://example.com/web/https://other.example/img.png",
            "https://example.com/a/b, a b:c.log, https://example.com/a/a%20b:c.log",
            "https://example.com/a, /\\other.example/c, https://other.example/c",
            "https://user:pw@example.com:81/a, /b, https://user:pw@example.com:81/b"
    })
    void resolvesLinksLikeABrowser(String base, String link, String expected) {
        assertEquals(URI.create(expected), WebUrls.resolve(URI.create(base), link));
    }

    @Test
    void doesNotResolveLinksToOtherSchemes() {
        assertNull(WebUrls.resolve(URI.create("https://example.com/"), "file:///etc/passwd"));
        assertNull(WebUrls.resolve(URI.create("https://example.com/"), "javascript:alert(1)"));
    }

    @Test
    void readsQueryParameters() {
        URI url = URI.create("https://example.com/?a=1&b=x+y&a=%26&c&=z");
        assertEquals(Map.of("a", List.of("1", "&"), "b", List.of("x y"), "c", List.of(""), "", List.of("z")), WebUrls.getQueryParameters(url));
        assertEquals("1", WebUrls.getQueryParameter(url, "a"));
        assertNull(WebUrls.getQueryParameter(url, "missing"));
        assertEquals(Map.of(), WebUrls.getQueryParameters(URI.create("https://example.com/")));
    }

    @Test
    void comparesDomains() {
        assertTrue(WebUrls.isHost(URI.create("https://www.YouTube.com/x"), "vimeo.com", "youtube.com"));
        assertTrue(WebUrls.isHost(URI.create("https://youtube.com./x"), "youtube.com"));
        assertFalse(WebUrls.isHost(URI.create("https://notyoutube.com/"), "youtube.com"));
        assertFalse(WebUrls.isHost(URI.create("https://youtube.com.evil.example/"), "youtube.com"));
        assertEquals("my_server.example.com", WebUrls.getHost(URI.create("https://me@My_Server.example.com:80/")));
    }

    @Test
    void readsFileNames() {
        URI url = URI.create("https://example.com/files/My%20File.PNG?size=1.5#x.gif");
        assertEquals("My File.PNG", WebUrls.getFileName(url));
        assertEquals("png", WebUrls.getExtension(url));
        assertNull(WebUrls.getFileName(URI.create("https://example.com/files/")));
        assertNull(WebUrls.getFileName(URI.create("https://example.com")));
        assertEquals("", WebUrls.getExtension(URI.create("https://example.com/files")));
    }

    @Test
    void hidesSecrets() {
        assertEquals("https://***@example.com/a?api_key=***&page=2&X-Amz-Signature=***&author=me", WebUrls.hideSecrets(URI.create("https://me:pw@example.com/a?api_key=123&page=2&X-Amz-Signature=abc&author=me#access_token=1")));
        assertEquals("https://discord.com/api/webhooks/123/***", WebUrls.hideSecrets("https://discord.com/api/webhooks/123/secret"));
        assertEquals("wss://example.com/?token=***", WebUrls.hideSecrets(URI.create("wss://example.com/?token=1")));
        assertEquals("//example.com/x", WebUrls.hideSecrets(URI.create("//example.com/x")));
        assertFalse(WebUrls.hideSecrets("nonsense with password=123").contains("123"));
        for (String url : List.of("https://example.com/?pass=SECRET", "https://example.com/?accessKey=SECRET", "https://example.com/?private_key=SECRET", "https://example.com/?subscription-key=SECRET", "https://example.com/?jwt=SECRET", "https://example.com/?SECRET_THAT_IS_LONG", "https://api.telegram.org/bot123:SECRET/getMe", "https://hooks.slack.com/services/T1/B1/SECRET", "https://maker.ifttt.com/trigger/x/with/key/SECRET", "https://home.example.com/api/webhook/SECRET")) {
            assertFalse(WebUrls.hideSecrets(url).contains("SECRET"), url);
        }
        assertEquals("https://example.com/?download&page=2", WebUrls.hideSecrets("https://example.com/?download&page=2"));
    }

    @Test
    void encodesAndDecodesText() {
        String text = "a b/ü&=?#%+~😀";
        assertEquals("a%20b%2F%C3%BC%26%3D%3F%23%25%2B~%F0%9F%98%80", WebUrls.encode(text));
        assertEquals(text, WebUrls.decode(WebUrls.encode(text)));
        assertEquals("100% a+b %zz %4", WebUrls.decode("100% a+b %zz %4"));
    }

    @Test
    void buildsUrls() {
        assertEquals("https://example.com/v2/a%2Fb/c?q=1%262&x=%5B%5D#top", UrlBuilder.of("https://example.com/v2/").path("a/b", "c").query("q", "1&2").query("x", "[]").fragment("top").build().toString());
        assertEquals("https://example.com/a", UrlBuilder.of("https://example.com").path("a").toString());
        // Existing parameters have to stay exactly the way they are, because signed URLs would break otherwise
        assertEquals("https://example.com/?sig=a%2bb+c&x=2", UrlBuilder.of("https://example.com/?x=0&sig=a%2bb+c&x=1").setQuery("x", 2).toString());
        assertEquals("https://example.com/", UrlBuilder.of("https://example.com/?x=1#y").removeQuery("x").fragment(null).toString());
        assertEquals("https://example.com/?a=1&&b=2&c=3", UrlBuilder.of("https://example.com/?a=1&&b=2").query("c", 3).toString());
        assertEquals("https://example.com/?", UrlBuilder.of("https://example.com/?").toString());
        assertEquals("https://example.com/?a=1#/route/x?tab=1", UrlBuilder.of("https://example.com/?").query("a", 1).fragment("/route/x?tab=1").toString());
        assertThrows(IllegalArgumentException.class, () -> UrlBuilder.of(URI.create("file://server/share")));
        assertThrows(IllegalArgumentException.class, () -> UrlBuilder.of(URI.create("//example.com/x")));
        assertThrows(IllegalArgumentException.class, () -> UrlBuilder.of("nonsense"));
        assertThrows(IllegalArgumentException.class, () -> UrlBuilder.of("https://example.com").path(".."));
    }

}
