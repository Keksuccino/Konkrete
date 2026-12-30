package de.keksuccino.persephone.media.video.flac;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Two short pieces of generated sound (a chord with some noise) that were made with real encoders. Their stream info has the MD5 of the original samples, so they don't need a reference.
 */
public final class FlacSample {

    public static final int SAMPLE_RATE = 32000;
    /** Samples per channel of the packets with 16 bits. */
    public static final int[] LENGTHS = { 576, 576, 48 };

    /** Stereo, 32000 Hz, 16 bits, made with flac 1.5.0 and "-8 -b 576". */
    private static final String HEADERS_16 = "ZkxhQwAAACICQAJAAAB7AAR/B9AC8AAABLBd3lixfBRhlH2kS6xNBRINAwAAEgAAAAAAAAAAAAAAAAAAAAACQIQAACggAAAAcmVmZXJlbmNlIGxpYkZMQUMgMS41LjAgMjAyNTAyMTEAAAAA";
    private static final int[] SIZES_16 = { 1151, 1139, 123 };
    private static final String FRAMES_16 = "//goqAAoUP/1//sABP/+//T/7//1ABAADYO6PhreX9hGLgZ3RVWrWxdvZS7tSQc5Qi+4XJWIHQ8CMOLEFIfxcr6YwqrIG7BmsZnFDlUkv6cRRCO48odxbknBb74vWhgar9qJIF1fd2KU0/QLrTzs0ucloiQmne7V"
            + "xlzerZWiS9JDciI1wkG8RIzgx+qJkPwF6h28P9vGoYHJn3JqqgxHiTGOEkCpSxDbKtFsR9tzI0GEZ1pat0/Ap8YamwW5H79AJIDdVuwKFSuiIjV6LraM5Cz9aXG2Bx7W3aIlSGK9mkhjHAnfKYsnjfoO0Cxs7A7o"
            + "2do+zqYMWFqrUSq13qOf3f2CkUMyO4WI30VDtqNZi0qe9WHKuoozdwTrZAuS1Zh40XxFhgJolpsDLpw408KFrT7h1C3oZXXD7RjALMWrFqKD8/PfdTmWqhFTOi7O9k9MZbqJfdlf0Ln5YFdB+JaEo5V1VjdfWbnQ"
            + "j3fuMioxMFODZGpSjWFghtqlUTQljzddXkhVpzuspCHioMGN/ZNNQwR1ppcCOc8sXYZVoXAYISKqqMX3SghI1bImbjhGgEjE2WdL7OZTVaCBudOhEoYFhwRKHiqkg03YZJMi4OEDJaeC4TUaqnoBU5UuhjqjCKhf"
            + "WX2iykGrX+qKlsa6x2UdnT33rNa/ZTpsffaSMOdZJJjzoqq2of1AaWX2pql/CGHwd98rO8C4gzeZnzLDFPwO0JOsNjUEr5TEQtExeLzEpmI27YKBc/LR6gioJUR8bi87KAAFf/5AAyAA8ABj/9n/+gAOgAIhDmMv"
            + "78PH9HBDJLCaWteTCgYuVKFdJqIbDutR14254JOyuURLU7EuFQqOGXWsLKGvc/nWl1Ilno0kFE2dKX1N+SCNrO8K4VIKakb/aG2ISAgxvaXyRoDajO0vWw1cLM5SF3H26q1+XHlys36E8y8imQIU+wn19yUnG9WU"
            + "8oAH0BfDqXAyAEwDE1M+cmWrCTinLndOFGrVBFZKpBc13Rv3goRcCcjFR2FC3paKTYOn5S6J8yw7GiYjIimAShE8CkeMejftY4cI2qRnc+W8yROiwv18mEpMgKLXZeiEDKjWXI92Bwji1ctmUIkKW6B451gEQ32F"
            + "EQvQ7aJMzN3wGycE4wzL3I8XiNlCnbnEgzRKW6AqOU6dGz0ypVfT6vt/n5CkxiU3w5cWRmj14kh+IMvUqOSTRR9jFIqRM7tiVPclZRPCN5uIHXgQs8J/6RPygoolNNYErnUpEPr0YtHaBdCTqVMjsz67/KxzR9GU"
            + "yemt3QOvDqdo5pwXSkjQ2VTYRuWXKjnvqmDn3y8iE17pTOmUlq1ZVyaudqCOrfWIQZDeujax0d1vAuDSWay15uLqgWb2OLXPaCRr+S4wllC0xcKHd5WNNr7bx3L2BL7RiNfs9ScpcFnxUfk71d3nrNiYKVl6QHoz"
            + "WoZCzrGo9KEoxJSnhcH6+yCMg/YyGYEaf2MsuyTiAT55366JWhzs/SKq1cpdjfZv88iubdDRJMLmEVDdZdHCSTqnzKvE3Ev/+CioAS9O5crp8e829Rr7rgLECfYQ64O/uxk+kDCcFesE07pw1/Ol2kl0PugiuRDv"
            + "0HPsZSW5bxF5qLS33fau/kFzhs7/QPtlNSV8QfMiuum1Jmwopt1fcNOFm3mmw3ekukqxxIgWMq40Q5CUQq1tkKHesdoBYgyxaYrvRQVuCB63I0tQXE9kRERCjz08VPinn5apjPUlpUTS81SBSVU+rua7VRR+nvUk"
            + "JI/bzRhOeFeRyrcVjXBaLD/UYiYqK513ti0RJfbSJVufjC+QXOiflaCaZkL5HQWCEnIwMHDkXk31IuFMalcuI1anbbneR6SiKJze7l3T08Nzt2KC2fSsz11MrqwQzFGd67VbHusFmPvy0Nu0qrRAIhSMtxcYjB9W"
            + "WVSg+d4MF1EHZUeSMBu2Jg23rzNOt1hGdIjNItqIqfDthpSW3bQhKWRC+rutMEPeDrsxzPzw5sd3MyV+wJH8wcrx5zAfAjNTTloWmaIqkYoy4al0ZwT3tySNIqCmpo7PMWiPBPS4nNBLF+2sLSiE7XFX8z00ogFp"
            + "hgSjg5iXNbXzAkYmrpQ6QsqbcUCHUXPOrdebJ8yGQIWVKfLNW4iEaav8nIgVmVkpSqyYoVV2E9SezmkIi36rwZ1uLnz/URjxpQh7dCv3wIrbrgbTDDQWd/uU/ogyUWsQSHaZhN4iCpbLo83WKsZ78PMlKt/XyUqm"
            + "XLKbELWwZUB4talzw9XErMkE5wloWAqEpkytRe7NGRQZkwAlgAuQAGf7q/s3/FX9qEHSAt/XF6v8GIDJQvwdfRJSkyagfyO8XFrnI4To+KxgIWpskaUIUNliUU0ohG5A6fSBOTKJyvWxiSUncKCkrps9kKkiISVj"
            + "oyf9nWNUS1vDJblHJIN//4wI415oKVxUSqu6EFA8+xPqMnvBVb+arsuqRnIO5M93/zCjvxEKduHzckQh0J/LdrQJygr4LRuUVaRbZEG/QZuaFIuiEp7F9YckplS/5kbDrCWvPmiSlyzbZ/lGRDswU3FH38JaiwJs"
            + "rjw6SElBxZSsUYzi6UsaOOWfOiQxHNXqvco/zcnoRhrjNF3XMp+IuNsuIjL5ePpM8/ESSspiLwaqWeVTQcqFSwNrTDIStgNub/F/9iLUjr7hPCbUrQCN1LvFD9fIjvZfYeSHYO9DQ5FVc4rjnkYZV9AmOxzkS2Bz"
            + "P2HdJo+oUzF0qQ2/0dqPJL6bq5uUtaT4noGlGnIM3YRMWd9bjhMLOngnFCKE36ekZF9PLdhiKEfjglweOy/cuSVVhEZ8RXvDQeLf6/XXdzCepBX6+3AeIRJ+0WiWi0lxrmpda4TDrVI3HgXXkQHZHPom1nBkskP+"
            + "vxEVAUi/5vaaWMi5CKYzk0k4Qds1AlrAx9ypsMfXw0OsMoqAnfk3iVwjdlKdfpbKCdL6aDhuyXyVsNl5ixPlF8Vqd8sKT126YFZgvEbGhSdCsuZ8NfQTN5fVrtg/CehVWneQ0I1wJlNdO8R/qdTzmdTXarhJ0CCT"
            + "2tqFmMdVN9Bfav/4aKgCL6QW5BHlwud5BfTMzVLJT01Hbq3Jd9EweF1Pk1kCaGeymYLldfWB74hRQC/niwEp2HLyOTIgtDTEUxT9/n9KgHu3rQmGpS3gIYiRHUpAKp3PJaRm5Vv9lzgXP0Y9zCe1QflueBlQKild"
            + "2KMFVq0Rs80ZKkDdqQ==";

    /** Stereo, 48000 Hz, 24 bits, made with FFmpeg 9.1 and "-compression_level 8 -frame_size 256". */
    private static final String HEADERS_24 = "ZkxhQ4AAACIBAAEAAACrAAQUC7gDcAAAASBFsBHHm2GjpGggodGrvRwU";
    private static final int[] SIZES_24 = { 1044, 171 };
    private static final String FRAMES_24 = "//iKrADiRv/11P/63AAD6f/9qealiP1d+gPjymxXXsaoaw0TJFsLQ3H0gmoBXDIES0Yu0oPZQbdwq2qPhECm2r9BilyheG0OIyAhcuEo1mx7AX4KZJjT+Rrw12CT+UDienbeU2LbiTsuWmFw8IqmAVpxLiibkBEx"
            + "ce7tjpaVCTluSDirwDFUKiUwzE9GOUJmWVNnbPsfUt+R3UwuyPC+jvnBQFQm1vMiLREkJ1OKnDmqs84E28qQbV8BCsfEVeqns5uw64Y2NA+KWi9j54KSgHQl1ARVv5TbCeQ9KBMSDfy5yKEGaw8CjZrxCJCLcez0"
            + "aEH+fNaIOPWydmyalbZpMMXzwTuD0RkMte2LNbSFlfMGLRtRkJqQqW642WbHKAiGydHpgYAuLnG59v9i1hQEWO0hy5M0WGxkvs249LwIXAcTR94cqWWNN/GPxA+Od7EMU9+Ks6Zj+34tlTPAvjhE/GMxwdzsc++r"
            + "w8mMV4hdoXE4p+HiAAIstL/Oq33Js5lxCyZAJAl9oshejtMB1HvNFcHH9/F0xJxrNt1MKNdVlqDV/KQjNoYA/LCAHVtTsax6SwQhHN7VnZMDXDZXqQlVAg3nYyR13eaM8sGXtFo6uf+bOj+z6L/mNtmpaSA0SqyD"
            + "4nbU0Lk9eccEMM7TGvhDokx/dgssgXAMfdga4Q8zteyqFeklI/ZOowAFij/+JmADLYAA+W85jZHejj6ddVJq7fOUHpkFaFy/skU8+rfsMVsplNlykQ1YotftDOY0gkA/ogJvFomJrg/qg/Y2Rv8ph1xM6N0ZWeSJ"
            + "TQq7X0TYqDXk4JkUVgHe25FxkRJs0zARV4PCXMU6EbGMjmw7/koujkiWFGpyX8TzSvD649SikWGI/psVgZwH4eC1ByTn2Qc/jC1EcaZ6XGsSSIgDTWQdUxCGFuXOoS7qwR65EvUphx10lgYO6zIvarpaYxDEWOTB"
            + "DeIl2SlTp4DTicfbJOVse8bNIV//wmk4nhVCviNVgonYMcO577SY6bzaaiylZ3pAuPzBYVB1Wl3ouAV6K21HDUQFKrsYE8CRUSE880z03+IQr8LR65nOJVkGK5rfTUEqDTHklY+mAvcyatkIZSUlVmGNFn/shVCo"
            + "tBtKRCkGvLZ9NxDsIcdvggq3qAmI8ZBBxm0musgQoxV4iA9Ejwqb81sreAk4zTcPEQ9eXDNgB6ZJMwj0k2tArpXg2osNgJZbCSeWUNWuse4j7Y9wMWbBl2VJ5ScMIWM037wgsgq1h0bD3tnfERcZJmVLsbKySXGo"
            + "Ol147fNyrQTyRTjj1k/+/ejYvg/ZpR1TZUhmVyMvsFt7PSWIY0JuMZ8sT1U+CS83kU2Toqg3vIMfbtMQNJxNJQ9ZD+fNK+Dvnq/oLXxbUaebpPP///hqjAEfz0YWpYsU5QwS/REROTDmJCXGGiuP7Uov2pXluFNv"
            + "UMbsrxhkWcqnMuWdUWN9IqwnBBy2cEVWFj4K2YYoBbDKr0uBFDjT2pMdews3JvoKTrFCFEb/C9B/vnK/+IPgCHHua+Q8hxy6RHmg59dGgyKLE45MEkAiQhI7cyKlyhbHhEdYpQgThQ4dLGkPuAkK5KQldcWCV359"
            + "VL7IuEUbkvrkZ6uswEP8";

    private FlacSample() {
    }

    /**
     * The signature and the metadata blocks.
     */
    public static byte[] codecPrivate(int bits) {
        return Base64.getDecoder().decode((bits == 16) ? HEADERS_16 : HEADERS_24);
    }

    public static List<byte[]> packets(int bits) {
        ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode((bits == 16) ? FRAMES_16 : FRAMES_24));
        List<byte[]> packets = new ArrayList<>();
        for (int size : (bits == 16) ? SIZES_16 : SIZES_24) {
            byte[] packet = new byte[size];
            data.get(packet);
            packets.add(packet);
        }
        return packets;
    }

}
