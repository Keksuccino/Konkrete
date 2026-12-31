package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import java.util.Base64;

/**
 * The vectors of the {@link HybridTransform} (section E.3 of the specification). A vector has the 6 values of a bin, so the frame only needs its number. AC-3 and many files with E-AC-3 don't use
 * them, so they only get unpacked when the first frame does (when this class gets initialized).
 */
final class VectorCodebooks {

    /** The vectors of all quantizers behind each other, as Base64. Every value has 2 bytes with the highest one first, and 32768 stands for 1. */
    private static final String PACKED = "G/8SgwRSEK0orBLU6brzjcdt+pD4FQNRAnkYNxthzhX2/vW0+kTkiR2oKXnoxvQK0NcCYOSVAk4PoANlGiQ9Sefe2+n/tgCFBz/8I1B09JjuhQDh+1bww/zL5lr8lbC29Tbzk/AC6gm9zyYlBgsatwe8Twn70eyGGE26Bep0GHoBZgSKDqn71hC782U+OC"
            + "fK2NRRKyrm7jADHv+8KypQCuYn6yL4+/mhD4n94hvO+3JJnDlW7yD/oOOB/hSp3u9LCoQW4BWaVWbj1Osz/3mkoQPCH7P9fAF++eUNSPMdElXlFFd+Dc8L1hyAGEZP/NC9ADnlWQc4qLPo4Rqn/Mvxuf5955P5Oaib6GIGMrY2x8gj/gLB6awBCLnUORoe"
            + "8f6v/5IAbAAIAEr/p//OGdT6E1S3+Ybg8/8KVKPnQd+e/5v6u//qqg3mtB8mAogIBv61WQMVwOnm/2T+Bv/fGezuDzddvG+/dQNgDkpYDABo+R3/rAAGVEy6aeOO+dn34v7A90cnIfVYOlrKuLsF+eS6trUnNacKxQuHEagVhhzhKi9LH8o2AY8LoPu1E5"
            + "X7eVZPDij2yRJI90JYrg6175ffo+Vmz5q4EjwW67LlK9jB31TBaq+u/3Kncf6QESf+MP/zAy77ovu/qf0ASgYR+a5LFrsWy04DSvb7ElFAalFNw+XvvPCA8xQrzssaNR+z7zXKBxkDVlLp/Dr5lf709eX/lbFGAXgElv7Q9JkBxeryAu6p7vwutbxBxycQ"
            + "8gQIowWzBVP1nv/f8B0Ejaof3nD1OLuQwY86MQUrAozbjQy1xuIvlUzs5ycWjcPdQ4tAzvSW/Wv9pwZJWFID4PvrE2EjkyvZHpU/wEjDqpD6ZwCKBb74nf88s9W45Ssw/fwJ7/c3+1S7Wk62LMb+bwo7Eh7gJi5zwnFEz8WV/60BFgFDADf/ZgDoHmwFtk"
            + "fbO8DCbfuV8r6y7guTJXYSNEzZws/m+0UHDxTf2LQbEXMBnLov4JsCs7xlDfwJOxrmDrMY66/WvLLIy/qMon0gtc8H4HesI8LqDI4fqeizEPcUMQp7vkrr5r9SGMzWVDLDnGSptg/79MDfUuiwvPr1slpc7BnIN6idVO0OaQuR9nW6tWJDCpMGOgAHuDUj"
            + "MhCuAtv+Vv2Ao3FgnBYKAmT+zPw8/QEE9ADhBmMArQOUFU8ZXRMmKUBaAb0MQ0OtwrbkE0jypA0d+pI8gKpGxu0FOwIe5S73MtDa8/2x869y+PUt/wU/ItUCtV+xq5Yk9hJJJCbheT4g6kn0Ntwv+r2n7TJE/pIT1PlBT8v+5fSV+KLnV/xV99/6iQ2586"
            + "f95+wtLARLxAPdCSkQORaJ708A6f5xqnr7jr+mFw4VcPN1JxfPDkmNUcT7egb++3MTlvtRGQ/fHq3SB2TyMg7n6SpAK09A9ZjSle/NuHmnSjoAQ2gosx5ULwhKDAndrFW3A9VvERDkdRG7+doIAhaAYLQ+b0UO/eamrSs7KD0BgQIQ3u/0L8AbpTtAaw5G"
            + "FtACPy5yB5tiRRn9GeHyRPhUDwr+ev+MRlVRpDfz4jvVVi4a7Qf0jMvq4XlUdgjb/b3bKf0UrLcwTyBJ34MFX7pJC2kjZlYeR94hu/oh9o64icZy9FU7GfL9Vxw2Nsq5FvK1rjzjLFau/gezBi3k1axACZcAQQGeAgPujP1n7cAAfbTqU/ews/iw+Hr/Lf"
            + "wCFEXQJvkRpALuPha1AUHnRTk2Gz/5EwNjygoMbB73AbxMYAxK5fwv3PhMRAChKM1k/Rc4FPutXL7aYbhYR2zhG+KVSq4eKc6NB4Y6/c3QCGlUfwdI965beEKgwxP5+ABXIHrR0Dj1r5Ee0/fNTJBZHrxo+AgBHfDp3+q4binkylDLY/l+OA8TELG+A8Tv"
            + "g/9Mn+q/BU0MFyUSqRE+9kFbxcDzC2b78vgmSh72FDQfBX3nzvuQCbk1Zlhu43H/f/UYyXZBh1nkAtgNRQCiC94D4SJGqi/mLwOOz2SojvW+61FMQCaQ+Im4nre2xY4SmBvPIGr0XmUeHezhJwP8F/Q7F0lFoM7mf+YdHvQvXdsNomYVfgOpvWDrAwnaAU"
            + "cEaf56PZ5N89d0K6Tz3ToF0YDgZbn4qPG8q+VtzcL3hOaTFycwqqit/g8BQgQO5g3q5E9XBDumON7SL2L9Bgo/E8tNAPiT/+L+uwBVA9vpOhB03LojoZ4y4UQcdM/8MnKrqFHN+aLh8vd13rPqHJ2U5fQBhKf5BfYjegDB4UWo3BQrAWoDsP79DvDRth2n"
            + "pXhi/lzb1vgQG62JUrVXp/y67Y1VIxgo/4YGav0zX7hNr/gFA9oAB//JlU//eQmFAQMAWQEzX37w3+rx/Mz2rQFpFZkWmEj6APKqePBdVyARgwLS0C4dkjxYIeELwU/VUnStlPP4+5QKkfjfFSz870hkQiTLM7+DxfawmchzCKsFZFPi+5gBRwBT939UDf"
            + "DwyJz/NPdxA7nbLj4C1irzYVIm/lv6nwKA39GuEAh+ENVIUtx0uHHDYg546MkBwd89BDOpPuyAC4kx9EdtBZY6WVTj9J8Bke19sXcGo/uFDXkUeSKVVnbihQWr95YhiEbIwwJLd+iZDa0LGRcJGP0htlnqCaMLjAF7Fkep4fdzvb39rkmG61EGaAMGC1D6"
            + "cA4C9wxNxvjit3FS48lPzuNAUgJ7+DK0jr9xL7C/QOFS2jYD9KtzC0POWAkR/BMB1/HTH23UsWO9EC2sIPWPAvT9af31GVohU0tZSgUXzNt9QkVgFzbIJ1j96Nc64C0IYaYMvU8VS+7PxedQKLiB2gvRk7pZ9w7I2AgWV8MGhwLV3qY5JQ3Br58aESAITx"
            + "gROvqq/bcEzfZvHSvkFDVj38pXeLxY+HQPI9yY8RwDvgEJ7tELj8HZTI4TWvuvRlnZPbkn8Oorqha9xvz7NSW8VHMr3NI3/S/5XABt96IAPeWMn9WoCBXo+Fv5H/wMo1DunfWAxqnvVia/IS/8gk/WygS8jQCLJ6ocxUHdSPmmk/HM9cXxNOpn67jcz7C2"
            + "6jGm8FMxG2QC6QLQAaz6TQBt8/YBad8tH+FXgQDxBtv8lvT4BHQxYwkCVvedxrtr9c8NMyhhsu7DlKJ48DjOBJtUMygPQQUjEhCjCTUoYuX7aQh9/581s+v+WtcQdql/Gt7+vkdY/KrRdP0jQ4DOg9ojXAvAkPrjFqrsmExGrTaf0v9JFtvA9zt92uj5/g"
            + "F5NxBh4TRrIGJbGEGy46MAdsIFSpkmNf7r70BUVcwYwH1A+e0CEy2071tzOXH9LgB9TAbthPh40vlRIhUxlFb0v+8VAYD3yQVX/vbcKRVBZt34fBB99GaxNqrIFUri/hTg/yPl2AJb3EwFHJSOJZXfRPhRJLv5jVkhHY7rfu+7BWn8IgIw+xJgorWPKfUd"
            + "oeRGAcNOotkj6IH3dPpOVukkpCOIKs/2w/F0SOz9dvsuK1Qd/hdRSwf6M/vM/SX9VAAr7JM0dk6rADwB3PxZscMiBgnDA/j7egFPmNNIpvdn/WMNUQMZ7Yoiq5/h2lIOO/7lM/esZPGV+2D4TgZMAK0APAOXBM0bHv1nP/lCXxTdyUH3ALBaYvbWjy6r4h"
            + "vnJTbqXXnMNePG/FcA6v9FGKf4qzDa+KlJP6TTAm0ZLQ0aoS4g1hTD8x/sVu2g7CibfhTj+wXMEfw7pOoEvmaT55QnM7F3O8XBNxQQJVrwubPKEolW/u+1HyqzcDbI6Y+uiSLrAAfwOQPf6E8ANLQhDZ0LmR40Hmpi4Bg+/EHN9PjQpykcnCpO7bIGjthE"
            + "66sQxvsJDzEFFh0aAn5PlvPDzzDcXUgfz8njukh459chyeUJ/IFC1UDc2VhvowsdBmgLbf7WOniafDoeojQHF+a2ZfsULlLpPgFUcTnpq0xANlAYx/bkNu++b+cAWvncAxX8ev+1+jkJp/AjDhz3QCqiIahEU0Nnu9BCfsAbrw63W2K6RTjyCwaf/BsX8e"
            + "dhK/LTobLl/7bwX/nQNEgAov9w/e9STB7z03wBpv/mG77LJbGpCkX/Tv5TI/EFWKkiCj+v7WE5/lAaE/72IhMAUG14TCXz3NvTB3aq7xThNv/THzE8F79NpQUjKsMmbbdMPX4SuAJd+Q8OrvAJVMAXiP3ADe/yBj/7Cnj5KALM7Ef6ie46/XS6x/La8c3u"
            + "7OaGqXgc1gWyL9JK9hYO4Xmwv1Ng4qxN8Fv22ecWJfg69x08TiqbuikZYTUOwerC4u2UF4Neuufd9//lOPtIA5ZFR/+78Xcji8E/o7sXXfbYHrbdKl3hY6TU5/0bztRMDDk5PFutFgSTCDYEewrlEAAIgyIuuNq6oteC66371vIr9P2yCtFvF5AgeyiG3I"
            + "r3zEvn/+8C3P1Px1C06ORJSScHTll6D0gCk2P98FolkwNtCjhYp+l2RgAO5E78CgFo3+uD1WQI0P377JIAxqoh8ehWnrYUUzz7RUrIQTP5zCx++QIPd/JgG1vkPVGN6CS53bbeYLtAfAyLT+6eZbB3EYTsCf4i5xb4MtgL/c+p6ai9C+e2Xh2iOZeyahjP"
            + "7EkFfdo4BB+qhyuiDZnaHRl+vvFZHVWTt3ZEXTlIBQsTokzcPwaynr3Eue292xao3+ATLCLnCOD7jKVPBiQKwfnCCF/y7qpa2Zj73JNWBL4ceQCWAGIGAgIXRBWlYvx7U1yxTgzh+TDf8awq77rt57oSFWYFBQCISRlSC2DyLJ0FAu328jEd1P73CF38w/"
            + "gN85BNAQrX//4EQgBo5Y2xJwt697P/3AT0JVgk1iVyVlQ2AxiY/emxzhC0+LT+QLzhoOA3pMqxrdAI3y0j9ao8Te4TSM7vNf2SsaAQSUbD+oQ1mvjfwBkjeALoVgUAfSoqJazG8bfRxoYrpq7u/rqjLhgAHuUCWgYE5gYZ6s51U5RRMeVJEJytzRX8SP9d"
            + "NCCIRkIWSOuDuVP91QyTF8s3mOwDu9C0BNJ/q64sJjxKY/YaeZfFU2vfzBb18iwXv/X5Civ2aRUt0AK1ZBXG+UeY56OQWXj+ow7LCI37TRTcDLGnpwBo+YDU9PTXrw2iD028WVnjT7fPxujfMM1bDsEPdiAvUA7ksftP/2D5s/zn3hcCPQMIEMnxNk+VF8"
            + "LrN7ggSTkJnzEC4bvhyvd5K0LtkFZnByGg4Q/wBd+1FvnfAA3+xwF3AT79wQnwALIAZgAowYSW7xOQDPgCrgSHZJtpBgI+6NbwtAV/3ETiD/TF30C3GWcg4uu5iLgkImL3NKqCHqst/WtdzdH6fkyGCMAXOyvvPmzmnV7YVKm3rSYrGZb1VgFO78sGKNT+"
            + "AFmgk+myHigFxlOknj/fPwAJ9nAn6s4swTEEiazc3cvHo6Z6xiQKRTYU46wLG9pZC0LG31+x/V7mfgGepNusoQHGCDjnWCqHRqf7UQCv/hP9zvVNAHb7zgBd2OXwFZJZVqQ65f2E7eO/6NzVsD7SqK48Es8+FF6uyr7z/vvd5bwSArasxE2+0120O/X9Xv"
            + "GeVK8Re9DIEpQKIRTqF3E612d6ovm8nRsgAXoCtgKeW2DdecaHHXj8lCtQDjgNCFhB8ln26P+PARwbAgwZJ7sZ7rdDCagXWCsu0WD9pf1pPy9AOTNs8DUSOx0HS4o8ruZ7BpHtB0KYQoMCFLWI+l/r9gQ9zre7NwgOnQxKQcEHJ0it+Mq+9Hs8B03e/Xj5"
            + "uyc++cgz8E1g++Ip+AIaYWolntyk2I0L4p4Mogw2kwBkGZMa+xt3KGxc37oipvf4QPqP8v4kMzftx/bwgQviP368aSWurG9cTEGFAswKZwBytbj0IgYm/wsFt/znV4pbkcbT/e5DnjUx0sIe/8l+W6mfzGe2++sOX/dWKUxSB/GKw2cAxUFOn+UTUQAFKh"
            + "0Q72im3J3A6PToPsuh3PCj5U8xZeSLCDCcHN9OGp4ACwSa0bj9ud1Hr8HXGf6E9klgyat5tHMGfP0kCQk1bw/1X+Vgc61F9sL+CO/e1rZcdAepT5tFkdreDpW19uds8PBBovxfsKq6tRqNMI8XvtP4x44bAVu0HdT5iVnpKd/fnANG3pH7LblQDzk+3QXS"
            + "8f4gVDs98TGtYwbN7m9U6wk+/urtSDy9pa7KdB30P2heODqxsbUyFbFAQTPSecEvzsdPDw2o9gvlp9G2EVkehFEvQrgtA9pVYL4hLqT+80IrXeQw2IXiOal4uIFoFSVOnDMB3R7C+f4EY/9YAdYmav6lXYnXc9sF8ADaGuU4q9hRbRwGFPomFKMr+1oCAP"
            + "n+/BLYws6XSyL5AvyGOwRcRMLi9ib7TfrT4xL10wRH/wn+JwCxH5kABDCIqPQopeHQVrQqF+xNArICFv8s86/6dr49R/o9zVmsFjH3Swx88qqqx8YpABMDEwQIAKrfmf17/I728ZYfAbDu2AXb+rbR1f+0sGTXyyxAANPtb+295OvLHjiPF5sUjP41/jIA"
            + "j/+/9fQcWPMLI/ylcNj6ns7axEm6F9UJfcduIHoI5TdwDbhlGVXwANBO+v7nnzb/wfthBEfobgqSqlH1oQIzABfo1gDz3OMU4VBOw5YxmxBAK09QjddQUgP/q97sAMID69rVs0vy+cj/Dfakq/1l9+QNofOItFkCG/oGHLjEk1hES6kEE0Dz+LD+YwTT62"
            + "TyIlWPHvv4KEJI5XFy0fZVyusgxaOsqbXInsgn0smxhj64+Mg9aRGUDwm/O07BrV0eYi5Y5m37B7Zr1C4tdAQUCeDl3boD057s4vwQBNkQpAkPF98NnU7xC8b0GBTE7kVRXyH++QLGpQEWNoTYr9bNpzTg6/t+Nf36NPsh42v9mTMmSe8mqQWsCfj23g1g"
            + "7eordLOA1Iuvt9WZ1eGu4RqxA9jFCRaPYiUVAbKpAgUz2OLe+VFQhOiDrFczw67FNIlDgTMwwj3AiFo18Dvf/QNnAkYxG613xlLcHRY1EN75ECyhup3ZPwJBF31BvkT3m1ru0PIiylC/Yw408v6tncHyGaXUdSHJzMZbMcsD9hLcquJ6cjgOdf6B1oxhow"
            + "dl3+5RuMCuFJxBVimjTeTtQbSE/ezbrGzQE2X/DwIY/QOvHvKsSbYKzQWM9A0KlLWy/rUN0QB0rUtVhSiWNU4p3twnqAnf/0eY5htjrtWgGpDKQswiV5I5S642CSspFARl8oEVwWoA5icuS6A0WZlPiuh9qvgpubNhxVPe4vff9Uch7OzhbFsdgtFH/AQJ"
            + "nPxGEpL9jcAQswpaOQBLyoz1rAg8D9H0yBbb7pVWhjEQrMi9F/0mHPvSdtblLEQHAGgqW96zl/4Vul2+d8rax8up8/ZgBEPoseDZva+wMKpVR9T7sQeNNB67yUbCWHZDwdkSRf9HYgK6BcxPSemGmG0TTakJ9dUR6+kuSCAiP/X49RP5vlTRDBubrQyYta"
            + "0SVexxF6wHtMUJ93MlLP3uUL3tyt+TqMvdSQnh06gVZAPmVlTsRAZz9Z8SBwkPUXfz+vL+EAk0ngv9AFVDiSgYxmAA1gBamQO2X7RoSyzYFia12fVQEeZN5LkLS/0eUF/CDKZ/GtYATAFHIijNs6Zf9ry0INnVzao/N1JcDu0C7cogwYVH3wlXuwNMHOh+"
            + "BY8t1g/TS1oaybMf67AmJkdGCZ9JTO0M/atMKgUr3Hj+zPuw8+WbfcLPYvQSGgpLTKf2sOEXLhTbi8j8ClJnVa2d1475Y/lRVg9UeS08pn3v0wCB6BYN1gOT/vv/7/6BBqAaMPpvUWYDWe7ABY/EUN6a2j0UWhY37lj9m9JdFfIQhgJrA6nsncjqvTDlBu"
            + "jAxST+H+O7xdJJvFSpm8YLXgR3/rn+Nvwd2kj8zZ68CvRPAQQ7+6nxnvkEs9wDxgM1HH2rASom5G2lA/lF/ubUqwCqriqPAjFHRhIOgfnlA3UABQI0F+RYqAjC5Nkm9+gMEPJouPGHB7j7yfX2/WvhI/WUxKZFOhEX77LU0wLNqBYGGi/c5vtHnhfXG0cX"
            + "REcTJnsU+lw05TPmV//CVcw0L/1VDskIeADR8g/7mbL0+fgFHPzd8/U+scoh8/sQxlyh2PEm18IAMoajsVTDJfpZNS+gOvMVnRLlCMMIMwTbD/kSjDKcD6f2XA0Z8+wii0KAEOoX7xWtJCEr2m+w2o7dhwDsA/EBx/w8Gq1LWvwGAMgHHQJCFEwDvSiEDQ"
            + "LOAP+B9DLf/8cjVi0XIAQdKuZlVqAepRLRf+V7WIvU/hZoCgdcmdfz8vHvd+quULvVpfHr793x5BHf/MP+ovyx8xkNe+Ma0qwLzwHHDIDatQyCppMrsJieyPPv6zwWN9fVXbBnDt/U+FYkOCLEIOHL5226yfnoLxCyo/5F5/3vdv9gIKtYbi6HSv0Elxz+"
            + "2W3v2BJg/7jiHP+Q0U3zYmonDMoXSx1NvYUDYpyUAuEHRQcpB+YJUBKT658dWAz7CpsL+fm6EJcCNRX9CcFGY+zI9O+6AOCCPXr8BghYC+qz5UIidIvYEjsx064Adps8yj872P4s7SgTYO9ZBifWn0xp3/X6f/0F+439oQWA92XTaQfl5wz12ALH/mP2Mf"
            + "8o8kGRlQa3x5JCmjZdNLubXsEHSxwcrc/zAqrxMf85759RCsLdLFUW5PzIrA7yJv/9+VfwiSP9PFX4rAfcs1U/ZO0T9M3xa+NG/1GxaSum8g2f9Uz0Gf4D0/1yVTzi+uYR1fHfVjy3OetGOePc8q8Hcrx4DcXwlfp59RJE8Agi5kzEaboHBTk76lKmGEIl"
            + "4jszn6aoFfBh+TT9rwRH4Z1h4hXhU6f+UPmG5Q76YseK5OECvNCV/RehhVfCGI8M0yr+DwRK8Dm9qBo7qhVD9Qj8NvLxDLnxhBKI35NZHtggXxquFk2GA9vRSud7D0KzCzME+bdI0R0qmNen6z+xB94q30Zw5IESL8YeSTM9rQUQJF75bzlL8wJnp9GzFm"
            + "AXHTRYJyT3RJ+ABs3luTGXqgcP8BVK9cMksVKXmq7zpvYfUMBJzsmNG07fvD3DovYrr8q5Llw+rQpGR7nYFAM9A1j8DgCdOEDtuhQhzBaU1tTsVG0r+EQtHbQzSv4cAAcE1AI9EHYVyPP3A5TcfAUF3QIEoY/lVFNcj0qs9LvINt8KW3bn7zKyC/XbeQi8"
            + "9ALjULFUFpwCRv3Z8GcBO+GjICCSTs9PNcbEA0sFr3Ay87TRDsH/Tx9d/BdFlBQq43TvGblQ/ZT6ujpUOaT7O83txbb93Wn1CLoGrArMFSgfMp21CzkONA+YFOAnnlMLBIYVAwH81u4BIvmxBFpg1UC/nbD+1vTw+63oAPiC4ZH0ZaUUD7AqKUOl7wquCv"
            + "LJ7nL/Mdkh8gkfCwSC4mgftckhQlaYp5RsxMQ+4L403UqjWD4iYVoWMPiuAaQAhAB1/ga0kv86AZz+yQLw+I4PjeH4QLa0pcZ+/nH9J/Eh75zPlR3XDSgJGiOEXIbXzvlX87QKJODOOQrtOUDzH3kFyQAxQzVhJR0ytJj9/y6BCSoV1A0l7DmqzCxqKpAT"
            + "EQEFErpQYRP16Hfgj/oPH73GXFCfxbpdhfG+MKMFZQ4dIe+iPhLwGkYpkydmYoGdufvXGaE2mQtfVOlAUZo++RAKD7NqvmAL2BoXOqS6Ct8Kq86WGS4gDXj8ZMHX+5EUBq97HigIskQ3FTpxDkSQBN48/tIhYCq7fQzIDI9GHgrf/S6ncBdb6dLzkJoZZb"
            + "IZtwzmT1byHfVl/kT6MQX2r2CqLtBRmz8in/v0ReACOsEaIIn2Bzur9Ysm3vipQF3OJo6x/4j3UwDbAGEBbQAjBPb9MgXI9X8HiuKZB2giLgdyRzvObOfi8Ws1kdlmwaj6oOQW1pghMD5f3agdbE/XC+HLbwQIlrgWm2GY7hLf5NuW6CC8pWSRunAbOg6o"
            + "AnL/jgiCEWHtAhuO6uQSgvT1Ezr9dUn72XYDUAde/rDq3hxCT9zakf2oAw2z7s6YGeoFhgHC8rm+fitjM5DqhlSf8z8S++i3HWrVq222KG7Nm2RjZCj9gQFfBItJS+qmxRH/b/qfx3NqXYVpgHNTv/SyPDxJh1ZwS8ZYNzUT1k4p1hPh7WwDja7ozWyvTB"
            + "zyCqINYy1B+69Hxk0T2k5Xqkyy/tjlcsarVGNNVFOXtGris2NmM1ghjJ0uDBTWhlGgJCHzAgcE/NUFqQwiEowvKchKrxA3w+8UmxLpa61j6/QpOsk8qXoLGP3WY71E8Domra4Jm2I222b5BM3C6RKbLdTxGioDMyhJAKZrvQILAGW0RA1VJaYAQAMm9Uq5"
            + "9fXwWSIhaQRmC5w7YwcAY1rpoLyP+nUGRBEuLLwGw1zr6/ASEdZjbU0mqfYy1uCSfwu3+gb8wPzC1IPPIVa+47Wj5qs+QieqfAdF2nok2EpSKCUlLGi/B9rssdyIFav3Xje+xDy0jAce7Q788d0B8/yxqPODICj1FrqoM/wMnfwh0DPmSyhL2rAI1K9Y5K"
            + "gVmeJ/4r7XmtfmDjlMF+istWe3djIFBQPvvBBmkMf2PgdKPq9oys0D51QD2fnD/m01cBk5Ye5p9K8auWr5Ap5mF0H8RmfooWDD6WDUB6H7kAC79w8w2a7+/HhHlFMKCmLoBD8zVwT91Ahq6Dk2fpuuk78P0e1FrDRnaUvr3FwDfwEvqUiZv+h2YJmmcty6"
            + "yDzBkly0pr0kNPD/cypVo+e7Bo/39fug/k0mSvDNMEfvQLXlTTj/qgmjB8b8A+sWUfrdsesvo/bthgpx7BkV5e3rSs5ltdAdA8wayhHHbS3wR/cgF7vzROyD/ov53fFu46jNQN2M7AtaDhO+A5gKNx7o40fs107a/wYVTgxEGxC23ff918Xu7EyYEw/9a/"
            + "ijOeDeZbKZF/etJjcc0Vf3UROaLnRY1QGWzID1y8w4qF/PPt9EQqpis/cfE8D+qgCRING67UqoKXe0A0K7UVXpvDAKnAIolx4MEcY9o0O6tE3tYAS24dUqVJXk01Eas/kQCe4MfxFaRGnxgfxuUeC+eulKK0//ulmxDOkLZxhw7UCuGvNiFyS/XQiHCq0N"
            + "dqT26FP/Psnk1SVMIAQFEXPotLXEBe/+mQNX+dPiSVY20sTY0ELOz4QJ+RDkV+QWdy+KndlGTOcQBJwEniWWW6be6e7Y9ZMd1r496nn0udX7rm0cTgQdCo+vhuJ+HVzhxBbsUL5VjQHJOnm7B9FvDhP5xfd//2P/1QJdCdEi+ikfWB/BHMFXF3ITVxqL7Q"
            + "KogEmhHab5Y5+Q8rQ3WQS+7tLl+eUq2J2f7CQlKORFV+G8AJPnVhFDPzu/U+/pEM4dyRUhDOcKrx0iskL3MvGK9+NUaToWMQHoP/kcEkYt3AsrGykHf/DhDcKqo/Zb1ytJzdYKDq/YMez+9Z26WfsmOo8khy5e+dvtEFgVJSWV8CnuUXOZt7oq4/76kLPZ"
            + "McogBvg8B1tt/vyy470A+QDp4+ACnf6N9Hxawun9DEUBIAyX+xb/npQpQ92lPRP21EH18tMh7MAF7uqwAp64mgefKF6yZ+3XAWn/YPxlSSw3uPOt4sPzABdH8eJSVRxsDdAfufoI3xoB9LUSSfFnGPvxPRdkRCC3B28HmdE19WQNPWji7hUHCwAWBJn9cQ"
            + "TR97AepAbn/QcgEbSm7g8Hg/6p/U/yNvM98ST1P0iG98IHqvq3QQMKzaXC/k8TKQEuMtg+PejvDIMQHiut6oj2H/t4+73mu/p5FjL+9AJH20OzjBhIBnoD4f+1+WHuaPcP8AjmZL8/Epj8hNVqGXReh+iF/wMD6AA//6//jf6C+steoP1G7cX1D7U4/JSP"
            + "PqqPMYXnOAyjQc9SmZnE85H+dADmR3jhks3H/Vn6PwAF1wgspWTN+54Fef5KDsbi+2hgRJ9LOTD+GLz9FjH1JGSn8usWDVqnOGliR38ENAO8lU30VAOYAOsIuQBRGDcUsD7dObDfE/uo5uBLLCbB80sE/vxGXpUIAaZtChn2lu+IJEY3yrLp8G/22AQEsW"
            + "BGSdsOWeS9qSGx5RCvBg6yRAdXRUpQA0pedWHm6TH/sgOp/ZNNCqF0+FbF+v/IWO7sAUPVXTyz6OZi95JEUqxFDQzN7bC52mtDrQLLCNnv5f4UI8Qyk2qnrUnoSNsPzJSlG8lK76gbQgACA6rLuw3AoRdZdkyF7NGywk0026LOlg7r6qrvZ+S154zJiZ3C"
            + "JH0ogcna5dBYHP35GftJUO0JMRo5itgf/MlGxwGO+dL/jP6V5OnOapEYIWgbMf8R9dbtoPwDB98UCVx2zvHgAp48SHA3YwZ/DuVSLNps7EX4+PvBqddBIzpwJPMK4kJfmki0iubyBFAWprmJ+Tdg+Six1LEDgOtn+MEtjfUNYOmsRbKwpE++p+lqFgsKTB"
            + "NM+UQRJJfPyoEpSprZO/6z2GaCt8MGyB92FjRRmg/7tWTHBNccQ2zAXToLutG1GjCTlc/O4xpX/c4D0P7/MGveVqkYsn0rBR5SDtcuTZQa3ucEQfopEC33epeg/SH8+gW9DDU1whH+cklJU9kau8fbG7tm9h7m3fFy+TIQ/+VHssMlm9ZiHFMNxSpTFeFi"
            + "bqTM18S6WgJ3LXgH/K5y/JfeyvvZwsbWOzpWwatt6RSUAd374wSG+indkul8nntlhB7j+/L/jvb8+tnmsAXAEx+6F5sGFLX/RAYtDIBDSRD6VlW3kVYM1/YCIdVMCOSSWh+2O+8JGSRkUDk6PFIdGLkX8qBEA0XeQ+ksHNr+CykHTqMsq+1t9UdebtvGO6"
            + "nfO+k1C7D00Beg4s8tp7Hk/I3RTtkIqrvurJXWDYJMqgUACiVNiRSH6z1KvcdK3Q41tfq4SNJE9yr5GqG4DhjA+V8IxO3gD2zNputnT8wpLhBK/AxL71S79IGy6e+QBSgDjd0/JIfgfvXGzXtn1g2zJemnnCB3H+fMExXoDJYOpfocAKX/zP88AGanKN2A"
            + "A4fTY8a6/4gXbk01NFkOLBRNIVAWw/vWAwb/2f9aJMPa/CVtzTRfiGFERdYIu6t5T/4SbOPq9k4lJwZLqkk3lvr3JEj3DVqv8oTVpgALJRgL4RQK8M6tHafDN7bZkk7jNsMAW7zQt2ED1AARAzUAeP3CL/20uzWuP/X/XxeJ8twF+vBbCZbViKLhAGkT3f"
            + "78Fp79tEriEBkQSTR/OTRRox0K/1EzLfGIWsEPQyd66CtbqxRU+sMGPzN282/yWjsN3z3SDu1yBHoSQ7ROOkXsHQD5q/4nmL+nzAdHzt5nAnQJjw0QDDrsBQB3ReyoarsfVc/AW+IEQd9elhXs8O781w7u9w0na/bInev7NgE4C40r+Gh5zC7ygfuYss71"
            + "bBH8GNMGZmOds3fhtwxX/6v+F/jBAy4w3kqF7bf1zvo+pJC1rR/JTaYe6P7mA0ezPC6Xao7zdQjaD7T7qiAi+wZRumHkZ9ABRd4L/xj3Vv1F0+PvmAcN5e+mZPrF+CvB8vvpk9nMTTgiqccHnTN3wtj4yh93C98u+Rvcn8gBnfbVohD/MjCr5gL+X9iVRw"
            + "OjeK/dv/QcPgL7FhvsIzY2o0/Uu7N9LEwB9WHQHcCzNgZFl+YirikwAaEFEwEFOHwsafNBJwYgAka/BUuumtwUwUTekf0m+IKuN7iL9mP1pRDc9QZfydUMm4cBNPsu3I28gPjXjWKha78J9OUntesl9LhVYqykwig6AaMcFEAnga9hs7HTnyDdBc6jlumB"
            + "4qgEA67GNaRNtKpS0JzkkrUZ3XhWbb+WB5EUWudSoxQzVStK/zMXlP6EIdL/F2106m0dNR3TXCsmI/XiVJqRZ/Py/tT7+AbQqLBBBgDQGgm8CPQsSDIkePVPtFQBl+7b7M+8JkmDuwo0aDuAHkUY4FpfuQIdoO9o+i/mhQJK2FM6dGPgDwTn9BMhzQuoAh"
            + "YP3tX3x586A4nbkgWw9CD6PASO7rQr5CP0DUX6VTUewh9f3Ba7ISP0T1QrvewePV3SxayjMuss5fjubzPTS7MydPei/R9SbKmrDUHt6xZnth/kxwp/BHzA7axHkkH9isePHIQCoEhiu9TYWwFfLFzVIkM8EhAAkUV//TnyafdCPg8H6wAAknAHAv2v9Tqq"
            + "pC0Psx0TSVX0VBPztAb+Ay0gJwpJLs30HVa5IvifSP1OOhn2wusEINbqwf7u/X7/bwMK5jMcWlEspC23P1j+ppCccCck+bIF5PqPHbcBl5+av//49O2l1qC1PSje8V0iEeT5MtIUrOeq7OyuWPj7QfvKNv4vS4/WC81hYmnGMenP/ff+v/tFGwXz607Xlu"
            + "nRBgUPATEHyEwB/CcAGf33GjPxjiCt3hFVoZXiEjwXbRvNLbBfUdXWAujbOE21B6se8tmgDWZTIvk4KlwidWmH3ZMF8aIaBnMenvtID0fUKwzJzwMcAEfiVIojndLw63gbpQlOAGQO6eXHBNwF7v6/Hwq3Eimr7P4C1wMIwfXgKvfZWNMGH/JmERz1USEV"
            + "5I/TYAUlaVoRKR3xRJn9NgKKwMH8vSCtBwPIFj+pEZjYwB3ul7677AoUADDwcAI06REKYrceMSOaYMLmCnD6vfyJ7KoQcOVlCgmvc94u+NTGHuo9pObGMGULFTqSFfbL9L39xgl/Myj1LWGizzCfbfv/6dTvDQd0SMSstUPWbAyTB8PPBZzkOPc/H1MPB1"
            + "/4/islyim7/HnYWwcJrPQSu93RBGLakgpBWQcDvANyHsRKg9lUoTYdSCQ9A9SXdOr2FRQEPgZwcKb7Cv5BAAX+U//sxE0X9FkcBOTZFQH/A1Me9f430E4QpR2b7k4hBPsiOKWeiemAumrWGSafoofLiAdWxTcntUBrxvXSQK1c8wsDSOnNV40HygJKWnbp"
            + "ZMU913zbycst/Pva2/BnoTghDxas3p/9Qc9o8G+d3pINvu0+gQq6BksT6fvtACnj802/e0OCEzZn6eYDTc4aFklBN/+qFKI6G2mSUoQ9oNcTOXhMwNMhy8+xHMSDIZXcTv2OKovogRjK+jD7CPo5+unxiOqT8tZFz+Y0YWJlHvPJIOBsh/qXFObvXE4ZFj"
            + "gBakNeDuHzUgRA/5eMWQq7O3f/WQ6KDa7zhSGaHlz54vxt/hUMufaJFZJQfv+cyYTTmMPxqpbeuC+9/ZgJePgZES7xIx+s49xSM1Lb2020QQOA6ZfEyKzOQqr8Ev6SGHUMqNFfwKvCNBm1861g3Aqt+xf8lfnDsAsrVl4H3OU3OAisyOYut6ghECf74erU"
            + "AyH1oQA86zT86hcx4zT5HKhfmjRUyxBS6a3mCMXEBS2iFAXV6HjPOF16C4YGQQSVSntE3kYJ1mIqsOyiDJ/zLGrIEE75bQHx";
    private static final float[] VALUES = unpack();

    private VectorCodebooks() {
    }

    private static float @NotNull [] unpack() {
        byte[] data = Base64.getDecoder().decode(PACKED);
        float[] values = new float[data.length / 2];
        for (int i = 0; i < values.length; i++) values[i] = (short) ByteAccess.BIG_ENDIAN_SHORTS.get(data, 2 * i) / 32768.0F;
        return values;
    }

    /**
     * Returns the values of all vectors, 6 for each of them. The ones of the quantizers 1 to 7 come one after another, and {@link HybridTransform} knows how many each of them has.
     */
    static float @NotNull [] getValues() {
        return VALUES;
    }

}
