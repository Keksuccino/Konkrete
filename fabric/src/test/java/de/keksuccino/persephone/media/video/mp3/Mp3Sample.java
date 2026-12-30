package de.keksuccino.persephone.media.video.mp3;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Short tracks with random sound. Each has 10 frames, made by a program that uses as many features of the format as possible: all kinds of blocks and Huffman tables, scale factors that are
 * shared by both granules, checksums, main data that starts in earlier frames, and everything about joint stereo.
 */
public final class Mp3Sample {

    /** {@link #reference()} only has every 37th value of the interleaved samples. */
    static final int REFERENCE_STEP = 37;

    /** MPEG-1 with joint stereo and mixed blocks. */
    public static final Mp3Sample MPEG1 = new Mp3Sample(44100, 2, "AQb/+2JAAGkBHwtEqpLXWi5DKHFtiIzHGG8mbVGqYToZY5669EbuF+hEVA/f8GDiIHsdBKBSo6ioB1IcaCoGfVK/v74+1pz7+6xJH/Pxjn+1b9VAhY4bGCbvf9yR3jGrv+57l0oJkX82f6WMPpB+QAXIZmVEgpOQqJpWr/8fs0AqW1/+"
                    + "c4SDerMfAYiAc8SVTMlYmij6waGHMVz+tYAzi5FmiATE8XA1FYbYqvcAigDvU9JVJJeDvjRlUc5hKAeiv/6E8A//ysmNGEP/gT/tXvMjQ4AF3Hs0YzL/hWdraWlH/gblzwcLjwev/////////////////////////////GSSaRK6ZApZ"
                    + "AnP/+7JgBDADG2u9xXA8JD7kOq6kjQ/TaRcNmeNySYiOJuMhkgRaKMcV8rAdB/jTsMbjUyx9DCpX85AAt8MPf//tHWX83PWj/Zs4f15yL+v58zryD5f1PrN8/L9z/zLy/487+X9Gc1+qy1kqBREcfF62I3sAG0VkECojSfC0fdYIKkRW"
                    + "S1ZXC8taLb/nxv6Ff/LnP//1x/53/8HzBl+CG8i/88bqn6/FT/3w6yyt5Oz7/X1FyevPof+X/HO3X/JclU0qQmokUhBkpKQjiOhWN1ZXb9lc/pYJP/582LnPPqdoIIMJgOkxzBqvz6B8MGT/4Bnr/f/hgB24ffBf5odg+f8C/5ejw//A"
                    + "gnS+vlTy/3Ff4d/wzjf//73h44H//3cV/2f//tHL4Nul9gMMd35Fz9quiMNb+n/x+T+7f+H65dXX9e917YdVvJNz+QdNeg5O81h+t/Xz99/V/t7neppqld1tQPyBDPxyVB4SFUU5bC64pAsGJdF35Y/2WPwID/6+8dBumOji2O/k8mK4"
                    + "E2gP/qiFGv6SX+MT/JFPQTG9liLwjCDj4zVFaA3NRUoAFqsmj1Uux4/JnwubvUbEbFAm2326J8bFlS9vuta9zCc9/AJMWB8gN2tuMfyzcFFttdwWO4tX0XCDFgzyNRQQi+iyjzvzOGOj3S81KBT/MzS0UnfzIaPgwXsReuPrX9hmFvzq"
                    + "NcY8fI1x6o2fi/x8mNnpe5HdxeHRgheB1WiBdNn7CYbTEcok6b1X7JPHORrBGytOf4J+UvXiTcMkaXoBjt2YXr7A8RuUZ2E/mJSUkTpDwnpdGIL4bzGfNIsZSPt7C7q3qOIG+swA0f/7UlACEbNdDFEHaaCOAoALsuGoAET8ZTTWKAHw"
                    + "B4AvLvtgOWy/9E+J+k//Re1YrF/AICGRAiN/mv+38pdyC73347R39d/HUtfp2/J61bu+2c5Tb/5nif+4xHbrZyf+Pf+nX9Oyt/f+Zz0VrMf//NR74av2zuv9uW5my1v5SLnf/8uHCG3cNcW/v8367svcEnUjXLAQY29FbF1ju4XkEYtO"
                    + "moUIsPGMaITidz4Z9KMLdcYIauFYqaIQ/JLfVIiXljvV1KunL//i5Cpv4fSAKHG+AaL/+5JADNADi0tONqVADispasbUhHGGZGVOOzj1wZeCahfQEdQhwKgftLCModlBSwvCALgRxcsEwRl4X4eXLvEJgJAIiDAxlmEoUgNXHo4XKC4B"
                    + "B4t7qDIJAOywM4bCzhxGHocLwBcXhckxcqHy0juD4nQpRPMEb43hs1gATm/B2qqcCKOZn+HD7//VfbeEll/6+qff/8sD/VF53+q39T+/1uVf/I85z3gvmIQnxfgavtgz8J8BEMSssB5QP/whOsl5HhyxwlBFD5Pai6EfJbLEsnwp3dQr"
                    + "YMOWLK03w2v8OgZHCGDL3NFD4wvaZcTl3CVRQgZsldp1wudUXAhp0YudSJUimsJJlXAASiM8MShMfdKsfMqaeehZZ4pMOCQaq2qJhdb31oEp0VETEDwGhTmOlwaY60XvGtHjtoGWQI6QCWnoG2Iy02HSGhyqSo5ahbSFJUhQZ0lmBvId"
                    + "OzoRQlpdYREACnoGM/rDDD/DkaikERbDOgX+x8+PzhQ6AAxXGIEYUf///////////9Id3C7DZxTbe+f1J5hhK2x1B7umif/GAJ3/+zJQMGCySj/Ht8qABA1gqWL8sHMKtS0aoWx8iDACofzbGIp49H4UaDh04w91+gew8140YrN1OgO9"
                    + "PTu+f8MnRF0pNeTWumEkjhioF3/BDebuhH/V/x358/6g////////////////////////////xHV+ed86DAdgf/2n8iKAIpL9VIrp1K36nbcP3iqj+BH4LNFfxzqwOXgKBnYqANH/+1NAEB0BYwvE+xOpQD2EiOWkTQADKBE0bjAHyL4B"
                    + "rUMEMBWBulcNXWoAJbMseJHiwU8RP8RsNyNE4IeBY6hxLnlT8txniMCPwLCCCcYmWI3hihjYRu0ghMi/AZXFXsWcb6ZsQkT0olp8TACx/pIRcX8mysG0RQJqCb2v//5i34mW1wKU/3fetVmrf5Pmuyc3jVwVht+qr6lWctg71Dvrd9hN"
                    + "+/9v/88cumS/+I5Si2W3HX7/jdijKszCDDue/esRd164JTJkpTGG1CkDcFwCxQFu//uDcAKQBPaJy4KVrbAVYQrrTwrUiMw26JX4gggbAqrihNJ58lAP8SBlgChOdgy4CmwQmBIWHQD+AYeBo4FUHXrBiAf+RAthE8tROpDQUTNhuCzo"
                    + "RDxYyKKTCK+NYGjmvgbQLFfAwYAANoqAlcjwyo3XH5Q8B5gcASEUsfoGhryOaBx4ZAYtDRLwODnu8DWIaAxdHgYdwM3BcDFyjANOYRd+ACDZw5CJP////////////////////////////w63eBhLEsWw8Sg/GoCwy/GtFaOWjySSpRS8"
                    + "xAcAyoCtKYLAhCWA1b+f90rXHZN/mRl///lhepLJoEc2EYWyWCvuGMfS93fz4fvfXdLqfXersn2/41LbpIQylzLnyIemb8Z5gzVxV75UbXlC2pi6qQJ3W6c4aGSs6m8/9ly6T0sBOJjFVAevdL0gK55o6ZRgFQc1SG78eHyDdQBIxMyz"
                    + "uXDHUczERhXXVYIzSSKWXRiLAQX/+2BwA0ADRihNHj2FHgtADBrIMBQJhD7H+fuTyBsAMBMRpBdIjwL9htvlvK7B0NXB7Taxb7EMp9sz8s4DCZuaE8+alHKCNEqPnGoHw0N4SjDMgWOfjDdUG5SjTZPzIGFbqDMPlApoL1fufV/f5P77"
                    + "dd6pu/33bZ3HfPaT83CG+5/w7s+/4/2syB/gg71XkeJfpiICIiJCIgIiJEkCiqkk8ilGOFf/9uCjGwwIb+Fi0V++a468ON70yCclpKyrqOlY8MRlwM1JNsfzwGfoTpJFJfeWjfz7NnfxSzuF3SeYFZzTaveNheFp3pwIGaTGRy5YYAQ+"
                    + "AxqmpARxi56oWA7ypxZsILYBBv/7Y2AOwAGoA182B70oO0DIN8rcEUEgAXt5b4Hg+AyhSx/gfKzSV3reRYpLL2xKw1tU1lLrFzfUlMs1zyjzj0gmiEkKVCSHUWWAooBeqoABIBwP/YD2qlYexjjOayfP/4Pe3/aLIhrhtuP7ee34P5R9"
                    + "vv/us07m0sikkkrTFTvrSnQ4p6jbzmY+V7g4wqJExNwRSBYRsj0m3y375rmWulaGvlaA8k+jq0Plgik/HGdv8rHM8sWCb/8P+gez///I46SQSwUXjA+eh1B37/ZYDd/vzsIvit9iongMUkGBt1tBEeQNYlMGCx4iwMLryF8XMssRiyWT"
                    + "A1rOANLCs4VKgjXCVNgMBGsBov/7knAjoLSAOz5fbqOiAoAL4u0FAlK+JSuXk66g74oe7vnh0QiKAM1OUpBEmgZ3GYG9v8EQooDC4njeLaPA02HI30FjcUQXIYfl0I5UGCgva7CaAZpL6zFMDSUcCMKH8tkuB5WCHLgwQAf/EH+6Ir3Q"
                    + "nIKTEUh+/P8kE/lhvcH//d0DleZp/PGQUEDAyQmxtFmhTg0AO4MdUBUcieHg2ZhUTOqYgBSD2g3UZjnl5fBjQsbUtKky0ODYKFMNemgKQsJgPYwoCBcuJ37w88aWMwKXDxRpE+CuJoRI8FI+CxXLxJeLg9gLRERllAPrcOHCYMlF/l9n"
                    + "uComsJsaAGIsj////////+ge75gQ5mnvx0xEyjFLSOnVi5v2O/7/f0JKRXEczdrSdOE8UWXQf///JPQ+ZegIp//K/GisEC438K0I/8nVjBQzSgj3AwcY504D+TmvxC46Fln+iGAQy4HWz8PrJJdQkew0mrwJ8uWxc9h3SqJoBV+PNhsf"
                    + "fgHHxKF//EKTjR08Vkh0ZO5GWfQoLhb1ivVD1kJMwz5Gq6Jq3QmV4eM=",
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAP//AAH/+wAC//cACf/9AAAABf/5ACT//QAjAAsAPQAAAA//4AAG/+j/zwAK/+f/9f/L/+gABf/9//L/+QAP//7//QAnACQAPP+0ACn9BwA2ACMAAvtt/8wFOQAO/4kAEACPAB4Bav+r/iwAEgff"
                    + "AF/68ABN/EMAlfgXAEz9eQAhCH3/EQZ9/1EDD/+cAEv/dPaeABX/qQCL/jwAigCO/6IBQf+0/o0AIwDB/7T/rv+d//j//wArAI8ADgAc/7X/1v/WACgAKQAl/87/vP/+/+0AMgAxAAP//f/MABgALgAdAAUACwAUACMAMQAuADz/wwCJ"
                    + "/4UAFgA6AAQAVP8TANQAe//c/zX/rQFL/84ADAAF/68ACgGrAK393AAgBe4ARvSjADYI///s+UMAEPwdACIHVgAc9gQAIQwq//n/EAAPADr/5gb/AB/30wADCnsACv2FABIBlf/dAJ3/9fxNABsE6P/6/XH/6gQfAAr/XwAV/4P/8AH9"
                    + "//T+xAASADoADgAdABUAUv/x/13/8v82//b/6AAA/8H/9ACBAAgA0f/xAQ//8QCB//cAigBE/skAFgBBAA/+aP/vARUABv9KARYBYwDKACH7QP/f930ALweg/yT/VP6L+w8Ah/lqADv04QBZEHABBvgr/rfwDgDg91H/ewNL/p30ngB1"
                    + "ArH/I/AXAZ4RfP6HCt8BDgcl/xsMLv/IC9QAjwZCAAH7+ADN/Az/w/0s/+r9JAD0+jsBGwCqAIj/VQCRAEr/yv///4MALAAM//ABPgAE/5H/3gCxAAz+Zv/6AX7/8f57ADkBVP+//psAAwHs/838lwBHAuMAFv3DAEcCcgAW/iX/5gFb"
                    + "/7H++P/Q/6D/xQHGABL+YQA4AhIAZP4uAAECM//S/if/9wEQ/97/FwAGAO7/7P+FABUAPwAF/9n//v/m/+n/9wAiABr/ygAKACr/0P/6/dz/ywCmAGkB5f+MA3MAWwG6//T9Kf/eAAsAeff+/5UAaACY/asANQFyAZQBUAC8/B8AEf4/"
                    + "/Q0Fu/yA+t7/fv3QAe8IGgHT+rUDNvif/IsCcvw3+iD8m/2z/jgCewBQ+lkDHvRZBPD8ePks/tP8Tfq1/dEEbv219BYDqQFaA0D8xv9V/xX/eAAX/8cE+v7iAJL+//36ALv+EwBzADD/8AE7//gAawAqALj/iQBgAEwAh//zAK8AGQBT"
                    + "AAkA1v/PAKIAGAA9AAYAHP/+//T/+wAaAAQACgAC//r//wABAAD/+//+AAP//wACAAL//wADAAD/+f/+AAb/9v/9AAr////5AAT////+AAEAAAAAAAEAAf//AAAAAgAA//4AAAABAAD//gAAAAD/////AAAAAAAAAAAAAAAAAAD//wAA"
                    + "//8AAAAB//oAG/+n/+AAKf+//90ASQBr/zUA0v+nAAYAlv93ADb/0/84/ywArf/1/x//RP+O/+j/XwD2AKcCKwNfAp0Bdv+B/gX9Wf+pAQgBkQF9/8L+8f91AA4AdABA/6f/hf/rAEIAQQAF/+P/9gAKAAD//gACAAP//wAIABYABAAe"
                    + "ABMAB////+IAB//7AAcADAAE/+z/+f/z//T/7P/kACT/3AAf//wAR//SACf/xwBO/84ACgAF/+gAUg==");
    /** MPEG-2 with joint stereo and checksums. */
    static final Mp3Sample MPEG2 = new Mp3Sample(24000, 2, "AHj/8lRQPfIABaxlUcw80JCC6CaEvC7ec+ghD53KEbL8fJ3NAzk1vLFwUniq1NAeHefg+BtGwzmxwiF92174y/o23L+u/+AAOSZxFrHI4iUa9BqWWIMEHV8Il1D14Sd3D0ZyD+KYa/H/Y4YihEgLCWyQk8XUGZjWcJ8Aqf/yd0CanSjD"
                    + "DBTcA17pTadqWmL2ZKh5BLnGIUiRvLIK+XSXLUtPJsb6qhCEK4CL4FZOkkWo+T5W1YG3Pg2ZVVWX1AUCgZAGoDVep0igMcJwZKAF/gckomDOLgDOAMUvQgYp+pRU1qwP+AAwKKfBn4DAzCvgUx4GaJuEV+Aw4yWPgm9AWT4rEboDjLn1"
                    + "tgf86cymEf5Lg2KBiE8pg807Wd8sAf84WS05fPQAYf/yR1BOBwSDpC86O6gZJYvIylFbUscGdMli/lkMONx+DYPyxCNWIber/+r7v8t550yRTVIBLirgfqEfWxLHYXwlsWLjEPxVTlIipC5Me+9/+oXzyor+iH1F8H+Kf+9zz0kAqP/y"
                    + "dXDBRQGQrZkmIsfzpYMAAtHFnNAqYrqSvie4BqtQd/n0QIp1J+5NMnNUFzfh//4V7Uwxar8lvk+x8sHg0gjPNEbj7xm2pf//////////////////////////////////////////////////////////////////////////////////"
                    + "////////////////////////////6O1e1QDnKc5yXMc5vQCp//J3cHC5AM41PUvmzRl+hpAl9QWfWiRQECLCJKPFRQeVh75Irk3mChFQkgSs/+Fz7/lhmd//1Pw//zrcCz6GlX/f/difr/r+BgI/Su////DAfzrAlFdle5xis3eAxBbf"
                    + "/8MvyDaGyw/+9Qkv/m/t/1//sWB/soNP1uIA+vsH/Hu/3bnRf+ixP+gAQYBajSiIOcFznOKxbi88sDnpX7V/6hXptiIhIhgKSgB4//JUcJgGBoZ8awFv6tgggkguxtHQuSaU1MF3+BoxFgZlKOAuGQEhoIo6B7yP62gwEHTgM/8DedzY"
                    + "AErgc4CoRWJ3///+Lgcaq1HoxD6ngXwhhJURlvT2Uy9lGa2SIXNWSt2gZu5ev0B1f8On8cSyFYItCvA840yyAYH/8sZgACoSDSglSGAmYhitofHZNp/sycfpf7/9IDfWnc7pfTXPv1r5/m2fKD/9/l81Xv/d/hNhjD/J25Nz3enVu1lr"
                    + "+73f+0WhWtuvTX83pjXNvM/9/t2tddeNdX/oMoI/Mte9Ca1nf7Nuc5/9vt8CUijo8oCGwCoCMrKEUhHz5qwMKF4KH5gsgOlgG6+f8xXr/+Y4ZVE+SfqhMyNpw733itFEvGZamU/geV5rgwcg4BQpaZZw5VA4PgZlkDxe+TWegcaxsNAz"
                    + "+LLA0RrgBmJQNoACwiWQGWpA1AxJPhEJZKgeQ1JSVIQIiD3BjjTsDDGG4DG//4GNBBa9nA3zhzjFCP/hVcGbwJcI9lgxnUl4MLO8DkadI6zgwlwMOoUUPqLW60MgWGfhT/yyE/4Ib5883sPX3/Owyr1gT/j+vtsikEK3QebAlzf0FS+W"
                    + "Ks6gR5rUlMuR8+/79mTc3/+n8A/yvRz/////////////////////////////////////////ADH/8iZwLBNcTCElLASh64GBwAL5i1a3AP//////ZiOTkzDFakykEkEKL4ga1f74PjDIADH/8iZQHJ0Ow1BlMZPMBRUDYAKyfZrJAVJf"
                    + "R/r9f79+f+VqV/GdBkPoozqogZm122M0APD/8pVAGoEA0x0syWDL9ISE8CrbE5ko4mIignIoYGgysdQMGxwO9J//4HIy//+MIDcqcbiojwNTZDd8IgjR8CQuqH4Ko/9shWelEWP///87//4xECIrxg92k/zIkYbtwrMwwYFLv6N3GVuF"
                    + "jLJ+g8F//fK1t8sVAYIrlWK/9+fP/wa1eov2a98P/////////////////////////////////////////////////////kQiUEAiRFjExOswIH8Pv8+535pHInEBRDGyZo72WexJolLJapiC6uBFXllQ/9CmVkeHC86LWLQ3gBZZ2Qwh"
                    + "CgQ=",
            "AAAAAAAAAAAAAAAAAAEAAAAC////9wAK//UARP+gAFr/hP/RAXf9hP9w/QL+yAEq/pv/vf8t/P4CCv5aAJcBRvyfALj+tAFRBML7sQcMA8kFOQCy/woAHQW//Mr9MADH/FIDA/xB/9wA8ACV+sD92/Zj//X8Kv9K//r7xQFw/AIARP8m"
                    + "AJcAMAGFBFsCgvyZ/t//xQBcAZAAIwGDAAj/bwAlAkj/1ALF//wBUQAaAzH/+v6v//UC1P/AAewAAwF2//j+1ABuATX/qgCCALwACv/m/+AAPgAb/zj/9P8m/9j/pgAkALEABADQ/7QA4AAG/8kAIf+uABD/vf/1AAT//P/5//0AFwAk"
                    + "//T/3QAX/+wAEv/Z/8sAff/9ACH/vf++AC7/0wAg/+//3wApACn/1//xADMAIv/W/8YAhv/9/4L/4ADQ/5P/mQDy/vQAoQBn/qcBZf9S/7EBFv7RAKj//P+qAGD//P9nAEv/7wJH/df89AVZ/lb+1QAPASgBvPlwBnH/8/03/qIALQdA"
                    + "+CYAYwL0Ahn6kgDSA9kAWPhWB476eAea9bgHGf8l/xb85wRf/uf+5//4AZP+xv/dAQoB//7r/ygAnQHQ/YgDsvxGAyX9vQDmAAAAcP8QAM0AIf8bAdr+ggDN/vsAoP/pAPH/nP+v/54BvwEm/+sAJP/y/40AVADGAbr/zQDNANMBUABq"
                    + "A4j/dgAGAZsBewB2AfoAYwBxAD/83f6GAHgAjv/gAE//Cf9N/2QACf/jAAH/+AAA//sAIAAY/+v//f/s/+0AGP/5//cAGv/8//sAC//5/94AAwCT//7/FwABARcAAf6l");
    /** MPEG-2.5 with one channel, checksums, and the lowest sample rate, which has special bands. */
    static final Mp3Sample MPEG25 = new Mp3Sample(8000, 1, "ANn/4jvAHb0AFzB+tIFM8gICCC5Cn9Ec6E8hIAZFCZKJYBpPKpkMEezgnFATD9dRs9DiBiUrF2vGswQW1TGrUgw9l+vEEwsJHoStSdpi2tpgvPmmqW9yj4DPACowURK4xSGiplLCR+568gWcbH5ZnSKCLJwygNeGCkwY3GQEIUIeypRU"
                    + "1qwXwr0+DMGPFfCRkjIzwbGjIZleBwuDpjR4bGsjCy2YoZQ7y491aUj7iReBXsKkkmiCGKbpL1MIvUfkJQnAZBHS8snQ9bYWnzyxLQ5Zil5V+C+FX/UjAJD/4ijA2u1tGsEihKGRKAqQUqAxaNQMnBZwieCVA3eEidhFXhEFQPKkEDTu"
                    + "EPwYvWLzwMZOYDZhKO3KMDUlhUB+wylgPLPsBkGPCjgYuN2BksDEuER1A1QXFwG/+wM2oGGLUfJU+TywiqCgEA38DkXeOWQwMMGHwM6XFXASJBicBSfGQaE5axTQQUyPYo5aA2wBIf/iS8BfIoPRrB5dB9WnH250kKj4MPPyOjP1lsmg"
                    + "iqF0BvATCLgcH9CIwDPDbD80fgZkUcAw6fYVjA16OBI6shS1JQiWAKrJc0lgthEEBArhEa4MSH4ZX1BeYGbUgf+kDACyYg0WAaJmET1awNAyBo2AYdpinhRkNmIPOkyDP5Kgb9BC8uoDGKgP/+VAj+7hVIGTkojBlfvlgtAcQSBkmIR/"
                    + "EKpwi3wZskoBl5DAwq2yU4UZKKEbHVg4+DbEgAH+QAwOfCBWS0DBQgkS3/+BTbfvkv1Vm8x2cdgAxACOU6LOQ4oTwPh8L/nu583lfuO9n99g/ngMoQxLgTZ3g/3/YidDkg94UFl86zcBZLtXijApmXbAmEWaR5g9mTNq4cwyD8oAkf/i"
                    + "K8AUrk6IGGLFcUrQBSn8j+eV0UlxVrzRI7+hDIeDykWvii5x7nIWTXQVA7FjXCzqRyKUDnlqxpdJ5tkPsPPFmTB7cHx49QVRsMqSpjI1EIDRRk1Mb/feXP3jRdfL/LB/3BZrHYoWQoDyqkNM1F4oig3bioItQhyloNoHKtWOk5JJ8iC+"
                    + "2RnTK9r4MsDgx8IASP/iGcDOdX8PMCZVWZkSCGxRJV0DmWjiyK0pbWKMETGJF0DqkoGIUl5zTS5CFuaJmmcUOChyI0KqCik6DRPEFkrKGaATPmrCuACQ/+IowPLGexm4Tp0P2foAjlDMwjB3OwDgMgglRWDjPTxGPD3gFGwwAdSxlnDl"
                    + "R7i/wIU5gC+TBy/XX1/r8PhzhzXvT/41nf6IgPF+KtS+gf3d/3pmrzfSsP//w4mBJ3AM2x9Dv98Obf/znaDvu/6TDj/n2/6C2eqLf565L2fzlbtBwHAn+nw+b46zvoX///XzAEn/4hvAbC+VLnwSUttNT+Tnp7Reuw4O5+Hj36Vp6kHE"
                    + "j2L8P0Hr9e6ocNWk1AwrLBVNZSw2YuKqulCom0D/SwRBlAHTI3CyA2vGASD/4knA9ZAVJzKqVFOURyPvFWN6TwRDokYWfkDBaEMJT87CoFx/xjB3In6wK/oN+EoM4M+JfkNiWw1/+DNgpCTH8cfeHf4C02DP/+MEOwRLYZNj8J7/KzcN"
                    + "iom8bHjgVC2G8QZsGcQv8BPw3+F75xT+bXZfr5/jd6Zy2r0/TUd23ufp91Nff59qt5oN3udq1Pbbc6CtuLntXAq2IAO3Sw1Q2sLvBNIoLgVep8WWVH4A5wdic04TK5JqIJwzovogEQfdBVpOPpHBSVaczFBDkqXJ94yR7Z4KArSLUMzQ"
                    + "0PP4GX564HkePu/VpgIOuob048pFkhJQEdFs4JqayxKmf5NdI5oeOuslXOHNNOYMc4IbizESxhJelT12pAZ+CEBzCWsAkf/iKsAV4DiNEHZtQdF4IEQw55PNzTNqo7PJx+6cI/Yc+DqnXVii0UtYXbnOLG5P+b+LWZz3EcRE6pyvPrDa"
                    + "ezcC7D2m/mszC5jTaaHZY1VZGPzeOlgFFCrp3LJhHEgEUkEER1z+2Re/I1LQ8ku4agLMGHlOFlyDQGscKOS8kLFx1Aux9DWpcNGvSK3KKveli7UAkP/iKcDiuTQXeHLsf0GX/Bdn41uICCqxUAPGsNKUx6damIRWhkqhB43jDonvtD5w"
                    + "xhoy1ANrsTSB0kz+qRel7HnREOBScXHKM050sQrd7uNH8FsNxJD1BRvJlSrNXUYSfFMJW9eoS4YPoCwAm25Epr9wdV+Wp54XMb+TF/kj8/B8W6aGqVD8JPmtWzbMFXEZ5w==",
            "AAAAAAAA//4ACf/3/9wAGf7gAQb8twB9AnH/8gGgAZ8AHP5W++n3nfsEAt317wgvBgv9LwryBckBIf4W+1L85QHjASkBMf3i/7j+mwBtAB//0v+w/28Aev7pA94Ty/xA+QX2tv2J+ij64P7qCfwLigdY/NT6qPUS/w4AvQSX/MYF/Pl0"
                    + "/EgCeP9k9zMJWP1uARIAv//e/dQDLf6P/nYAcgAl/9IALP/GACIAKf+zABYAKf+E/sD/zwDiAKcDdQN0A48CPwIU/4f9IPxk/Lv9Sf+GAAUA+QEQAhgBxAHcAOkAEv9v/17/4wAxAAMABAAH//H/7v/5//j/6AADAAD//f/3//H/7f/j"
                    + "/+H/+wAsAHoAqgCRAG0AIv/V/8v//QAGAA8AJv+3AHP/df9X/vkJrwhTGWDy1Q0v");

    public final int sampleRate;
    public final int channels;
    /** The size of every packet, and then its data. */
    private final String packets;
    /** Decoded with FFmpeg, 16 bits, big endian. */
    private final String reference;

    private Mp3Sample(int sampleRate, int channels, String packets, String reference) {
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.packets = packets;
        this.reference = reference;
    }

    public List<byte[]> packets() {
        ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode(this.packets));
        List<byte[]> packets = new ArrayList<>();
        while (data.hasRemaining()) {
            byte[] packet = new byte[data.getShort()];
            data.get(packet);
            packets.add(packet);
        }
        return packets;
    }

    short[] reference() {
        ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode(this.reference));
        short[] samples = new short[data.remaining() / 2];
        data.asShortBuffer().get(samples);
        return samples;
    }

}
