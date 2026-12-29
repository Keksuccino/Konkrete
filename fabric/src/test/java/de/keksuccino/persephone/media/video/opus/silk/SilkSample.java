package de.keksuccino.persephone.media.video.opus.silk;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Small Opus packets with only SILK, encoded with libopus. Every one has a single frame, and starts with the byte that describes it (RFC 6716, section 3.1).
 */
final class SilkSample {

    /**
     * 1.2 seconds of speech with all bandwidths and frame sizes, mono and stereo, and redundant frames. The format changes every few packets.
     */
    static final String SPEECH = "EgCuAIb4YGqU9/Fu2/jVCB8ZPA4ApyYAiZkhm+rLXr1pQBAAvhLNyO2MI0Ugh/MvfH94DgC+Hc3oV+ZUhMHvgp3iNgz/g51UZNpvn5xViocADyEizpnrqKrjPmUBl26bFuH6OZsuP1NAszaDnvP1CrEFc73msKzL"
            + "wDoM/e5+oIpfi9PSgMZuwhFHncQcL9lO6kCs17o6y0Yzog8bu+T/tszWP7XhBK8CPRT0mYt0g40V1VpMOgz9Vg3p/koXqNyvI65H6YHRR/IvIBA6/qE2Kg/6ldV1pr0K3alS90wTSSt/+6CamjF+ej/Tx2ofbsBT"
            + "ENaHdgwMlhtvZEFhqCOc80KS4fcRBkeYZhgkdBWegETsyGsuL76hi8D1FpRvKVDO+5t87K1a10Sf6SZr1bUrq24ptedxi0n7wcQdtlaBm+8Qb4BQENYduPw1c99hoxGVlIF3bvMeQkPGf++82h1twn1i9avENeCL"
            + "bbyewrZPfWzRYV5W41al6lfMV7UM2nu6M/k3PuM3SMHuEIKlfusZsgb6y4B5HO74reMn4sdmfmqzrJZRyMtfDyhycCbej6IviyIr19v6j9cSotzF60/dqNaWJ5jJMBuifeOBd8O9eQRQxUyakdqk7snlcsY7rFk2"
            + "ZmOvfXPvLLGcI1ziNmxqIf5RTT2iV6z/9sIHPTmC0mvfdsLAKAXaM90vugTmNG0c7s2LREJ7rpzZfi0R2cAxxpYs5HIoMRB9BcAGQYvOillnwQz95hfGj7o2t4RVj9G8VncvOC69xZrT2pku0NqA+DglgPS3HRpg"
            + "7aRwEebhz1FqFh88v52x2mazVacXOmO6VKybh60TJ3iUe3dcKCili+mkiaslraMsR1zoc4ACuxfZ1QfyCEY7Zt8aZVtsjhSjtoGzWHUmKLKZJpyiD8P4DWpowJm68zW61896Au4G6ZZ4/o66uqeqpouyvSwkKLUd"
            + "KnWvdAh0+WkvOTX63wFaDtuqLBl/06Y2fI09NOEn9LmwGCSujTBprd5URlOkqUWyW6ADE63iOYZWDBQkrW41Pd/ig+6P5vrZYDbAj69WWxUkrTyYar/9hM7Uwn0/OpkiY3hD/KIWJKrL7DlxwMyZyGmt/QUy/8p+"
            + "EU5tiDZMygktxSWyllqA2Ag1TJPdeLrpMCItNIc7367ExGSBvbe138EB6dQ9u3db2uNrMmqjF04TkjY+TMoCmzvsP9WPwUg4MaqEKTtPGnhb0dAviyPjTTqtXCo7HtDbisL2Q/O94onOG+eUWf/yHO8OGdUmQjlb"
            + "PYA6TMk+a/WhYrdbNDRZRgqvmi9DpG/fmx6xhRnKTTGKTW9MrgM0ieQLcOSdvhO7+FgIDlrstMxFw/8G9zRMzDkznya6noVEUsQA35MN5wQUkpEOEl0SO+WzDNU7jgf+LqxZaKvJiXtKJ9x9EQNnBEHwFkiEytX0"
            + "kt80H50TNPNb00BK7PwfjkASSIUG7idtgGo8i9Jri7R14GgYFki77RyCIMHRR2jdXTPVb7xBJoBGn6BAWO4vpVox9Y5lHxc8GGT1IlztdD560QKpMi+A9z0UZb6cSDgHVrawtzJsooFGP5vAOPK5Hx4tqJaSY3PS"
            + "eJrfiE1Y6wxQjdWPD15mDTtL5IAGZ5R6O0Fq5xfeHJO4kSrJEmzvrx97kJ7J7k3lSyGu32jIGw2MjA/bP4ZE/8IAmZpLwbWsv020dF5wWXAV4GJU4rdcD6o99X28KhmI7Qy4HMOQrPQEMxllGUvwtgxJudonRcu+"
            + "+osuES7WnKIWvRCXMac4V1o4fi0DkWDr89Ni/TDtSq3p3iUnoBBldiayg6kBAQ504Zi4RbOvyLAXA/EtQGFU44MWtTFfWReOaqg7Hio6BBezB3aG9PMCBM1stmv24OtgQShYDe5kDHxTHVvf/rblhGd3m2oEXoYM"
            + "dXig1guIwVambTNgL9imHhDP1nWOD1Fy7UiruevHnDWigX60zPLWbDzgp39U+Nfa/Y4PJbHmyAi9gh8TR9RcEKWME/TUkH8wICdQAvzrZOFeQ4HW9vdW8xPAWBW8ctr0zLgFQXmQVd5azluAlK9sU/xWDOUJEOpq"
            + "WRHoPU0KgHOmMEiHCb7IP8PdEarhUHbUyzJ0QC8w3EcxMOcTXUkE+vHNrtdSJosTK7salRtz5k9lyszNEz296Mfr/OXz4wgEH5dkwCgw2vMJ8aJy+UL7l1R2HOv5QOgehQGTPoZZ3qzIZUOlTd8VWEnYSzpQDkCu"
            + "H4DMh1Yx98JWR/KQEECnVBqxB70xpybYtuzJvCARQKSebXNgTYlD90Knfna/gYAPQJ40jZIHrnCQdYHW/PVwFASHjip4YBsRmdTklV8mf5XL+T6AEQQLKzMX4LRDxeteEe5StwNAFASsd0fZIg1rJpXVIFwaNCt1"
            + "QJMYEgiB1NW5XFyb4HPjeRzqo9Ha5A8IgrsAGcw2jprIN0vR0IAcLAhsiwXTglrNDDpBPsA3CInjDReCfuRwifghxBMsCZ7RjQhECWUVc/4yMDKuuIaATVwQDyHKGUscgjhRruNaZm+3N+2bft63kCv5oj/4+HeR"
            + "MpECeivb/6TGzNvOlwettGK6FPQinc7B43C8RyO/2A/FktsB9F51e8iPZ2wmD0QJmFh9uxwnUUKkyH5S4w5ECUPeiHnTNSLTTkIrIg9ECT1u8aMybInblJzXJYAoFAK2nylwpZPjrJpEcuCC79erl1BQ8+jPZPTb"
            + "qZYcHVdCj+f06vp4TwsgC08xPMYasyMjgA0gDYxgB+IJjjPcdkqA";

    /**
     * 0.16 seconds of quiet background noise. The encoder marked all frames as inactive.
     */
    static final String NOISE = "FEg6keP5wp+4AHI9fCWNKxPP33uAFUg6hBUuKsq9mDGldXfur870gf3nqBNIOoBlvO0te4y5oVaDAJ+df02iEUg6lbOYSWH6Nx9+cgie6TTJFEg6lbVJZQnGMQ1h+5XQy1J+h3IqE0g6hMyC9CEwEVqD1JCQIlz0"
            + "kkAQSDqV2cXOiLjcysvp2sdxXRFIOpXacTedl9HeX71seIT5qg==";

    private SilkSample() {
    }

    @NotNull
    static List<byte[]> packets(@NotNull String base64) {
        ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode(base64));
        List<byte[]> packets = new ArrayList<>();
        while (data.hasRemaining()) {
            byte[] packet = new byte[data.get() & 0xFF];
            data.get(packet);
            packets.add(packet);
        }
        return packets;
    }

}
