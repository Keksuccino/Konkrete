package de.keksuccino.persephone.media.video.vp9;

import org.jetbrains.annotations.ApiStatus;

/**
 * A tiny video that gets decoded in the background before the first real one starts, see {@link de.keksuccino.persephone.media.video.VideoDecoders#warmUp}. Java only compiles code that runs often, so
 * without that, the first video would start with a very slow decoder.<br><br>
 *
 * {@code VideoDecodersTest} has the MD5 of its pictures, which has to change together with the video.
 */
@ApiStatus.Internal
public final class Vp9WarmUpVideo {

    /**
     * An IVF file in Base64 with 12 pictures (352x208) of moving and rotating test patterns with noise, made with libvpx. Most of the tools that videos normally use appear in it, because all others
     * wouldn't get compiled.
     */
    public static final String FILE = "" +
            "REtJRgAAIABWUDkwYAHQAB4AAAABAAAADAAAAAAAAACnBwAAAAAAAAAAAACCSYNCABXwDPQUOCQcGRgAAlB/1du4t/a4oH2vjfp+KDen0nUXp8XhJS8BGMfaPIuo1AwBFsAAf7j8EXIOhhdqxAM3YVU2KxkkGyv8x1Y5" +
            "0WFm4nCAhqUT8fnNCw1lungnxiqFtYzSSM5B+FUgMilU+JdXkCt//vCGzMo9gv/Th9eDB8a7emH3DVyDO9lYzDWMdBupQDLjQ62YjUGO8N4fTGjsT156cmQT0QJAo22NY3/iEjAfUYFdafQkcbs+klV98mRTTj2Pll6S" +
            "5LVaKGVAuR8oDQU7ZvgvP1JgorzsPVAaDEuU1Rh88bcE4SHXi6me0drdVe7mzievOnUdNzjnjHIpVOXhQU8NB9+o0OXt5Ra9OTWhDmWi1FXJa0P3yTwbFIYZ6R9bOczTaivvjqsEc9So6l1FX4i7HOWc+BEP+j2lwYGJ" +
            "XA9fv74Wvsy6h2WBCzuPeazG6HbcotRdz93yWkF0cSsFKfgXZRXjnGGmLU653QP3xj0b770B5NvwfKn3lc7Zo3SgnN//g+cGTpjupQot7CutJpal3gqzb8cHj1XcXGyeJGOAIXHvndFDbVCeeucdL3Z3vAWriKDLj4LE" +
            "/Y5fwgXIiuifoMJTd85mgKBKVN8HuMy5iHSs1jQeCOnrO+jLjL30PNWdt6cYhVf4uZjWbGI7KgxG177ghZfdY8O3tXrrClbNObJ5tqjZrUBjSCamjSq065+rfm6QHwyTyiKafCWKJ2J8HY+eESa3uIZ9i9UW/YLz1oKw" +
            "nnF/PVoNO1CAEogUsfHEYuO4nWZXGR/J7tSqJboq3tcgBs8o39zvuf/9sB+v/4Liq+p37M0LRcWAhn3UU4fRmHcZ7Zg967/xdO6brxbVcEvogs9n/D5aNtj9U8iXDCHnd/PgjamSL7dCiEzB6RzoSdKwYF9H0vDhy5qu" +
            "J2Lgj2STut6Ku1RkE4QhBjCpmazGFm3GCTiNXns4+8ojkHRUvWtviZN5hAoAlxdSD3gUN1W8zi1SqnLqGNBhlqhzZIONRFbXJBNG7RtdmTqAhHpdkR0CbgOVn+HB+hv+mIXS/4ulDqHiaG8eRqZ6H+DaGOaoDz49RgiS" +
            "RF1XQKZ63LEn3wcKMrNADV6g3j+gcb8yLuOLusfU3pI4OotoX/hLSXsqlU1Y0ds3erPD5MQdbpbVvTRVN76mJQ9skgB0tqecABPxdDuKF6V8OL3h+rAOD2qVUZrrcyJCayZe6yzny39tx0vMkc+Z2eCi7oxDdsRIAEr6" +
            "IYHFcRgxam+tnXR11/5n2IjgSV/vznHAIq6fSpMbSKdt8PYEqzpXFZyX2s9gk5fWpQBEt5pABKE2peCFoZjP+7kByC8aSEUvXDTdD5RISmpwHquSV0I5jphuDhI7FCDQk1SN26NGP43IA/s0vYzgrpGxy1k5pCnEe0va" +
            "8JwiC8DTtlHNcOyPTBpTlueEUlXi8nJKLiev75MP2MlHga/MHgSxgk0g0OgnDFdYAS5BuGcRNpIK5ELJTaPVJep9gFLbsgxvj+CeFAZR3ltAYuy2805PZbJwYdQVRSliTOBR2agL3lHNOU0L2rqH0s6h6xP/rak41ht8" +
            "sxkJruzyeYwOpFo6stb9eIp1g5iKoa3B3V/gA6w5Qc3LucXmrDS87Km2e1siU/bauJFh7ydGdheObbc91Sp4zdNSFfVb55wV8C43uoGn++8cy4mA6RDOeThd41wudC1ThZsDQOwVss3WQmhkRK5r3KVXUNN7XOU2dxUI" +
            "FcliEWNsXDtb5uDvw1cFABg9a7xsCXmAEG4j8c06ee9Ol7q6oPKVRMKHsLcBNoFt1cB9Z7Y5sia3TeiEdv0fn+n8sRYfzyi+0bp3WEPB7OSdpr7iGQioY5dplaI4BePZkEO0CVzYOyQsTSffGjRWre0TIyUZcJnyij9k" +
            "F5upvVO0KOEK9JYc76U3F7a8n+HW6BwRUWfo1dos+AZDqHUMs8yychJXb4C65QmQ0FxDK8LhnFDgtzSkLBRYf6Dex/pWj2cnXU30esVnZ2QqW6kq5GY/wsiWGViEaH8ZpTpBlXvpQ3ZfifOh9VD/g1TaV3V/FfVPCSJT" +
            "nNl2CmZPppFuZCV06BKmdIQY5+Za4tNK+q7zVf5QGD8XA4rz8nafZ1OSx+i/NmMg8SJjYdez3NgB020CNnN5LH5vJZk01d3NoUlvDlHzSJoRl541Apo3K/fGPSa+T75rIKWcWXb6NmV+mMPrvlfr0iqRo6lk8TzeG2aj" +
            "qANJkYRF0GrmXzXy7r5Hapo8D4wLG17Wxr2KRw+3RQduj5EHqq4cSd3AaCKM2dDpQ5tpKhK4vJk9TNwZnoHa7NiyZfo8XxB/iQi7Y+ruJ/sPIm/HPrpmeXED8R40oIdfyFq6n7eqYKRp6Yv73DGu+YrLkmb0PD1P5gbl" +
            "djqBW57OKmon3vzhzejbwHxBwwBCiuwBe8JnAQ58GY6CSCWS4Mh4+6nY8hpIoilJGtHskYHD6thmWN5wi02m3TBtJ/PampQvBKz1j07aO311U0KbFY9/TblZtfBRp4hbHd7v8HEGZhudS0ZKCP+QVRDK/bv8cRvMnFPY" +
            "fuxyalG4XN2kQcEf2svhsXkzEww13pKxdMiCpUTgizilukDECgAAAQAAAAAAAACEAIBJcuinQACAf43jOK/B/H6NdUaBjIwv8b8vx6WhWlDnYfS2N23unuNAXekALWL11MWiFx3h4gfyfRlnJ+x+qZS44J8F6L9MAH88" +
            "OfXodpIUfl3LSfkB9SyrVzwHLvssvN6WGpUeKOUuV6VaIizhbNXOUWn6DWGZyy0DpECqeOKnluPZxEA22Ny4yvhShe4VkthNCq37MsrXZOsiR6N+kQb3kwFAjxkIiPxdFBuZ8Dae0znOB5+pbYdqlGCssj9LSbenNCGX" +
            "YQjFlnYdSjIxw9P4xBmpuKES+cgUTuF0dyPs/aXlV3bz2DS6UQJW/3n9ofSlmpSXvkokh9fU/qQb3Yk59q7deuNaK1ELvN3GW7bLzlfGV1CGnTBRslrTc2LV4Mr1LamUNxPR/mef1gpVuFvquSO/4ufGjyxf8CmuM1xP" +
            "/d1c4kAi4f65hm8qQXCOER82pk14k2U7Yu6Qn9iQteCslXley9zE2RMM7oRgJYnnGa0Lnw8Axc8SguHMCqnuii4+u9ccB7pNcHXWrB04u5Cx7jT4fqGegrWh0YhanQMPReA9DlS69n16KvkhPiP2cOU9GICzyjkFXvtK" +
            "/Wm/EnJurBx2h9U42wgI065+ec/Y+GdDF1o0jOm1AZ0TGdX8i5WAdvRdz17eQGd+nMHSvrhO2j13kx6+05LYNfMwKsXzsllioCLM1wFJ02c4zRLjQyrdtFmmnbdUSPOSI6NtemgSHc/GovzE4pRDEzEDkGipmWl6WPxX" +
            "V3YiYNZDb9/NizU72SjC6pl/uFT18H3jjKG7tn6vSO8IODdT355OIlg2Bpl9U+H3Q2iPbgHHjVNgZN0INeGTyoQca7049t1APrx3XQpnqOE62ZUxa9ylbHr4W1yqswq8u3MPQdNvePSoYSJRD/M66qpm6KV6fN+vBqnO" +
            "uNZOTudjSFBk3vV08YWwN16snr8mbthTCCQ+3LqbqOxNLeWk/g+db9IQiCTrFO5Wkz7MyeNZll6fhBezrRAiVgj9WjGuVw4uhDTwUS8sQsylJBTwOGBHOqjayRPEC8PpZP364AGXO181ZIxS0Fs6JaSfMRLARyG28Gm+" +
            "VWfH6JGmKKrZt3PlPvAzwVpoY57DQnS2AXSX/5T0EUNBuoUhOLfo/wGcioOtcBpVfD0a4jpaYiDUX2hZ5IlKzSbs7u74OMSXQgQEkkeryAGxkBExdQtxAk4nNydOPRVo4urPbT8VKR8araHPwjKq3db4NuckF064z7OT" +
            "UQjEaZNid1h/SgLvEBz+5tQJC/zkqubwyKQtHEPBJ9Dus4KtqRdOY5ICaVKgJ/ueggDokk4i3QFwHGjKXP0uwtujBKb8lYLkQxeFLCFCFHMHlBRxWVcaD7KCXEabKir2nkGRLYuuc2uBf30t+t2jM7FeXo0jzCl1I2lp" +
            "pB9qAtxbablmZMK6ATA6nyKDBJaMOtndEqaIz4cUUm7xKjAiE/as6Af9B4kNi1ZKZ8OJAXhHpr6kCF5La6lD8zUlHSX2+AUEQEAbOrXX31ZQ/rTbVfDzwwb1o8lFaVeK5iPulRdKT0T/1BQanzTj56orSMBN+wx20HUT" +
            "id2yt5hAmZY22yxDIRWHmudC534PyUfsEm4ivvULSm/aaKrmw0LjgfhMpZRkEBxUYmPLSAZyJHHqziN1FrcSUAIkNiEnW4HiobYSFMn3Kpg8/EW9ZoMNdS7tTbutF85n/oB0OCbAIKhwT9P6ou1ExzZNeS1hqzVdp1cn" +
            "9W7o4/bpu7ktNJJ1WnJNsssWqxZzfn1JEDMf4h5q3Q7g7qXyBmi/cbN/BTjzOFV5Anl1Zr0L7J7QQzPNluTFkug1CIsHxaC+B+4qaQq2VzhB+9e5AsKFRWUVsDqUhixu+FHsa5q0YocyihAfA7Dklz1ZpQWnJEoilld6" +
            "sq046B043rpXoQ0Gw4qQMN/qUImXtYU8hcp0YOGPcp23JEBWXwEzlBmqZ1u/lHx0zF1PDcm0RnMtgJk6plKQPphg/MKtCt8WIQrh2CpFzCxwNdOfP6K8lDNvagL7gLdncC9xvjvt6hLf/8M3SZ1kat9O7oNwyHVsDzyY" +
            "GRfbulJN+cEB48S/8T+IQ8sxTa0r4rmjHO0p471t3r6fcZzlldSiqMkBGoHskwm/DN9NQuScRkru2zzeGe16YAZEbTrctJf7ilz00uMPfk09jIdgSsUVLGhVd3aNj3ySeeoJ5+F0Dm5EZljhQv8M/sydRTMBPzNivXlq" +
            "g9GigQN31i5L6TOQ0cyDi7ze+AhmEV6cUhuhsiP6kIArQQgJkdjIk2b3luWV1WriV0qepV2fuuMxaVX3fxxYcpYwixzI5lX1PFoHOLjx4ZVvpe8oprY2xK1aj8D+WPXVJhXsT+CPH1kTVWFcFwtOiV4kzyIRyO4y+yIK" +
            "FDGOmQQogyGzu2AGx4RFpAksGlAMGca+dc7USVUCRyjzdqS6srfcZxy+psL9ZSF3AUFl20AHpVwJKYbLEDA7Pmn8hyESAX0y99BSSmayTDjL8PAxghlk1mKwPFWVZXe/WccIogLPTu5DFJGk1pm7Jj7YsSvqo+PF6FNw" +
            "Z4DW7rrKlNzz1woHSif/kdAljhCdeiwYJgH9HInra2UJbcOUf47JAPUfgO6rEfQBzcwEoHyBjFW1qMqahUHnFMCRrqfw+yO2iywYYUT95/x+sKobaHxyW4omYptYUQnwrk3mMQybfQDEN1F98+ADhO31m1+5o4ogtxUS" +
            "xDb6gDcTmFJJdczp35S2QbS2OXac9lssgWVJ4gYHRODY251hqxtKeAqjOal2u6jVZxpPs6538PKmThv7yNQpeEgZFSAEc2BYzYxoQPZPgc2NCq/rhtCdBe/t5Uqn31MiEjrQA8jANSaHRkOaXGkxgcMBsGn0HS5rHoy/" +
            "tyKz2cToyoiDTKODHMK5Qs2Zkj5hD8kTS8NAyAFrd3rxK1KN4fDthxH0X9RhOZ/7k2In8oMaVJVBMCwUI0RQlknaofzI5Hyz6Huzh8C+nM7AtIIl9ZrC/iqfTLDKyoNAdlC9Ci3eiqagd8AjOtABMSoQ7xjwbdmaXDTq" +
            "wa7erGRM88xcWcU3bfG+JwrbOdaTKr7KpK+f2a4waem61YPdZTQcU4Q4xxuc9Jj0FT2M/pga9T7KUZ45vAplR78q1bS4q7iOnIqQEH9Amow5gGWs6Ejy7j12Ac1QDuMDFCBfy2IoEuHt7MxjZdf/Kil7lCoLpl/ouoG+" +
            "+VoH9+FOp+i99M+yZpW3ufMDkNlW0WpOMztifIUZIubILjm/5Uwhqc2j9Dlt3HLcpc+Q3Rg0ao8PPSrWzgCGAECWYzFwAAAscMlfmbwAta4bIAB/1Fs4wY75xlrjSDJqfFXbInwvoB6DwGXg+Owh514m8+6Kuw1n293p" +
            "KkoKEj3SAEWX1Agw9mgeLCZ702oT3I9JHfAjM+jVO6rESN0SJ9TzuvYgUfivJFzWQCtFjurqnaKCsOaB0wteQPBNj0affb6oLEHeYWERn1Tnu3B8iYU2GQDq6rYiVVGxnW8++2lRs7NUJI98qGfA9+KIPoYIeEhgl9CE" +
            "Viu4B8qmrBqyq9aqcaUvnjxE62BrwF6KEawTYwUXNX7FxzDP4v6zQA9BHFH+GctOEVURcD28L5cg082qPldM3HSyYkXGN9AaZgNk54pI5yyBExAwaKb7wfCuAMmrCRMByRQBAAACAAAAAAAAAIYAQJZjkXAAABRg+UAA" +
            "AH+LV6g+l0sh0wuXtgYAWqzlCmzvKwRNb3E6x9Hu9bl8MAmjiaKIvjE/0V2wza9X8woeJ8abA5cPW1CPD3ojk+TiwVmCrb4KgjDNF5SuHCIBmbyMXBy1zzFuvtaUaCFASKjItHlFecnMAfcwA6Eg1dk7R3QQ29QjAKnX" +
            "+w+JGnstItTi2czHvY59hlgtVnv0h5J4B8sfO4XZwbXMu9PYBIwFy7enTxk3drUQJGMrMCIbVSypliXxf8/YjIAOxGimwctQiK79N7tjg6s83e1Jqb5CHV4F1JWZeLL1ZHlbYZxe1s2uuPNEYaWxwlLk4IBAhE2cV3h9" +
            "HmiDeOwbGW1POjMh8dl4ACkBAAADAAAAAAAAAIYAQJZjYXAAAAxwAAB+fvXNxfVx/monpBR3cSH7DCPSShjlDGWYm0fLYHIDIF5wOB3NBbdu6QM8vNkKU2ncHfco6rw3VAE23AfH5EXLDQzguw5HrvLwd2ugminvgdgY" +
            "Fhz8BgGhT2Wio1O+Rg/ciy4a108maTq4jSay0wVNru03NYI86Q/dYFYKKUmaRKLSrwFN+E7SaoMe9/RiZOQFfq978kzg72M5VvEv38daMA2Ab9WcoVEOuUzd6WFPkddc3Y4ZR9E28r4zVm+C5yT18pKJTsJrZzc5+Z3x" +
            "MfakeDB5EE3uoIlRNwTnlAGDBNxwD6sMR7xA61A8zWz2SMEsHziEsoxcKzvPkdz0cCGdqBvgL8GJlcAyboQ9iTdwKLy38kMbAPpN3GnAABEBAAAEAAAAAAAAAIYAQJZikXAAAAxgAAB+uu6SZlabWzNOaD2Suk78oTSx" +
            "doK8gn9m0mTmn5d3r20LjV/vczWoNJ6SuJqvR5sHFAJUCUs0uYzuAh5TU+np9roEtUqCC33BEM+7c5rGORb4StrTBDT7b0kH3ot2HvG3alBCkxuvFC40MIgyBukOyFQTyT20zJCGxT8qotxDo32ESDyfnzTdrtuZ9SDp" +
            "0VCwEs1taj3gNBepjC9QcF+fAY6/Sew9vOyCIzzhqrdZhok6cFc0zY8GITAA7ApKIr1rYI2EpArmPWuIh6hrMX1OClk8mVie/BB3G8Blp1P/JNehDcSM8YcT9DBmbReJ7xzcd8PUd7yRGvw0yB1TZhNPJR4AALUAAAAF" +
            "AAAAAAAAAIYAQJZigXAAAAxwUEB6WR2/zztMU8QMKGj7YS7sflMYEvCmTfkXQytBTmvPpqXPjnNCPfogBoQ/j9AzbafdfRrXndmJwIXfCCexHKWx+QDLbc6/1C0e0FJayyPsClvFcw627N52FxlDqkNmOKLzKvYIYk3s" +
            "BNv5p00SnXVgeJeEOfIrRqtp2h/lUsyivp+GTuoHntMcB+5Cbh++nGSsn5MgeiOQmPxiOeZwTvDqoTKE4vX68AAXAAAABgAAAAAAAACGAQCSGABcAAAGJrHdeAAATfFFnK2vfMEHAAAHAAAAAAAAAIQAQIVy8KmAAEBw" +
            "kHQAivwD3WQv/zU3gfn6ZsCg9a1gvQUoL0F6C9AAAH6n49qJbcl5e+cOCkh4pgTPvlh1oLTgYD2IEcZCu6Ik4IWQNkgcmQwmFMZf3Bv28To+I3blfACfDa9eu86/xF/akDjIvdkimeweaT5NKnwTy4hm750SD4Kqbx1J" +
            "qgMzMG1zHIG0cvK7DmIxyboucVPoUaJyvxPYH1Mx1499kOqACfAjqyOsnsrxhjXCLT9Pfyk/3B1qs9RAHo9emV1LGEvKy/v2LrkyBnywkEeImMfj0mxNDZ++JrB74+QHJvds9MKDTv7DmIcA6r82gNqMtoxFTjz8FHeX" +
            "Mc4lw79iO4l3af8w2R6NJ34CpPDaUCiKr9xv78veHHp0g3gdx4E7beS/BxsjLFbevVoegp010x9i7z8IOQ+NNlSsRxFADsRcf5fWY1893+nGG4GM7UgMejTLJQ+ZVqk58S13iMRP8lFALk7iYJ3YjnuflS54qBhhpt1B" +
            "y8EaBuD9og+6qdoni3QRg2NVoWIil9v5KgAqRdukh1cK+icUhrVtF/RF30iKc2qEboNX+++3UeXyxioOoQ3DTKzjuKim6GF4wNviLGxtqSrbAuW9V9sIyeGhc+tvFUJ1fNBkG2OJ92gxmJLf+M8MMCDfwhD4d2+Um2DL" +
            "hPTZ9rhz4G3FxjcUpBZbABX4Tq810gvrahPsAf8hyc6W6ClYRQZOJz82LwG/rYGpSo9usOFca4J5AliRBgHXbmWHCUnQ+kuuuTdG8/VfRL9CtvipAW9TbXPqHMm7iW0xQDZkla4a6LFJ7VYb9Kl7brPfqKPo3q8qZ/6x" +
            "998L1nqp8/IaLirGrquynszQZRJUfk82BsMtT55l0w9FmV1fyAeteQsSzSLwW54MLGwYO10/nW6w/PJ4Q4vaC17O+wlhAxW+xNoqykRDIPueQtpYPgYND4xzbeym0aQ96NIiA/waX0eS2G7Ms4kdIsK2Z21+g09XdAj6" +
            "XyAPbwS58Khem3DOMfcBNYWa+pkoSeZujX7H0Hz0i6U7aiv7cFxwI2b6WaeqDalmBUTVgM2PeuOcsk44oC5J0U29T74g08PMSqdtod2eKNkmmXdpYj1i+kslYtAtucafCtpsBamWgYjJMwk6xO1cOa/mLxusyMo/q0bD" +
            "t8iDZAQVbwZ6Qm8InEH0w0KMQBPW9ZeJRxtmrWBuQHKDzmjDCW9+0TSzpyhu1AanVTnamO9vfc/eEDEJ5SlourEvXa2GVspK8jHw2YxmmLD4Kbc3K1vcCBGEwU4X5N7ocdXuG6VhuRXxUUNVSuRSFXSxNbmwdC+YE4Y/" +
            "hJRuQOZr9Q1OFyj51MQ5iFCm3krGhVH0FRKOvueATAUGPMd8pqJEZ/jxZLgXfpXxPCpAAitgC+oMN74MaCxo9HFkh0uKhp3MtQmh3QgRG/dNzZCcLaJ63RYjfL0hxU+x9sTeg96wHXiQFarwGyp6VMewMxWCPE5J+vTS" +
            "fdS8njJrGbistC+8AfrQC7z8fwylcRTyQeSAd4B1U9re8X5UZ6fcDwduXqlJjH71Yy6ov9fqqVvcEs7VVvzwLGUSIFbwcQEyCtkt9c45Z2zd/HIxaD/566vpfPB5h1WHPjJ13ItDzpCO5qriKyDPNDIygBuYPmY0qzsl" +
            "Lw+4H9oPpk2xt4EuKQIAyX1poNSQg3+t2OZx/E6DuVqMLES5AxJHBJmKGe7H3TA/HC3e8hSxPOQbxTRTVkM+wRv/BBi7DoiUpR9U6OHtKCBaEXVO2YXn07g/FnRdg27LCnyg0I6P4Y3ycnnXPyVUzNERyX7JYLVLRzZ1" +
            "MQuW0InOSr+x8ezH/T+lraVsQU0xxBv9/ZnFOWMBtXH9QX3Agkn8EFMWUWqydrNiRBYr/YQsRnrATV6n04zwBt12TDJMSrW2I7XQC8Fr0ZecVzpl2ClZsoiE1PoOS+Ym0/PHKnFTZkl9YpdO72E3GCDn0ACFbJjQi21x" +
            "ulIx12WZptaVCVOyDGLECDjrf5b34iN4qL/1WYM6iFmQRP3ruyzeJlDm4300EREKjfUo++CCiyMgJHrA2REF0H/n6JgOif/7Lxf3e5Smh9VCuFeO8Z0MztthPxiIv3b9ezZcZ9neOVhw4EdR7H20clcEcJWQmGOtCX0Z" +
            "nqcXq3Vx1J+or3csxJqmC3O3wd7UzmoOU2DgohhOlo/rOAQ80y9mZZEJhbrMt2UuVgSPFeNq/aOSH8TlnYBrk9m4+BHt3urBjsxzaiX/od/A2TYF0rrCgPuZJf+C6zdzoSQkAUjNHOszC9bsUGeZinMURYVI8FBeip2L" +
            "xpDpL7HNAIYAQQ5jIXAAABRggNAAAH5/yYgRsDx7hmLAW6vrKI2aqB7lQ9Gg2YXJ7GYMVgskBb5/v7MrB/NdT+UXqFsHdTvIY4tZWrvPFtIGG4vyF/+6Ksd7xGlqd7CwWkzolXG17pLOvMHS4UVzPieG3PhySR2xznIF" +
            "wfpDs3iF1UdcuDko9SKtGNA1084DEDHiYn6YqD1vz6d5Pw6ylkef2TkJsGmsBteoCwnSfrCCp4810+Sr4IpjFjjX/sY46B2tSGzrYzHsBKLpsdePu0Rn1YaGFXOagKHNAU4fD3SEjbfT1Joo/xyJl6QVOWDyfwhs7Ahg" +
            "ycwG7wDJ/gAAAAgAAAAAAAAAhgBBDmOBcAAAFHBmpwAAfDnjDm/mLxrixEoPDHxSgQEeucB6sTLXerTlTiSf2bHgUoq6YtYsO5VwmrKuyFfuQ1iOfUwdWGXdkPWwqjanvW8JqYcY0HPoW6SOIhM4EJjS6kysrSNxtL8n" +
            "Lhs18A2PSDhKyocewF7SMtkMOKfI/7pJy1+J8zx6pVzNhOF/F/lgOvgof6IipgH4zJfRhjUJz4K7N8++79WzqioTWbhocjM7DFVPpa2jmePtXUlW0/4gZQ8WcTvGZAAG3aEde7oFhw15OnPd8xfxskT3FrgLAx/hYuXY" +
            "Y28BTdkx5xdb19Tk5eN9PdHPUB9x52vw3ojjAAAACQAAAAAAAACGAEEOYkFwAAAMYGMAebOWgMcw2ZR7MpcC9o2DRLE5G90DfqNOPOB7J01acUVKJzpHFd4NqXuqk5lAcRQ/DUteG97Yy5/Y8qgAiST4wHbtoPkReSgz" +
            "T7jtZPfodT/qduWF0T2Hb3MENt0GVNUQxvCulUlAP6ZZg0Rcuc2Tk7WNogvSHNCIUv3WeSGN5pdERC/ALrmpvxKbmQm88LkhcOCWgPY4FKFiA+T1OIF1LiCpIPgh+nW2iL3pAHifPSogyn4+61fPMTSLK+cHT6hczgsQ" +
            "ijwgNmBH0V4hkBxbLVLtdxuQgJgAAAAKAAAAAAAAAIYAQQ4YmFwAAAMjqABwRW0QYoA2thfzWzKxSzpoV3TsXd6G9EGvpoQ1dDv0AZ3AS1oXVVzd8JbQrqDOD8YMgl45i2gKh1OWg9V+KP89iU3CCIOQ9NtonmTszIzx" +
            "8UZIpoNcIL0UYmd3hwJn73IaHdIP4Qk1JWuA/6OYg5XTao63rQkOgjh717D8Yv58PMxCKtkekfr+7fQAFgAAAAsAAAAAAAAAhgCBChgAXAAABCaxgABDS5TWSr+H7A==";

    private Vp9WarmUpVideo() {
    }

}
