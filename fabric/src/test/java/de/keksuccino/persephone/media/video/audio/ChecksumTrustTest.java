package de.keksuccino.persephone.media.video.audio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChecksumTrustTest {

    /** R is a frame with a right checksum and W one with a wrong one. The result has a dot for every frame that counts as broken. */
    private static String play(String checksums) {
        ChecksumTrust trust = new ChecksumTrust();
        StringBuilder result = new StringBuilder();
        for (char checksum : checksums.toCharArray()) result.append(trust.isIntact(checksum == 'R') ? checksum : '.');
        return result.toString();
    }

    @Test
    void wrongFramesOfNormalTracksAreBroken() {
        assertEquals("RRRR.RR....RR.R.RR", play("RRRRWRRWWWWRRWRWRR"));
    }

    @Test
    void tracksWithOnlyWrongChecksumsArePlayed() {
        assertEquals("WWWWWWWW", play("WWWWWWWW"));
        // A checksum can also be right by accident
        assertEquals("RWWWWWWRWWWWWRW", play("RWWWWWWRWWWWWRW"));
    }

    @Test
    void joinedTracksCanChangeIt() {
        assertEquals("RRR....WWWWWRRR.RR", play("RRRWWWWWWWWWRRRWRR"));
    }

}
