package de.keksuccino.persephone.media.video.opus.celt;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 0.37 seconds of synthetic tones and clicks, encoded with libopus. The format changes every few packets, so the stream has all frame sizes and bandwidths, mono and stereo packets, joint and separate
 * channels, transients and the post-filter. All packets only have a single CELT frame.
 */
final class CeltSample {

    /** The references only have every 37th value of the interleaved samples. */
    static final int REFERENCE_STEP = 37;

    /** Before every packet, 4 bytes have the final range of the encoder, and 2 bytes have the size of the packet. */
    private static final String PACKETS = "TLDSAADL/MWHXbLfY+yLJwg/pD2pwJCrkwcLoUN5ZiO0XTj0820Z8N8CFy3b7Tp8FrAKf8tdP8C78kfwgLtJDj+K0mM3TFWXZlu1AigBkFbhJcHysKN7BF4/aV2ZTfwnm7UOO5+rprfzRYlVO5SafP+734TtnlwN"
            + "MKTVZ24lX6hTmxUqAZqnirlpzcfvm/O87/kw675e735yHVZv76NQkKJln4BaIgkjmwKO+Hvpwte0tJj+GLRhWQjyTmQVmLKbNfEP5QqtsjZtSkM3bcxgRlsBlqEAATb8fVtdmKYMnCqn0oV4tyTIg8P26Wk3GkSq"
            + "o9gLhzt7nsUypLDMydHk+Zm0jAS0Ah/NwzBy+UQ7hzToGbkCfPUEmuq4aEwSAQrYusKkDSEDspo2NbJtuN/aE1g8Y7C40OXHY+aEch8BOw13c9GZq2xJVNGK9RaqRtB6G1ewPQBtkUJ40Q/Fp19tX3bChGl3BbT8"
            + "/Z0CyQfpIXC4fYAExeUf6YgWzZiL474zDWTkRYn0M0NWyrtuFpYNtYywBRK1FEgVDu4T1VMarjBSPaiLp4pLv4iRJV2j0dBlvTUtT6YbOpliC/dwTGoDqpQ2U9UVWDEWcWPvi8IW/+CeYWjgphJt8hzJdF3t85CN"
            + "Po3P2YZ22wfN0APq+oFDAeeY3zSuPPvMGZQ7bh7NH8iuei1WJNFCEhR8oL64Ap0fAAE4/MlTydv/G0a0vuNEC6kh9qiTLnWUBFvCQ0GAskYLsQQf5kBvnCTW0+x81bZGL+UW215e5uTYZGRk2qymxqZiYrrjaAa5"
            + "frHYQLGAueNx5pmzLWLZcO3MgShW0untMSTBhVx+U57e4lh+r0kj1cfnyE8RxtKBbkcNrEUlUtmFihPHZdZ1GEq4ILT/xXT6tDQ+loOLQPD2CWs05pwJE8T8nAaxb9BGyOmz6nhVnkUpirBM9JB/p8NYE+ANYwiD"
            + "PruTRvNZtZk2xYeb+SjT9+IrOVXR3HXk2iI+0eE3o8R8Q8sA+jW2bLf6HKEG7qZnWIoX0cFnGum0E2FpdwlhrJvYG5peYXlvoHC6gemTEzzeASJjpQflgWWnaG9nQBAwb2rWoQ6c2chxQZE3RJE0y3eGs5SWWwbG"
            + "tt9bAeaXHAAm5Mc6iCBeOdx4Ax2yZG0Yj8KQY+RSK1QdZtauw0bUR+h2F6ikKVsAgM7yACrkwZHG3cPwKScuQS3yfi3COB4IdaHn3HDhwSKU/wCrizsa4HymS2DpdVwAoyNLACnkxv40S4ItjMWVum3P4lIvKqBb"
            + "8/hqOKKYeETyQW3aiIg8ttDSu+G2WwCrfccAM+RyP9vIjSP9Dc7GH9+vV6z50KXQuh4kVxQt+vY54Yrj+xATHnSEwii9d59OLRgTbE8TuQ9KLAAALOR4JOfC/mjF/zFSRe/wrrTEnrFZ5ff2lQBv6Z7y3xI2j6zN"
            + "qhZGuQLCWHCwPBi3AAAt5Ddn+WpeAgSVAn7uVR0hZhXsvvgTo4yNqwYL11vsgZiRy5jzdmjDSyTmg66UAIBB2gAs5CQTGhCJ/Npufk8wfiPI4mSHij35wvFlvPx/QnYdM0KLiIl4GpECx9C+10sAnFXUACrkdDVk"
            + "ZfN+l9LEY5NHxIpzaXA0HAzURzdaMQMxj+c/je/nEsDNzQylxWsQG0AAACOw2/6PkBZZ0vzU2jb/9wfKAb6BwOMcDeHlEDoGvBhzGgqitCLspQAAIrDcT6aTkwg7w1FcelPR5SoKBrYhCgj9BeZytzdqT9M2Q7UB"
            + "NrK1ADWwcrLw4IsttEb6gdzuCMmub7Ddz9/oYj+QkHgb/P2TAGE6NJ/hyy725z7ApIMxNiWsJRvdLw2dSgAAM7B7iZKa5HOxMPbaHi4dp4UEHelNm8d6/aUryccq2UEdzKIky9X/NnOHi9zwp3dR7YUCyAFmvgAA"
            + "MuzA3hXUd4fxD7SdVnAFbuSWiEowfmisomCBw3XUYZwU/JGtvNergUSJXtdJrS52FZnbehYVAABJ7H4NWuT1s9ihV3M9Rk1xfH93u7/Yw06CmrqV6+vlpw97YH8FR9yrUH/EJjV+CoJRyXXqhYygzNdrOikfsBTj"
            + "HTmWCTABqTeBdgHCgQAAPex4lOZ1sJisc3EqtKVwWY3Hb+BJf6AAmSzAeUzn8SO1Z/W3QDLdjAsUQkOWNvzZPaBVwTUvsv9f+filHfsBWWoAADjscGZn4lP8xVSSJ6KRHMK0JtyBWkDSd4pzObzYM7DKjHPtvCND"
            + "LBRbPzkXcCk3+BUqFY2zyqwovwCCZcgAMOwN/6ae+kXCsIAUxhGRTZwnUQHcW8VqNjC/9YkZvxI/qUu1/hk87PtYtmP4g359GQNyGgAAYtzFh16H9ZJM/tQdJCZUUg3NaRU8PCYgoHaOXBRaKo1MTgRnJ8HApuF9"
            + "WzVmdwDuj9hZyK4kClWRnaW8BOa1ACb5CSbBK93UknOU7XrcozDgV1iV3YSqEjFqV/xQbUGTeMLbMoXhAACF3Hynpk1B0CMp2xGz+APJZVAvVVgPYOqn8gurISUja75wJPApnyTe8TP13Hci1hqfPSljnGAL1Inb"
            + "5RCuIHcQC2PEatJ9kSduQpe0Lh8h+bQoXOeOjStDtOtxdYRzQ/36Sz+dhegCU7DzweXXOdXYzUNwWJl5mXaRtefQBFv1ELFtVxQ8JTzSAQAAgdzFgr1bsQmW3uIiIYM7W06BdeXesePbPB9ktr06fMJdxoC0b/XO"
            + "rWkyZF9ypoBQ5/jATHdqDZ9ULN1wSv2pUGZi0U+qHEFttkGtnm6Hc7Rue+X6a/T+idqSj1twBxDy5ASOsyw8u+REaLuh9NGcRVFDk6JX/TAW2umlycnuiKm7W172wAAAC4garWU5oYfT80ehC30fAAALiBSML1AP"
            + "2UDf+7UiKJYAAAuIVBr4x/JTPmbEvgrLzAAAC4hAIYy7a8DAMTPFAcjBAAARiHEtMhzHhQG+nB/2cX3kLk8G9lsAAH702OSf2SwQiMLM3ZdweL/meS1V1phXR2IQ64YZX45szCuWJ2tytXVs1c6B5cAdKF971NHu"
            + "spG/syF78I3/IdBSWuKaX0ouGv6qgF11yN5kYnQww7B7lEGMHsCxu9XknVB1yifJbaaOIkr3jJAiO0LTP7R2v/COYlJYVRzma7QG0pQAAMD0foMB/fy01Cb+znNpHjw8RVXDL7I6y3BRSS8A0ujQQjadFq3CIOCC"
            + "VOGWVVfxJ5ZOuCOmPySzq1BPCPTik57Yb3kgw3I1dMwz8U4m9ZQHELttcYdpQ1SWIO2gNzF2HRDugYB8w6ve9Xq5+zIgfIH0OAnpEaeRShZvn5ERaZT0SS6cAJX7omZEyR+iXDVwN0Fa+gGsrhjQG5nh11Cjiq+t"
            + "/FWcoMqJFhSIvF+02hrr2RsiUaTmiwyMFM4F9TQ1LTQAmWUAAMD0eNMQY8J/A/U2nDAddidw2LhMBmVK7CH43u+Wzmt7wG0z2WNGQT3awYqKFbLBihCXlLwfxHcSJGJCkOL2h2uoWQYAusYbaZf/Ps3C3mE/4NbZ"
            + "hg6aJ9ezEZChfBm9B/7WaeAuk7CxVAfYAUCT/O706joWh5cVaUQYMDuTE81YswgxFnvDAOkvAPU/3Ka2RR6b5ZPfd6cvGT0uO8HzcyC9pSrXcuihy5I/y8rP5BC0eRv1Go2OyHkuBSdbNbzBKUAAscRdAA2AaT0D"
            + "m6FJMVZZc/6CGx0zAAAMgDBsf21IFnmZzYWsHU1dAAAMgFr2pU1wZeN9gzFWBhtmAAAMgBYlg0AFew8a7Nq7BuNSAAA/uNsKX7v2pFte2IdddJ2fkygv7K0ZPj2SBxie4ShmV9p/h61T1TctT6i34IuNAGTeJ3PV"
            + "Le0kPppzYARaUrO1Q6gcAAA+uNhPUrVFG2KazxuAu3XvIstTbYSshjiJVgegIY+bgF6WUR5APFzvon8/9rGxSRA6jo9o0LS/f3qfuaMYU7QBBsEAAEbEL8NEEwIV1zWPyxpf/6Kow5JO1FIEPppiXjxl9Vott5ys"
            + "Qnb1CYl8N4NDC0kgxpt/KbbNFQl4rOzfdeiX+SmzypVBF+H7AJGqfwB1xHBwtxKTD10/YsN/gWs4kcXsvBPDp6NuIimJ0AshxYSwoB4wpHJlDSqqE6XWcxep0r6DHIH9WW31o74lBizIJPgi16FUDfFznG48Zy2s"
            + "k2L9+rkytWrmdVyWAfz5wnC00pt4X3ZSCunW847Y4SFJZvmWWSgiE+u/AABbxHBK/NBnfmiQSXh5SyctHdlRFXdhTR+DlEBAGthPmvfa13iFeZ8FBacXNWN51zN++cBKQG5OUEEwQbW9eY2WiFx4qL9is5/ZIXKc"
            + "ge4BYzNAw/nGWvpmU/ypVAjcBAAARcRDcrYbPYfBaVLO+keyh7JXOBTBBqCZWG5xtylWRiKpR65hXY55mt1pm/iyAhNRZVH6/muogJ+Hw1E8MJRDT9WU4F0GclQi+wAAK5Sq9IkOJLSHJNpzGNefMVOPSO8ykaeC"
            + "ZHos+pObrC1uWh0yPHN6AFWjoooH88AAAB+UPWp033grybRsLcAmWS3pY4KIgQICDvqukN8eP9jUDhowAAAglCEwgBXjJucHBunTKb9TEDLKe+9pUQEB+68VcHRgfQ4Hc3AAABmsUU/7C3HdngXnN96JUS8PS/uE"
            + "lnOyBOEhRwangAAZrBNIoqNp7lJ+64UYYAkg/vfY7EZMEpC8BQFeCIAAGaw3ZaJ5tsaj7jTueA6EcIIBAr6P/cQbeCo=";

    /** Decoded with libopus, 16 bits, big endian. */
    private static final String MONO_REFERENCE = "AAAAHP/3/yT9nP2IAmYBGQAD/un8f/8lA9sBDABY/kz7xQITA/8Asv/0/cP7TgVSA70AgQAD/Yr7IgjOBPUB5P5i+rb3+ArlBT8DMv6V+Hr4lA7zDDwLsARUCLX9GAbMB0cGngDQ+1j5FAeOAZb/mf4k+Lf3ygjN"
            + "BSb+vfze91n6kgj2BKX/1PzL9skAsAikA7kAM/u79s4GCwhcAvEHDekc/0IUKwCzCzUDGh3FBKvV7ebJ79oR5giN6gUBIh22A14epg+z/lYOI/Uf+fgGkASB9oAZJg24/Or35PPNAWYPLP439MIMRv6/858P8wOA"
            + "Btf+v/k8+R8F8AavBHL8+fBmBxkTLgOK/XHzNP2aDH0G3vtc/0QAf/CCClT9bgRQ+sb1qvdCCSkKngQoAWX6z+5aDMAJWwOo+V8Acv55Ekn9ffoN/g/+sAJnBkwEFP27AYn4UwJm5B8RtPv1C7z83P1+CXz8+w5K"
            + "/Yv6ZAdzBA38JQVW/Xb3Pgla/ocDtgO0+xf92gYh+rcClQUh/dIDY/zBAGEBuwoL92gG6v4K+QkJKQvg/qcJbQCuAs0H4gqR+58J1frM/1ACHQQfCOTgxgHMAzEJ5P2v84UJv+2rBAIBKAZd9zH+WfbjBZICnwJ3"
            + "+4cAM/X1Ah8AegUO+Uv9+fk+ARMEjf+W+8f7wf71BCoISf/T/37+l/8JBXYHU/1NBcr98/uzBXYEKQITBbb+0/qz/4T7tQNQ/NYEivvY/Cv9oAEMBnT/zQNN/vz8nwOfAiMAHACkA8P+Jf/4BnL7qQY6/MADIwIP"
            + "ATv8KAIT+5gEOwEWBMb+UwIv9PsKNfzxAyD62gQ3/DIEPfsPAiD4X+EdNNseT+8c+EECiw6qBFr6h/mS/poCjPNO/xQFGwIp+4T4sPuz/80oXzeUR3z8cvzK5mIHrA+SP1ceNeaj2OLdefs7ABH+cfdf938I/w01"
            + "FDAD6PNU7vb6//6b/1kAcPuY/K4GBAfACB3+LPX69g4DQgajA2z95/nQ/P8DMQbqAMz5L/wy+ksAQwJkADv/1v59+zQCjAZVAcH8Ov0E+/0H3ALn/aP2ZAtDC6PgqCrY+XT15P+R9V35W/dk+Zb/HAeQCRcCvAFX"
            + "+WP29fX/Bd8DywMG+PD3E/b0CgcF0gUwB1b9NvoFBbcO8QBnAyH1pP1vCQ0Gov5fADf8Afv5AzgH+/siAb38P/opBPgARf8vA2YEvwa29xX5T/awDSEIIfy09gUB2QUSAf76cQsWBIb8CfDt";

    /** The same for stereo output. */
    private static final String STEREO_REFERENCE = "AAAABAAc//4AAv+8/y7+fP1M/Yb9YwOeAokBOAEzAGAADv9Y/vH9vvxV/KD+6wSPBCAB7gEaAK4Ae/+N/jj9kftp+isCTwRCBEYCowCdAHP/7/9x/fb9Hfsz+bkFvgPdA/sB4gCN/97/4v8o/Wb89fr/+M4JfAYF"
            + "BZkEQAJBAIb+Jfzg+hP57feQ+gwL1QafBd8EHANQAE79pf4p97f4Ffc//d8ECA7zFk//swzoANoIUPmDCp325f63/5sEkA6ZCHYAZAhBAbMCpP6/+tL7wviUCM4IOAUcAUcBYf9k/jT+M/mh+Fz4ffcDCWYJrAWD"
            + "BRoDE/54/mT8tvqp9o34bvnBCxwKBQRiBQ0CDf+//ZH8svsh9c/2UwECCdUJgAUwA+YCUwAx/bv7dPqY9fP1HAZgB+oI/QUZAvkAFg7K/pXX9PztCjHvhi1I9nUI0AJREBAADOaQHlUr/QsBD7HtbsFL5tnlRu3F"
            + "7mT6OAnIInQLgAHT2AfYKAOtFHcnWPpTAGcGZhvF/gMVphsI/JoG1Qp6AGH1Kvhk+q8GVAdJBucCpwAl9+39bhp+GsQNpggw/NL9qfiq7cr0Nv/8AVYRIw4mBXH/3fYc9Q37KwycBVf9ifau9S0K4Q/TBxcDfwfl"
            + "BsYFnv8+9ez5fPXn+SMIawV6C6IG//4TBJoEI/z1+ejwBerQB5IQzRMiCTcDiv+1/Wj43PNP9pX9o/sQDHYKoQbd/+f7XADk/0QYDQB//bjwgvFsClQC6f1uCvUEUAlG+sb88vWq+2X3QvSWCSkNMAqeBlwEKP/x"
            + "AWX+EvrP8YzuWgDNDMAN1glbBv4DqPuP+SbyIv3D+ZT/z/v4Hlj5vwLI8EXyWA1Q8TjxoQMB8dYFD/iIDVv3EP6vAOb3BP4JA6f7nfhfARADYhYd5Qj9ZQ4dA8H2uO1YESv3Rf5NDgP5ywhRDMn8u/iH9n0Umfsg"
            + "+lwA7fXIBKgMMAEcB3z8Ef1BAgkF9P/k+zH7zvXABBEROv3JABIHK/7MAH8F/AFj/DH9Pfx+BgYLFv3M9y3/zwCuA60Juf4z/KgCf/3zCBMBk/AO+hkDtQmK/lAFVAdy+BP11AWNAGQCWO7W8RYJnwqQ+DkHJwWg"
            + "/IXwjgYD/OD8Nu5H95cJWwy08kwEhv8r/Hf3GwVyAzD+EPOf/JQGWQk++roCXAdTB+QC6tn1CY4EWfoT/0jg7g3nC3j5rfks76UGxQ7i7P70ug4J+6UC0AodDWgGuf6J+xsFVv7kAID5MwYVAjwAUgoGBjcBevv4"
            + "+y4Gef8j+/74vQAX//v+5wg4CtoCrwCW+VcERv33+WX8if6YAeQCXgcgCuz/UvoK/JL/o/6z9N/5xgWUA7H/4wl+B/IAc/e0/XkCb/0u+DL5AAZrCCH8+gY9A0/9g/04AfgDdf5r8+31EgaJCWP/DQL1Aa8B9fs9"
            + "A4UHbv8v+YL6qQOH/4T6JPu1AaUDUAQ0/NYD7ASK/oT72ACJ/Cv9jP2g/RABDAHBBnQGDf/N+MUDTQCa/vz4DfyfBYYDn/9QAiMBRQAc+6IApP/RA8P8z/4lAKv/+AKeBnIAVPup/XYGOgFJ/MD3SAMjBTQBvv/M"
            + "AQj/AP0IAHf+QAJJ+439tALMA3EEufsq/ncD4v5l/5UBBPke9iL4BwfiBD7+cf7xA1/46v84+sQAjP99+tsFDwT9+agAtvqI/SUDlPY3AZvgof3KRXX8QR6wDC7Wgv/183b8tQUXAWcLQQA2BwQLXPrv78P6RAb+"
            + "9/kBBAIC/aXyivTzAYUK6wIOAqsB1ACh/gX0UflFCa75SPb1/OsKUCgWG3g3lFqnR3wqmPxyCU/8yt3A5mLrfQesDJcPkjcnP1cw+x41A4rmo97Z2OLYi9157gX7OwCLABEAJP5xA6H3X/Jw93//Qwj/A7QNNRpI"
            + "FDALpAPo+CXzVPLv7vbxsfr/+//+mwD4/1n9sgBw/477mPxp/K4BJwYEBOkHwA1KCB0DLP4s92b1+veH9g77fwNCBJ8GowZ3A2wCbP3n+2n50Phc/P8FsgMxBygG6gOAAMz9ifkv/KL8Mvz4+ksEdwBDAFQCZAC1"
            + "ADsB5//W/nb+ffxO+zQEXgKMARoGVQPGAcEAJ/w6+8r9BPv9+/0H5gfcBYgC5/+j/aP/n+vP6UsMMA+YNrASy6kO7Ko4UwUY+3v6I/Ow8+X9zAfA5sX2sO+g/Pfn+fqvARj7YvzrA4IDFwERCrYNEgFmAe4GFv4D"
            + "+Vn9n/j9+Y30+f74BHEGCAOnByIJPPaH99MF8/K89gT3eQIsCqECqgc1/3sEPv5fBz7/x/s89G74A/4rB1AHWAs/BEoCAPxI/6T8F/cT8If6JAt7Cu0AjAPVBTn/GPc2Agv9UvpC/I/3+gPiBd0AUAe7/+T8uPqk"
            + "/sL8kv0l9IH1+QQbCRj9IP0gBMr99PqWA4EDNwHuD3kEAf4j+On2OgAf8Qv6ZwP5Co0NXQVGEIj9e/Eo/9rsD/p5E/f8hg0sBm3vuQai9RcDMQgZ/xMHZv9a7cH22vFF";

    /** For every packet of CeltDecoderTest.randomPackets(), the first sample of its second half on the left channel, decoded with libopus. */
    private static final String RANDOM_REFERENCE = "w9okSEQo4nBFEVafRJUBVMWxc3U/qEUcQzLtE0K0wsDBOYsaQUbaZ8NmULpClPfjRRWjnMP7UVrDoOWgxVRMi0QLIxfEVCjWwlEpLsGE/BDD4MsexYMoHkMkGKzDucbNRJwsbsTY0lnEI9npRJX2WERIAGLGY2aX"
            + "xhKisEUfsDBGcYQXR4csiUgtNPnG58fCRovIXUTT+0JDC6VQQ73VV0SMm15CjVJQw3hnU8RLQ69EOJMaRWzjC0Wr9uBG+nCixStHWUWcd1rHkWfdxVDNuEYP/jpBokduQ2zef0ICKqTBEbskwhMOY8CyKUDCzTX9"
            + "wnLP5ke85tzEXezHxoO6j8UPoTJChSjzQtJ+cUOfw3jDWqh0wxri0cNIr9bHo0t+R04S80hWsvzHMYRRR+uxZsTFoA1HPgaVRzTYi8a4KELEbeC8RXc2ycRYv+FE4eKURQbwKkL77nhE56RWw6iAd8OW79fE0bUO"
            + "xVrVZMXeWInEvNydxPaaYMVIw1TGCXJgRLaIrMQPvIbCg3BXQrt8zsOcLlVDcJuwQ8PGdUPfCvLCgW6QRTRoTMRwQF/Dv3qNxQlF9sKmviPC2lquQ3PDaUaYCvDFr8pGxG3ZQEQYKiFC6Cq6Q604SEFVJ17EzLl8"
            + "xXa7G8Xuy/JGeUfoRiKa0kV8kijFBDkYRDaNXkdMbVlGcnfyRXWizkSdca5C3+7exN0QdEWJ0fFCmlh/REbQY0PmgMTBzW/EQ4M7k8SRIdDCgorWxBTssEQNDlrFkmXPRs+4+0cvTaBFyY+zw0CeLEST6LZFuYle"
            + "RKg1Y8YBvwzHktwkxOnNNMOcn6FETHrQRB5W3EZ5L2ZGqFnqxPmHWMTwZ9fFt6aGRrScx8WjgTdEdVD4RfNcl0act0lEYH4TRTbhyUU56S3GsLOexyClzkaGPBtJQkfzRtU3pcZlxQjEZFbOxajdzEZ+6hhF1HpI"
            + "xfTpaEb+YerGNXMRyBuda8WE22jEv0reRE4Xx0WIaKjFxVQURAsV7MS8u4JEBqMHwyIF28Gg1qLCucFQycmZVUmEH5ZGoaiuRxA8WEXlknRD3DpYxIF/lENOqJvDnirkRAIpcsRiybFGAmBNRt1kQMZtgi7FBXzJ"
            + "QyIkzkROYMZEUQlYRfO6E8XNDoBF9jjOxVafFcWMIh/E3vGQw/YqlsPJpM3DT49pwy58yEOLSOvDkTlRQ0fijEK5BG9DoURBRjVUcsQh7fdFYF/ow6KCBsbOxjxGu6bvRTVz4kc0bIpHkLPERqOwoEInmGJEJ3sl"
            + "xIhl6sXZXhDF0L6txKCzf8M7/u7HioenxRqkiMQ3i0hE2vKEQ/rhxsRg6TRFHi8SxLXa4kTX6CbEDMNvROh3sUUvFp/EoD1yxVZd6sTTgXJEiBuORYPEtkZBBBfE3/SGxPNdesVL4w3G5HTixOq+t8KffDPEr8M7"
            + "xFFyLMTGjnrECOnVR0eHUsZNlQ1D7gmgxUvaPMLPddDEBoJ4Qhr//EGObxxDnE2VwzBVmkOEPsxEB6AHQ94i5UUs1EPFWrYUx9iRMsMSE55Dt5K2woxPE0OIRXDEJDTTRvdbDsZpqUHHY7xwx7b9okdLHVhIa3qC"
            + "RUSb+UNjeWfErLaXQ6Kq0ERA3s1C5237xVzvfsOboJHEW8GZxjxVqUWXtrtGHNxyxUTy5USOv8rDKDC7RqfDMUYp9zBB8LrgQ7GC9EOST7BGOfVTxQdj68XlQ8tGR8G+xfKoHsGoIkzCfZM2QxFGF8QhsDHCvUUX"
            + "xRdnTUMQAqTFKS37w9vGzMkRh8hFEsCyxTwkCsPp+77AMH6cxDJdr8cL7etJB8jcR+qACsPOTLjEAjb4xNAHEEN26nBBaw04w5devUU4Ul7DC/u3Rcm+JsT/3JPGY9z+xFjIfEP99u7FFdEQxarkTsUY1LzFDoru"
            + "RRSeqMO0YB7E/Yr2RQkDxsQYWUjFQfxpwtb2m0VhMi7EsY7bREwPrUO/m45DH963RMzFDESxU6TEJrcpQwXXicOEFR9CundywuLGP0KiXTk/0N/ARBT2/kLQL+JDmqE0RDS1uEUAgQVEtjhXRI5418VCirVEmK5L"
            + "RNA/sEPkxDXGGBgZRJQz1sVq86RAqORQwls+JsReicvCKS/aQ6rfZQ==";

    record Packet(byte @NotNull [] data, int finalRange) {
    }

    private CeltSample() {
    }

    static @NotNull List<Packet> packets() {
        ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode(PACKETS));
        List<Packet> packets = new ArrayList<>();
        while (data.hasRemaining()) {
            int finalRange = data.getInt();
            byte[] packet = new byte[data.getShort()];
            data.get(packet);
            packets.add(new Packet(packet, finalRange));
        }
        return packets;
    }

    static short @NotNull [] reference(int channels) {
        ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode((channels == 1) ? MONO_REFERENCE : STEREO_REFERENCE));
        short[] reference = new short[data.remaining() / 2];
        data.asShortBuffer().get(reference);
        return reference;
    }

    static float @NotNull [] randomReference() {
        ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode(RANDOM_REFERENCE));
        float[] reference = new float[data.remaining() / 4];
        data.asFloatBuffer().get(reference);
        return reference;
    }

}
