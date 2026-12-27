package de.keksuccino.persephone.web.update;

import de.keksuccino.persephone.web.WebTestServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(20)
class UpdateCheckerTest {

    private WebTestServer server;

    @BeforeEach
    void start() throws IOException {
        this.server = new WebTestServer();
    }

    @AfterEach
    void stop() {
        this.server.close();
    }

    private static String modrinthVersion(String version, String type, String status) {
        return "{\"id\":\"id" + version + "\",\"name\":\"Title\",\"version_number\":\"" + version + "\",\"version_type\":\"" + type + "\",\"status\":\"" + status + "\",\"date_published\":\"2026-12-12T02:16:38.611039Z\"}";
    }

    private UpdateChecker modrinth() {
        return UpdateChecker.modrinth(this.server.url("/v2"), "my mod", List.of("fabric"), List.of("26.4"));
    }

    @Test
    void findsTheNewestVersionOnModrinth() throws IOException {
        this.server.onText("/v2/", "[" + String.join(",", modrinthVersion("1.9.0-26.4-fabric", "release", "listed"), modrinthVersion("1.10.0-26.4-fabric", "release", "listed"), modrinthVersion("2.0.0-beta.1", "beta", "listed"), modrinthVersion("3.0.0", "release", "archived")) + "]");
        UpdateInfo expected = new UpdateInfo("1.10.0-26.4-fabric", "Title", URI.create("https://modrinth.com/project/my%20mod/version/id1.10.0-26.4-fabric"), false, Instant.parse("2026-12-12T02:16:38.611039Z"));
        assertEquals(Optional.of(expected), this.modrinth().installedVersion("1.9.0").check());
        assertEquals("/v2/project/my%20mod/version?include_changelog=false&loaders=%5B%22fabric%22%5D&game_versions=%5B%2226.4%22%5D", this.server.lastRequest().uri());
        assertEquals(Optional.empty(), this.modrinth().installedVersion("1.10.0").check());
        assertEquals(Optional.empty(), this.modrinth().installedVersion("1.11.0").check());
        assertEquals("2.0.0-beta.1", this.modrinth().installedVersion("1.10.0").includePreReleases().check().orElseThrow().version());
    }

    @Test
    void findsTheNewestVersionOnGitHub() throws IOException {
        this.server.onText("/repos/me/mod/releases", "[{\"tag_name\":\"mc26.4-1.2.0\",\"name\":null,\"draft\":false,\"prerelease\":false,\"html_url\":\"https://github.com/me/mod/releases/1\",\"published_at\":\"2026-01-01T00:00:00Z\"},"
                + "{\"tag_name\":\"mc26.4-1.3.0\",\"name\":\"Draft\",\"draft\":true,\"prerelease\":false,\"html_url\":\"https://github.com/\",\"published_at\":null}]");
        UpdateInfo update = UpdateChecker.gitHub(this.server.url(""), "me", "mod").installedVersion("1.1.0").readVersionsWith(version -> version.replaceFirst("^mc.*?-", "")).check().orElseThrow();
        assertEquals(new UpdateInfo("mc26.4-1.2.0", "mc26.4-1.2.0", URI.create("https://github.com/me/mod/releases/1"), false, Instant.parse("2026-01-01T00:00:00Z")), update);
    }

    @Test
    void handlesEmptyAndBrokenAnswers() throws IOException {
        this.server.onText("/v2/", "[]").onText("/repos/", "{\"message\":\"nope\"}");
        assertTrue(this.modrinth().installedVersion("1.0.0").check().isEmpty());
        assertThrows(IOException.class, () -> UpdateChecker.gitHub(this.server.url(""), "me", "mod").installedVersion("1.0.0").check());
        assertThrows(IllegalStateException.class, () -> this.modrinth().check());
    }

}
