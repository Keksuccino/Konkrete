package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;

/**
 * The types of the boxes and everything else in MP4 files that has a name of four characters. The value is the ASCII code of the name.
 */
final class BoxTypes {

    // Boxes at the top level of a file
    static final int FTYP = 0x66747970;
    static final int STYP = 0x73747970;
    static final int MOOV = 0x6D6F6F76;
    static final int MOOF = 0x6D6F6F66;
    static final int MDAT = 0x6D646174;
    static final int FREE = 0x66726565;
    static final int SKIP = 0x736B6970;
    static final int WIDE = 0x77696465;
    static final int SIDX = 0x73696478;
    static final int SSIX = 0x73736978;
    static final int EMSG = 0x656D7367;
    static final int PRFT = 0x70726674;
    static final int PDIN = 0x7064696E;
    static final int PNOT = 0x706E6F74;
    static final int UUID = 0x75756964;
    static final int META = 0x6D657461;
    static final int MFRA = 0x6D667261;

    // The movie and its tracks
    static final int MVHD = 0x6D766864;
    static final int TRAK = 0x7472616B;
    static final int TKHD = 0x746B6864;
    static final int TREF = 0x74726566;
    static final int CHAP = 0x63686170;
    static final int THMB = 0x74686D62;
    static final int AUXL = 0x6175786C;
    static final int EDTS = 0x65647473;
    static final int ELST = 0x656C7374;
    static final int MDIA = 0x6D646961;
    static final int MDHD = 0x6D646864;
    static final int HDLR = 0x68646C72;
    static final int ELNG = 0x656C6E67;
    static final int UDTA = 0x75647461;
    static final int NAME = 0x6E616D65;
    static final int KIND = 0x6B696E64;
    static final int MINF = 0x6D696E66;
    static final int STBL = 0x7374626C;

    // Handler types
    static final int VIDE = 0x76696465;
    static final int SOUN = 0x736F756E;
    static final int SUBT = 0x73756274;
    static final int SBTL = 0x7362746C;
    static final int TEXT = 0x74657874;
    static final int SUBP = 0x73756270;
    static final int CLCP = 0x636C6370;

    // The tables with the samples of a track
    static final int STSD = 0x73747364;
    static final int STTS = 0x73747473;
    static final int CTTS = 0x63747473;
    static final int STSC = 0x73747363;
    static final int STSZ = 0x7374737A;
    static final int STZ2 = 0x73747A32;
    static final int STCO = 0x7374636F;
    static final int CO64 = 0x636F3634;
    static final int STSS = 0x73747373;

    // Sample entries and the boxes in them
    static final int AV01 = 0x61763031;
    static final int VP09 = 0x76703039;
    static final int VP08 = 0x76703038;
    static final int MP4V = 0x6D703476;
    static final int ENCV = 0x656E6376;
    static final int OPUS = 0x4F707573;
    static final int MP4A = 0x6D703461;
    static final int ENCA = 0x656E6361;
    static final int AV1C = 0x61763143;
    static final int VPCC = 0x76706343;
    static final int DOPS = 0x644F7073;
    static final int ESDS = 0x65736473;
    static final int WAVE = 0x77617665;
    static final int COLR = 0x636F6C72;
    static final int NCLX = 0x6E636C78;
    static final int NCLC = 0x6E636C63;
    static final int PASP = 0x70617370;

    // Movie fragments
    static final int MVEX = 0x6D766578;
    static final int MEHD = 0x6D656864;
    static final int TREX = 0x74726578;
    static final int MFHD = 0x6D666864;
    static final int TRAF = 0x74726166;
    static final int TFHD = 0x74666864;
    static final int TFDT = 0x74666474;
    static final int TRUN = 0x7472756E;
    static final int TFRA = 0x74667261;
    static final int MFRO = 0x6D66726F;

    private BoxTypes() {
    }

    /**
     * If boxes of this type are normal at the top level of a file.
     */
    static boolean isTopLevel(int type) {
        return switch (type) {
            case FTYP, STYP, MOOV, MOOF, MDAT, FREE, SKIP, WIDE, SIDX, SSIX, EMSG, PRFT, PDIN, PNOT, UUID, META, MFRA -> true;
            default -> false;
        };
    }

    /**
     * Returns the four characters. Unprintable ones get left out.
     */
    @NotNull
    static String getName(int type) {
        StringBuilder name = new StringBuilder(4);
        for (int shift = 24; shift >= 0; shift -= 8) {
            char character = (char) ((type >>> shift) & 0xFF);
            if ((character >= ' ') && (character <= '~')) name.append(character);
        }
        return name.toString().trim();
    }

}
