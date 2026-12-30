package de.keksuccino.persephone.media.video.ac3;

import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/**
 * AC-3 frames with random values. They don't sound like anything, but they are valid and use nearly everything that the format has: all exponent strategies, short blocks, coupling that changes, phase
 * flags, rematrixing, delta bit allocation and dynamic range control. The random noise is off, so all decoders give the same samples.
 *
 * @param channels Number of channels, including the one for low frequencies.
 * @param reference Every {@link #REFERENCE_STEP}th value of the interleaved stereo samples. They are the single channels of another decoder, mixed with the levels of the frames. All packets have to be
 *                  decoded twice, and this is the result of the second time. So the first block overlaps with the last one.
 */
record Ac3Sample(int sampleRate, int channels, List<byte[]> packets, short[] reference) {

    static final int REFERENCE_STEP = 37;

    /** Stereo sound with 44.1 kHz, 2 frames. */
    static final Ac3Sample STEREO = create(44100, 2, new int[] { 698, 834 }, "C3cE7lNGSsEAs00RoEZD91yKbWMeM39lAve10L2c/wM3yV0Y819ODRy+D1X1aUZiZn5GZbgEUPDxwmRA96Fz6oiwT9OozAKicDoWcONW3WPoZJkoiiLNLCRINfShRZBPAbsvupcHI3AgTdwWG2ppUU0bXqErYTj2AQSk"
            + "hSSpSzqMHYLHvRFmhNXtbIoR1LqnoqRVdCA3pgKvO1dULz5glWtAgCwhSrFAEQ3RtvreBOXCU20eh9aYBML+9elh4jhH17TAzDkwvEcPeZnAn+xWhlgwcYs1FEmBoagWMzVT5nwXvhyCRIhlfoSXQlRXhJDDeQtkZ/0q"
            + "t86IgXPh0LlKEbESTTqb2Brl6LZNlP3D8JeDZxtURb7uwqaiphdB7G4NISo58zexNxFeaJZU3J9YjEfws0TNCHI8GMJfEKBaLvHGQpiku5eC8QeVt9IuiN2bLSviCH3ww1FKsxjcJYTTYm32CNnGO3o0nmttRWajC5T3"
            + "aP1sJQIjsg2vcbQVGtJWO1IAh0GfK6NBhrH6bXpkOtrYqFRNjiAmiTBggj20zxJpRDJU7+FgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
            + "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
            + "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAALd5yGVEJRLrEI8TrddVUCIRqkkS0n9kpaDAMOUoCCbF8aJbZ3zEk6"
            + "534opQgg5aPGo2SWBYAoAhEzTPitRGQE4BDAWrfVmSI1r4EgF0cPK8gdXKabL59EeM9+46lgaKHZTY9GatGOcUYpcAVADHwi9JjiObWjceFbYm0Yu+RLZNpX3BE5cx1j6X7pZ9t3o87YZdC41jwNE3ojcH0FA1D2DhGP"
            + "XcyiPBBkPulmQ/vE1t2l10LJhUfSgrWzAOIYoLqripyzU2TcFUCeFup2Dw5J8Ib/uXYo3QT5BNyq30XEC4FSuHKRMKLUEa22OP0w9eBLd9mCRiEaXLm5BQ6XWnNqedbLlNB8Qx0vpYHnetwLYCsI4n7dj/AV0MiOMFkI"
            + "W2yMOuAbC+QH09gJrk0buDzfu17V6/HDM8+p5Y8csnJFmBNpqUcfGrNBxXBfGGt+wUkk5pFK9krzo1ZrfQoMR83DImzYXcfqAwN1WY7zytQALEGNAPKOaa27SHBJN0hVCGfdTCyunIPHev4/8/+gbkxAo9sW5eCfmjW+"
            + "Um1PagOdgkPmW7r+UHFKZnrrCIQ7S/c+4jwIZlvaUAIb+qlvalvbR/kdls30YGy6KOtwPw0Ik9xonQqJcBU7Lux/OrlldsjktvHXApGfGXx9SDnLvFokuxO2ee21DiDj76ZZ0dq8EhAMPow13Scx3BxBWggO1VgGckMj"
            + "enAZJ+tW3wcTRqzUOS8QuApgCQChJV70xrRmzVjQOK2l7UHgRuUIOvZ8inEujABtDyNfCDH7chhwUuHGkoIgj+gwuO46jmEn1c2zo8/vNX0Q7wTPsZefLeKZEFxYL1fOSxlxjwwalmGzyxgU8f4pgOot+SgQTXYoNT5h"
            + "gwHTwNKztsrpIgSJLA2ybMfFd7KvSHHUvFSXN9w4+N7kEf8wF8ceO8J+PzGMEp/vvXMLYtVIlYq3Zb7bAiefNNWUEohYbKabFdYr9zQ4zz3EMxYLsoPvDNlRJ9+Hy8l311faUaV1dFojL3F1ZjFtFE6ojAad0vNfZrVe"
            + "z2tkUaB6kV8U7mqNt3J4kgAIFrG/xkAQN2Gnz5556ucs8QPmUsTGPDNYAAVYfY4fQQ9NKGUwKpw",
            "/qMACf2SALb8SwJX/+P6IgmVASr57/6G9d/7zwog+14Ey/xDBmj9jftW+8AB+/4rAiT//QAwABQABf/8/0v+lgLW+90DiP/T/qv6nPYD+UXsZwR7DPT+UAeCAgoNkwNtFrv7LPhP/8QASwFwAYD+///7BRoFwfww/PAF"
            + "NwHk/N3+/QFP/7j/ywB8//X/i//EABQAGf/2/3sAJP/tAF//4//WACP/9wA0AAb/cQCQ/2gAfv/VACT/nQAv//n//AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
            + "AAAAAAABADUAQwMdA0/9qQHSCt/92f0WAagL4gl5ACwBDuhA/qXxAv7EENcCvPiIACoEHP+SARf//v/8AAAAAAAAAFAAAP/xAAAAbgAA/YgAAP/5AAD+qg");
    /** 5.1 sound with 48 kHz, 2 frames. They use version 6, which has own mix levels. */
    static final Ac3Sample SURROUND = create(48000, 6, new int[] { 896, 1024 }, "C3cL9RY17aQgcg6OA/kRavaNogG1P+palux1UvJk7QF28JXwRz6gNlzfU/Ptr6jBvgP0IwZDmukjxEnkI0ieMzrlVXWhz4vodAkQ30h+AkDHjO9yhhiJtNLuzVeQavNm4YxD16brL+fRBUhIEX5Q1PTS4xBxBVAByKIb"
            + "KwZ8cQChBeOHI0FLEZIrXAfRcgHOPKGN2uySQMoN9SIxgYOdW88qxSB8g3wJn3A9gjBCfJbXW2kOTDYXR0BgGAD6CJ89kzObjLho57IH8NX35SjTS3Sxm2khOWGJlONNwxBTVV8q7oE/ejPoaV8/fbqyWulgDPn0QjAF"
            + "xNyIdoCF4ars5fNHlkm70PX1x/zNthwdpwfdX0h+KZd3d+DNXC9oi5K+TJUG9/ZRoDmD5DLZCrQBrxCRLfnNEarDndNELsZKyCQnGlp75D9qTIU3mtoaXr65vCnM1vgMId6negGRXaR2yt4FRv3TqeZurmXB2Dwz7E3f"
            + "qXsOi+fXqykVmbvyS3LVSovEAMBc4gG4syepgD426on2jMdCt41AdvCCIBDQaALf13pvnoPxNqDI8gZNxuO0fhqMcEGEbfGAgira5ISL6S/4qHDKn+zlE7ogwsENCbNMx8hbnDycIVULFPzMS3+X0gA9/dHyscNuYBlX"
            + "2zetmaGwQo7kidMmiREfjIUXbCqiTCudop0wbERX7YA7JoIsA4wKVsSSskZ8TCDPC0ESSiNxUTvMuX2ZlD0eBBzeSm5weOCfecTeLsadech8qnIu99or4coJUnKa0zkEN6jJ0nUaI7yJ+jTa07CdtjmkA3gjegE5GyKq"
            + "0+8MU2qLUHj/lJ+pXbBG8A71HdqvIA3nd6r65DNDGTYYlo65/iGSPbZHsGtHxbyFs5KjLW6V9Z89VAgHNC0UdRWdiJnEkZ0GQM5CJpGpIOrElG/o143/7SYV3t2alI1JCk9d7NWrUyJ1zsGTYc3kyBBnEMC1rwRRb2ye"
            + "/PHEDj3qQdPi4pKnVuDrV4cq5AuKJa9ciuerHxKPRywag8ZdxfM2t6YGJvyV+aSB1YMLfpEiSyrCBrB7ZYPKrZPmxDA7BLW/XbPxQUwZr35DXEzrWU6XmRrYzFUbMcNAB1YtVZ60NhUDboBdkIfu82+bs+QywyPtCtbv"
            + "+4neLXfgXkgUfWjoP/SnFfSu74IijD2kPKi2Rz5mm+gMQ18Ld1Z9GDXpgOjkwTlQC9v2ub1I8mG+dV06wc0gvSzyQ0Z4J0lu7qacWGtqMQRhucZI2t2yKwfD24O3BFdEWBK4cUXk3XlxXbh7w/qYUL2EIm9RkoIO1/AP"
            + "Q0m5N3CfIZy7lP69paiI4CfZxMttt5XQnSCEuKWmN380M8gkgGRnvFXIZn7e26Bq9HUwfTWmADUecIRVVo3AFaWJMoAAAdJtGOkQHqVjRgJRLRMKQIBIf0s2gvF2/VnAxzy8IOH+iLqsbl/ggafbjRktqTJlts3HRapS"
            + "YLxIgURB5oAYEBsbM+huYqhzNGwh9p+RQsh+SouISz9HsIeE2lNwdWsUu1Zk0OK33zjH1bmynkz1K0niNBRQWA/WYizVydddWOFgpgnawc6MBGkKzBAr4oAbMYpylbEPhRedUC5BXDQXWTJZy3VeR4yIvEKpL1cIFJAy"
            + "TaCCA5rvWXQNXm/pY1xx/nxG2zxKb1miXwlxdFrd79In2ebs5R4w3wY1StCq6jlIa7ZC1kAHj6uls3I7XkCNhJX0SVdAGD12dIKYUXpBn9Shm8JSakSUDChbS0YrfZ3rP0r7QNfbksKBNgLg76tmhzaXHiqGa2T5LHvu"
            + "Xyz6A50B/kOLD4o6XA2uco+GvM+LM33plDGlrNxnS7fIP8zsFgzJmHlUxihugk4YIh4BIB4+yuFxQgWohgAQGR5mFEgYyJ9a8dy0ZZOAaKOcfyvlZDeTtOHEw+twE43yKweKdnYcJRmZzk2LMEeYFA4CEvQowD1rGV9A"
            + "8hkNh+WkZc2KSFdv/dCf0tFaER5o9Fnji+MuPM17yBJdJ6wKrQA+gwI8ZNJCwYfLEI0ORIYBLADAHAOeToHYDgbQz+WqaABu3Xn6xsg338018tekTPxIyw7axJaDIOfWXStOt+PTuNHnV4WYQKtZy+fPJD59v5bmSiMz"
            + "8UPIDVO0kPLe9BJpP6QJ9M+hVt6y+l3/JbLOcHEhlDpprhJYCeHBaPc89W0cv4SV9DftH0B9D0rD0l90l4ekJsY3hqxkbGHsNnfKHISbwIJ6trvX0BpS5BJrpzIuhc1eO+gvYchylm46JrigfJyD+q+rwn6SS/h0ZlWG"
            + "k6+gLSNAmvnyKSoEHUDYIB9K3tAhCmp9Q5BZwRoAgBBMjJLcIAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
            + "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAHdj",
            "Biz3fgVSAwH7ffj/Ca35zwUq//7+Fv5k/sf/xQDDA6D/jf7cA/D/7fomANMAI/6LAd8COgI2/LgBYQDf/4b/r/8q/q4AcgCr+fb/YgESAB8CBAAA/w8ACv4ZARX+sQAlA9r8QP8+/pb/Xv2/ATr+UwBa/qn/jAVFA0T/"
            + "/AA0Aer7GRIx9bL9x/Rw7D4FJus8BTwSiwS+/vb4wQuO/tQBI/6b+w8Gb+2s/G/4rAfcCc77QANTDBEB+PrwBa4CYv/H/yv/If/v/V/+aPw/ArwBGgCz+WcCpAI2+nv++AWi/WMFPAAtBM0FEwKp+9z8GANOAHsDcAVU"
            + "/tgI6QZK+YD4LAHaBC8AOPdkATUDvP0qAGT/MgDiAOH94QJA/mj+mwJ8ATr7vv/kApIA3gCt/h0FWPa6AQ/7X/88AdUDvfzMAyb9D/4xAP4AxwHp/rsJKw");
    /** A frame with 32 kHz. It has three channels in the front and one in the back. */
    static final Ac3Sample LOW_RATE = create(32000, 4, new int[] { 960 }, "C3dD9JJAqpBVmSAL+D8nz6m0heZ22iRjRNqIiFxWqbhY+S9T8eKjx7vEYKhI2pTwNjpZvDvGZCa5leyLhpDJ8DEqvCj5hV8tIwcnooQG"
            + "Ggrq6CpVzSQH4lBkuBrE4LmlVUVMJzdGVVVxrzkWkHyXdzi3EgQcl7PCjLAxQpsneRpZgGsub9Ig7bWdUotDcwJiVAM5M7aTcZgAu71HwGSqnNiHIzf0Yz/2qVDXooStLMgnQLNExYCFM5UGBLJu0lCDGMpI4BIvxCB457F+6mldE"
            + "7bMmNY+ghcGn4ElwQYOku8UUpyD/54+FlgHHp0EccRzbpy+uUYlcVUsEFElW2lr3IFarXjjz9dO7QZaUl1qOcdZc/Zago6owalhES1QI93zPrdc8YvC64ubZtdHmZlAypKWqIhdloT5jNISCwZ01dMDqnP/QWn8Og/QSGy+U2kYOq"
            + "LiTtct5b7p2JMfVIpEGrpCxTxdUDPksxtrOnhyJKjixhekeJtq9FVlfFzRW8MXd7pJct/74tLPtWwoj39qZgW30UEPUb7CHxY8Orq9FAAQEHEGpvdVtO6bsugYOpQUElS6c+rmQ/fDTWtwGgDiRUcQCk12sKhcELMb43s6yw+Vgeo"
            + "6rWgZ8mCiVuxB00h+RpAM+S7cYacKIJNC/Mi7vVTTBVBkQtttld4psYouUXlTxBSfm2S6OBFXzmLJI/srUmpyRAwxohHWHqKxHzbri6orbXoiP9/jpWgYBcJA1D/qUuJnjYl0EIC6PggIZY7hOgpZqb5XE1in3p9FIR1gn9IIM/Bd"
            + "JcM4pAclgMWH4kEGpZyTwKF2oRO44xNYnN6ZdcpTgmOXbMNn2V6YOvmNGrQuG1kV69hUNkYAkZGCvYm7u2b+ioWkLNrkOB11yq62Rh27sBOtBXdrjHmRRQzNBgHotDR/WvMHmAktkL83qETlORjdNkIABg3xm3DhACtFAWYAFpDbZ"
            + "ApALBqDBlejQypD2oBlExlIKwQWkM2zPCSp+ScQ6t7VHK+K1yNb8jZY49KjVkL5/YffTVvaCk2eKi72ZuWkHv7OUUOHZlSFtQpixKHbGHMS0GEITOAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
            + "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAHSY",
            "65UDvgRY9Uwnnvkt9dnr++84/QTu2hub7jbxxQJWK5IQCPafDzILIgkSxZcE5vfRDsZNJAPeyIX4OQ7v/NnuGf+Q5coHPQOt7pYG7BCkA7LuHwKf/qj+zhpc/jUOUgaAGfMJnN5pCGUD6QW79vMM49pyCW8ETQKO1rH8SBrtBXkQNfxp"
            + "+loEZ/ETETryvADgCVD2vvyu/fLxpP8rElkGVvtAB0IGfvjI");
    /** A frame with two mono programs and 48 kHz. */
    static final Ac3Sample TWO_PROGRAMS = create(48000, 2, new int[] { 512 }, "C3eAYRBBCinkhorKb590FbtTbgfd/FWlBtkyI5SmFIjlVmvUMKlmwWc9SeFnSrXwPAIFs3MR6lhSqfCG+iQxcMXVfQ+tZ8/ct+b7FGTRLHGwGtaQTLkCGLEK00W1BKpkVPA2tHVTUpiy2YSMn5ACkIf3lTucy5wBKyXM"
            + "iSlZwJBUqsUambx0csNqYPgtPRhPF82H+akAY1SBPWJqycNfFBsuW2hrEIQN71FGSG6kK5QH5FZIzQdAPLI7MuS8jT97+oNddTdcJK5ltfurtSlZJxg2aSDob2hR0W26ABHHJ7ZmF5OueP4oenU00ntUKynABw1uNaJ4"
            + "oMLEQLrQgq5vpAl4AgQSc5mqhTtYp3fXuiB2DgXSPCEF2yl03ZFwAwAfy3uRYoJpZhHMTyLa91futhwT+2g1H/cxs9AyPAaUD+zn1n7glrIMzlVsGUTwSfXgW+1nqa0tdIBA3baOg8gz4BjwuHXtZoYWGspodvgc6KjN"
            + "ddtsiDuYIbxAG9IC62AZkebvTpiqq0PowiQ1/pmF3k0MQDHt149feZfo0BalPXsg9xps6SSwE4GWaWkJC4ch4j6LLzvUKfc7GxxtRrGItLoWCGtosLX1EGv3XTP5+4mHPsaXLNnqFYBuM+LSPk3VX7T0ErXkh7SusfTu"
            + "tygAAAAAAAAAAAAAAAAAAAAA/ZE",
            "BIsCrAe2ArkAKv7N+v38MAEhBFn/JQH5+nL/+v6X/5cCJv4U/LAAM//lAqsAmwA1/9n7tPwv+oIB4gRo/hf4HgRsAVj/xf7tAvsAcf6D/qMAuQAs/9n/u/9N/uUAiAA3/uf/9AFH/+T//P+W/7D/cwEGAI4AmP+U/Tr4"
            + "hfszBWwKlgYT/2389vbb/tIDkwSD/tT+p/x8/9UBHAqm+vQCdffq/Bn5owjw");
    /** A stereo frame with 48 kHz that has no mantissas at all, so everything in it is noise. */
    static final byte[] NOISE = Base64.getDecoder().decode("C3c7HglGQsO9pO6Rvzkx/ImGK0B1HZ4OmYSQQkerkFawZ21o836zHKvY1D9QE23BIL/E3e+bm9diid0+VB0KclnPfGueaxUJxCgPvWQYc3rPs0yBD0HbEgjmLUGEAOHD4BkEd/KFu5j2BWFYtx+MIBgEAIHDUsZnkRXJ"
            + "ukF8NrjK/BoIAACGIMjo5uUHnvz5TTzEZelfPuDJjfBjKWQ4TnwIbmoNCwVAWOOJ1GhMAJondQTee+BHABC7VIqRRs/OvEMcVYs8VHwK1k8eGiPDQm1/imWliGXL5VHjz11QgGbQt7eISL10WThIq0Z5Yh5MZkT6tyyJ"
            + "x7lHGL7rbpi9eQ");

    private static Ac3Sample create(int sampleRate, int channels, int[] sizes, String packets, String reference) {
        byte[] data = Base64.getDecoder().decode(packets);
        List<byte[]> list = new ArrayList<>();
        int position = 0;
        for (int size : sizes) list.add(Arrays.copyOfRange(data, position, position += size));
        ShortBuffer values = ByteBuffer.wrap(Base64.getDecoder().decode(reference)).asShortBuffer();
        short[] samples = new short[values.remaining()];
        values.get(samples);
        return new Ac3Sample(sampleRate, channels, list, samples);
    }

}
