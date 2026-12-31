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
    static final int CHPL = 0x6368706C;
    static final int FORC = 0x666F7263;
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
    static final int TAGC = 0x74616763;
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
    static final int ENCA = 0x656E6361;
    static final int AV1C = 0x61763143;
    static final int VPCC = 0x76706343;
    static final int ESDS = 0x65736473;
    static final int COLR = 0x636F6C72;
    static final int NCLX = 0x6E636C78;
    static final int NCLC = 0x6E636C63;
    static final int PASP = 0x70617370;
    static final int MDCV = 0x6D646376;
    static final int CLLI = 0x636C6C69;
    /** {@link #MDCV} of VP9. */
    static final int SMDM = 0x536D446D;
    /** {@link #CLLI} of VP9. */
    static final int COLL = 0x436F4C4C;

    // Sample entries of audio and the boxes in them
    static final int OPUS = 0x4F707573;
    static final int MP4A = 0x6D703461;
    static final int MP3 = 0x2E6D7033;
    /** "ms" and the number of the codec in WAVE files. */
    static final int MS_MP3 = 0x6D730055;
    static final int FLAC = 0x664C6143;
    static final int AC_3 = 0x61632D33;
    static final int EC_3 = 0x65632D33;
    static final int RAW = 0x72617720;
    static final int NONE = 0x4E4F4E45;
    static final int TWOS = 0x74776F73;
    static final int SOWT = 0x736F7774;
    static final int IN24 = 0x696E3234;
    static final int IN32 = 0x696E3332;
    static final int FL32 = 0x666C3332;
    static final int FL64 = 0x666C3634;
    static final int LPCM = 0x6C70636D;
    static final int IPCM = 0x6970636D;
    static final int FPCM = 0x6670636D;
    static final int DOPS = 0x644F7073;
    static final int DFLA = 0x64664C61;
    static final int DAC3 = 0x64616333;
    static final int DEC3 = 0x64656333;
    static final int PCMC = 0x70636D43;
    static final int CHNL = 0x63686E6C;
    static final int CHAN = 0x6368616E;
    static final int ENDA = 0x656E6461;
    static final int SRAT = 0x73726174;
    static final int WAVE = 0x77617665;

    // Sample entries of subtitles, and the boxes in WebVTT tracks. TEXT is also a sample entry, not only a handler.
    static final int TX3G = 0x74783367;
    static final int WVTT = 0x77767474;
    static final int ENCT = 0x656E6374;
    static final int ENCS = 0x656E6373;
    static final int VTTC_HEADER = 0x76747443;
    static final int VTTC = 0x76747463;
    static final int IDEN = 0x6964656E;
    static final int STTG = 0x73747467;
    static final int PAYL = 0x7061796C;
    static final int CTIM = 0x6374696D;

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
