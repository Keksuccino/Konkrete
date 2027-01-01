package de.keksuccino.persephone.level;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class ServerAddressesTest {

    @ParameterizedTest
    @CsvSource({
            "mc.example.com, mc.example.com", "MC.Example.com, mc.eXample.COM", "' mc.example.com ', mc.example.com",
            // Without a port, all of them count
            "mc.example.com, mc.example.com:25565", "mc.example.com, mc.example.com:25570",
            "mc.example.com:25570, mc.example.com:25570", "mc.example.com:25565, mc.example.com", "mc.example.com:, mc.example.com:25570",
            "192.168.0.5, 192.168.0.5:61234", "::1, [::1]:25565", "[::1]:25565, ::1", "[::1], ::1",
            "mc.example.com, name@mc.example.com:25565?key=a:b@c", "name@mc.example.com:25565?key=value, mc.example.com"
    })
    void findsTheSameServer(String wanted, String address) {
        assertTrue(ServerAddresses.matches(wanted, address));
    }

    @ParameterizedTest
    @CsvSource({
            "mc.example.com, example.com", "example.com, mc.example.com", "mc.example.com:25570, mc.example.com", "mc.example.com:25565, mc.example.com:25570",
            "[::1]:25570, ::1", "::1, ::2",
            // Not valid
            "'', mc.example.com", "' ', mc.example.com", ":25565, :25565", "mc.example.com:port, mc.example.com", "mc.example.com:99999, mc.example.com:99999", "mc.example.com, ''", "'', ''"
    })
    void otherServersAndInvalidAddressesNeverMatch(String wanted, String address) {
        assertFalse(ServerAddresses.matches(wanted, address));
    }

}
