package de.keksuccino.persephone.web.mojang;

import de.keksuccino.persephone.web.WebTestServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Timeout(20)
class MojangProfilesTest {

    private static final String RAW_UUID = "069a79f444e94726a5befca90e38aaf5";
    private static final PlayerProfile NOTCH = new PlayerProfile(UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5"), "Notch");

    private WebTestServer server;
    private MojangProfiles profiles;

    @BeforeEach
    void start() throws IOException {
        this.server = new WebTestServer();
        this.server.on("/name", exchange -> {
            boolean known = exchange.getRequestURI().getPath().equals("/name/notch");
            WebTestServer.respond(exchange, known ? 200 : 404, known ? "{\"id\":\"" + RAW_UUID + "\",\"name\":\"Notch\"}" : "{}");
        });
        this.profiles = new MojangProfiles(this.server.url("/name"), this.server.url("/session"));
    }

    @AfterEach
    void stop() {
        this.server.close();
    }

    private void addSession(String textures) {
        String value = Base64.getEncoder().encodeToString(("{\"textures\":" + textures + "}").getBytes(StandardCharsets.UTF_8));
        this.server.onText("/session/" + RAW_UUID, "{\"id\":\"" + RAW_UUID + "\",\"name\":\"Notch\",\"properties\":[{\"name\":\"textures\",\"value\":\"" + value + "\"}]}");
    }

    @Test
    void findsPlayersAndRemembersThem() throws Exception {
        assertNull(this.profiles.profile("Notch"));
        assertEquals(Optional.of(NOTCH), this.profiles.loadProfileOf(" NOTCH ").get());
        assertEquals(Optional.of(NOTCH), this.profiles.profile("notch"));
        assertEquals(Optional.empty(), this.profiles.loadProfileOf("nobody").get());
        assertEquals(Optional.empty(), this.profiles.profile("nobody"));
        assertEquals(2, this.server.requests.size());
        assertEquals(Optional.empty(), this.profiles.profile("not a name/.."));
        assertEquals(Optional.empty(), this.profiles.profile(".."));
        assertEquals(Optional.empty(), this.profiles.profile("a".repeat(26)));
        assertEquals(Optional.empty(), this.profiles.loadTexturesOf("").get());
        assertEquals(2, this.server.requests.size());
    }

    @Test
    void readsTextures() throws Exception {
        this.addSession("{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/1\",\"metadata\":{\"model\":\"slim\"}},\"CAPE\":{\"url\":\"http://textures.minecraft.net/texture/2\"},\"ELYTRA\":{\"url\":\"http://textures.minecraft.net/texture/3\"}}");
        PlayerTextures expected = new PlayerTextures(NOTCH, URI.create("https://textures.minecraft.net/texture/1"), true, URI.create("https://textures.minecraft.net/texture/2"), URI.create("https://textures.minecraft.net/texture/3"));
        assertEquals(Optional.of(expected), this.profiles.loadTexturesOf("Notch").get());
        assertEquals(Optional.of(expected), this.profiles.textures("Notch"));
        assertEquals(Optional.of(expected), this.profiles.textures(NOTCH.uuid()));
    }

    @Test
    void understandsPlayersWithoutTextures() throws Exception {
        this.addSession("{}");
        assertEquals(Optional.of(new PlayerTextures(NOTCH, null, false, null, null)), this.profiles.loadTexturesOf(NOTCH.uuid()).get());
        this.server.on("/session/00000000000040008000000000000000", exchange -> WebTestServer.respond(exchange, 204, ""));
        assertEquals(Optional.empty(), this.profiles.loadTexturesOf(UUID.fromString("00000000-0000-4000-8000-000000000000")).get());
    }

    @Test
    void failuresAreNoMissingPlayers() {
        this.server.onText("/session/" + RAW_UUID, "[]");
        assertInstanceOf(IOException.class, assertThrows(ExecutionException.class, () -> this.profiles.loadTexturesOf(NOTCH.uuid()).get()).getCause());
        assertNull(this.profiles.textures(NOTCH.uuid()));
    }

    @Test
    void impossibleNamesAreMissingPlayers() throws Exception {
        this.server.on("/name/bad", exchange -> WebTestServer.respond(exchange, 400, "{}"));
        assertEquals(Optional.empty(), this.profiles.loadProfileOf("bad#name").get());
    }

}
