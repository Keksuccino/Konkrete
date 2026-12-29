package de.keksuccino.persephone.media.video.opus;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 0.7 seconds of a synthetic voice with some tones, encoded with libopus. The settings change every few packets, so the stream has all modes, bandwidths and frame sizes, mono and stereo packets, and switches
 * between them with redundant frames.
 */
final class OpusSample {

    static final int CHANNELS = 2;
    static final int SAMPLES = 35280;
    /** {@link #reference()} only has every 41st value of the interleaved samples. */
    static final int REFERENCE_STEP = 41;

    /** Before every packet, 4 bytes have the final range of the encoder, and 2 bytes have the size of the packet. */
    private static final String PACKETS = "AI5ruAAWCISeKuy08KGwiuWbMlXsH4pm95nmgA2cRPkAFQi5UIKterTAG3e62KMPKp0LQ5NG2AEJysgAOxTa/R22qfnXGCsgF+eo5vy7u5MCw7J5VtM5syXVK3FYsolliBvByYDWHrnaofabSJQHexhdbu8rhyYL"
            + "BOgBpgAqDKvxNOcP3mM3HNMPQzaJ/qZIfg6KyrlL5aSJaihBs1DXSCP17ao+vcSzGf7s8QA1DPvxSfEBE8LK1mVmQYqIOC/R/TjeYPAMTifV/2fvZ5u2OCUXfLXGrZdspq0IyPbLxSb9+DADC8oAAEdsq+5HBKbr"
            + "zpw02re3Isv2wo+4AhLxLrkLmxNB9ZH8ZCFRL0RLszKiw17EDkZFnxieIhnDmA6ypqEzifPfAslTjwzHIEiTWwDd/HEAPGyr71tpDOHBdBEkugjZpyoBrHKJQv2yMwVHaD2E/SibN/K9lCg16v5zR00n7Vd0h62X"
            + "iawtWQCJ7IiR8gUiUgAAJnSoAWKBJHG88eoq621PUYFCmUiIU68zbdRV9ACQAGTdMtAA05sMApJpAAAocKYN0K9AikREAkTCMFJKBetd4S0YGW/zHr2tiqqe47/6l2bz0gIaaDX2qgAAKHik3aQw2PDrtcE1+tY3"
            + "c68VCSz6l/iCteMr7mVQKZlBA2oL3o36IeoHFCxKABhAot35VOb3F3Wn/1COlTUz2vFju1UmJ6h70u4AABBAoj0Y2JWi+H8epXstyNZEB+d1KgCqfKoGQmQNhSwNu+p4oGNDVcGM5V52jwLsxOXWhM+/O/atynKO"
            + "yYMgK3YXS2tpF32mx+ODUB7BnTQZ3ZXNO4LDZ9o7xlyxn8VQipJ0pVeT6OqWQtKNbvTrhApwj4BT/xVlz15JlbpAyboH8syjlXWWKUVV5YKV+uR9/zsw+H8kG04yJzjsv6ayiO2MJ3Jck0UOhmPzNkBIqKlgFnNs"
            + "vPmc8zYM5rsFr8P8Ce4Ag4GsAH78Aw4wWMRTB1UAaENyRGQnsNRx0GKgl1Cx01Bhx1+Yt/5c3E0oYl8Qt+VX60oiW+zOHFoyvQgbVH3dw6uP6L5CqVKJN4W8ZLimPH2gZL8g+nV/LSlrPmVrrKoq4yYyJlOI344B"
            + "NIOZFbKNUOYbvpuW6uy6Gkv9/cUPq/ouhNpwIfuqAEAogvowqa0crPHbXS1ZBBR2v4w9FA7cJ+TZ+jIBEGu2Io1yNIKATl2E2iQAK99F+zLRFK/7ijzDt0UxDpVxcB7TKzh/egAfKKUxZ15zTKeJNzqBtqhzkoFq"
            + "rKNEuAFiPj3KzfxzIAdIFdAAGiSpqwfMuTvHPNNNEp/jF/aHuGmWy43k8XvAAezvHgAVJKmkydWIVbXk4nUf6dYjyoPl32wgAkfWoQBcPOiAGgIIOxNykl7QTrfwFw1ZJz8xWEQSoj1M/ck1pyzqYiLE49Egujvi"
            + "BNYpIm3QvwKihVgWq3BGQiEpafrNMiYrxBAypILjKVaV/gQ/u4ZpOpfnNiXEesmBihw8RsIAAFRghJpXvLWW/cz26DYtClygpJlQzN1c2mAHKdsFZjeTNlv2aq0f/UMD+8Ffxgm24afCaQCGkX98g4acwUXKSH1O"
            + "T3hODlk2cFaBJcl/geLhauXP+oQuNrAAACzQAk9wKWKGDVovux0TluTDB488c3p9RoZz25aQVW/2/Y+3u1nNVMAWPBRFOxVfVPQAjFjg8kL3EeCPpBfuj93QwOHAQmWPfKhU0U97BDAULuVnAbrcDhmcjjTX9dWk"
            + "aR9ZZ0bZPjJ2XR9Tbbi0GVfOxq8xLCKco/MU6PBs9ALDFjdEd2qc25fan08GaUEMJDh0kptQ2oiE1RhpUQl9LJ/ls4WB8EkaXKlXhiZqnKyvnsm/LldDQizNFCkZYT3MHqyLsgA9QKNqd5IsLyLk5Dknl27oM3Fu"
            + "4kXBK36YL9UC7PWAf1lVHWUkCNJpJtX+Up+9rpQl51oQD0by5mYkXw6CWwMW0wAAKbAREPhqkkQQoZWnv+F3xaMuRRKwsQynLEBsIwLosjWi9169kByuE7O9DUMNAAASqB5M3OxMWMtK+sYEWWBktveOD5x6AAAW"
            + "qHsIRWEW6SKtZtioqPO4sZcvRyomjAcb5gAAD4R0WjsBRVijy8ICPyagLAQIokAAEIRAObJTxt8OVWVtHalDAwwD0fMQAA+EeCZ46MDrA5Bkc7PYMzNew6UAAHhkrAaSC/vZFIIT6uPEPk+0jZleMavYHGSvo8Of"
            + "Wv9cU2Zl4lQ6IHVXOw7ZWh/HAREF6HSUFgTvZf4OobDEGEHAr0N8BWXWABFsqINDU0H1oq/MWCXSIRJbQC/UFrtru7HjDeUdMt0FtS4BH9oPSJsW7fFK1e//hnUGK18AADZkrAkcQQThsP+FW6dDFR+kOuelMqnF"
            + "rGGO4TqD+xKrm7UkXk9Ud0DKCFXNWl+8eh2o+4Yy7VMESmgAAGB0qABoMluvtcLRI5/LeEB+vRN7mBo5P0tWkSlYRmk8AcJICZrLGv6gZ3AahebfiI4nGLLYWWIHTIesgmT59yI+KZgz3XI+mDAqFvoARzjGcY0C"
            + "+gX2iWwq6qwHxCapOGQBIMgAAFTwFlRqyaCg66gdMcdc4M/l29CMv3WJcmiZd0QaBiZ3xIflTBg6NabVkr56v2wNdVePWVvIkRjRTDdTbsxt0JVfuL9BL9HLBxEYCFJMDYsun6fOcUIBv/yAAAPgLOABB9fQAAbg"
            + "JdGQeJcUMjIAABDgVN2otJelqpLsRFjryKgKCIM4xwCMfK1DnxFchurgQxHvS6KK91wEPOj/Oa2DBvZmztuTt3fMF1/etTmTXuJa6QMHD3IFStk9bg+y78sSB5YMHqXeUNNsH6/AeWTsbe+io5Y7jE2vV9hgIIa7"
            + "2fKik7Pp3futZTRmR2t+efPs/ZfmisSH3NIC3mxuJP52JQmpxuTXI5Aw+E8oN0T3QnVqN3AAuapWAFN8rURrCu0lkOj9aqPQ+9/9P7tWg7SGkhCtVTjU5ghMhTc7tmTDbmu0Dz7iAfd7PZjsNmk1dplLe95IdmHz"
            + "jkfLXn2hCarqsHlIjVwUmVMhGmHjgAWg0ZEAFkSoAHUHgKBICCxyUS/DDpmoayaBisAA6dAQABNApNsh16itz9MwHS3hHse1ffxjIyqnAABacKAx91CS9qKoeG5lCN+eD6alr+BEQnIDahUhWk0p73z+nYIC44fA"
            + "/+x1Wjdul+yOCbm5y7e1dUMYfiREfZtZ9y1XAi9QaT3mTvenIx/Rx5s/2nbHb0+6/nNFAxUWAAAv8DoHi0TcJaO2sqCRiAT+2bkdpckOeSeDjgNjcSsJdo+xlg8CsDJZjQNI/HHPBWYAqCEAADDsaMsqOhos2a7J"
            + "5XI1dAnqIiOmybHD7Va6FRWzw4entQx2S+ZdjNHdVtSthTOxPlIe2CIAACvsJT+3pjXySYRGrvTntsuH26/SzQDwVh0xSACf7lvflj9i2E1fu7dylyetAWntAAAkmNV4Ymq3Vg42HvxLcTuP3AfMi5UWeXIUKZh2"
            + "pe4IUvp6gx07DDVsIgBBSIQTrm7JPczsJ9COmWao9CUxnVMyczBD7YQ2SAZHnHLQn3KDWVAe/awLqIDzLhcQtXZSOkNfDx0HiUrCYUBqKmcLasNgACVIrNR7in/CAxknJdaQXONeVZmZoplCDkNutl7S6l8bmmaC"
            + "qddYAhaBxwBVTKxzl+bq8MbTCoasZjOqW0n6FFCJBtb32pn6/D9fJGuAJz47kZUQT6oiD/4ZSS/Mxn9WmqHqjWuXi5JaysbQVoa/BeYu1SSVm6+kxD269aQlTCO8yQEHmwAAefjVVCYhhIkZre0bexxoLXOW5oeu"
            + "eNF0iX//7SQzmn/6mu6Llr4uv+ZHgSDOIuQrIavi5GaB1kL67ZBf/BvJ3k3cbgAAAAAAAAAAAAAAAAAAAAAA+gAol2y1F5Mkv9IirvFTr1ITdbuH+95IB6hMiN65CiiSMPXD7R8=";

    /** Decoded with libopus, 16 bits, big endian. */
    private static final String REFERENCE = "AAAAAAEFAP8ASQAa/4YAEwBZ/4YAUACl/zL+rv5mAUYYsw5nAwADMABRByECav8x/RsA1PQj+HD7wfgr9ffr4gb0GuoAyATICRoLB/0TAyn88gIrAZj+k+5n+ef88ebS6cUfyAvaA1gJ/AuU/60BT/w0Az76dvy0"
            + "82r9Nvh26Srd3SUjD9oCwQfvC7H/ZgEO/V8C7vp1+1TzPvyy+Qzi/O4PIyENYQT8Bs4Npv5xAi3/IAHR+Lz7EfVd/Fbradx1HMkg9ARvBCUJUQYj/l8BfAAa/hP4R/k/9Vr6R9kN6qonQw8ZANAIZwvXAJr+/QFp"
            + "/O38bvX+9+74JeiO0r0jWSAsArQOPgkRAwf/qwSQ/o/8WfUQ8vX6j+AO4IM/5RTiB4MFeRIXAAMFcf7QA4H7WfcW9RP/ZOJH0ScoRyNx/+EQdQd/Bsf+rQaa/E79/fRL+Zb3ktUq5ycydwmRCacHGA7MAlYEIP3j"
            + "AuH25Pol+kntg969POIZjwZMAnsYAgPcB538xQa0+0D7HPSHBMffg9gAIhoeMAG/FXQEwQq7/RoGo/y6+cbydgDa6iLL0ig7MXEAYBBmB0cN7v4qBoL9J/1J8y/+OfLa1FAPADX5AswLkAfeC7/+3gMC/Qr/z/Vz"
            + "+132Hto6/HAvHgUgCwQHUgpkBa39mPr7AKL38/l09ijZx/MpLQ0G1AsMBwoIMQZg/dv7N/8o+P74q/ZH2nXz8yqDBrQKogZ7CNgGgf5M+nH/mQAAAED+EPRH9qz1yeraBg0ckxZZAasHEwczAJkAiQQ+6Efa2Rdu"
            + "LR8A9ApfAJQLywPz/qn6hvkW/Yv3qfVA5p8RniGPBDD5aQXTEsEC5v/B/SX3uf73+rLoYecCEuMZSgR9DQ0DoQcm//j9Svap/GQChf7752rmbhJ6EncHRhEIAYQBDPtj+0j6qwPi/xf2eOPy/poUzxB4BTkH9P/m"
            + "/Br+cwFk/H4DSvme50HkQiOMFu4EiwRzBWcBd/1iAAIFF/6o+SnzZuqg6VgkghU9B6gCKgBHC5MEKPhf+tQA+vvI/y7tHeVhHccQGP0EAQMEOwUbArIDy/ec+fv58wPD7PryUBCOCW/99QuvAjoFtvsQ++n3X/8x"
            + "+zL9qO1i/nUOMgbb+2QKMQEvAg34OAAn+NICBPum/DHqPwrLCuIJfvxlCZ8AsgOJ9IcEZfrQAVr2w/sZ6q4RIAoaBVr/3whg+dsF2P0FA5L6SQE1+Rr9Je11DoQFOAfm+68IHQFuBkj7VQNh+2ABuvos/xLy4wbJ"
            + "Bq0FYv5zBvz/SgRI/HIC/vu3AZP66ABK9Xz+7wZlBfP/UQXlAEwD5P2WAlf8xgDb/FAAMvin+YIIAwddADkD3wF1Anr/oAC6/rn+MAA6Aur+d/32BMIFDf3lAw794wLaANMDm/hZ+2cB7fsR/+38fPfYBCoHdwNa"
            + "CaD2pgKEAkgDngDxB5T8L/12AFz5pwEaEIcGPQeu/mUHwQM2CEn/KAi6+3//ewI4A278eAceA1P1bAJ8AAIExf3n+m39n/i+/7v8zQjx+Lr2OPnLBnACKQ7FApoOqv5Q/0f9ZAWDA0z8l/c6ATf74hEc/ksQw/Q6"
            + "AyMEaQvO/OoKT/k3Ayf5gwbSCov7yfV9ByL+RwP2/f8FmPxMBIj8CwQI+6AB1/v1Anz4HPz6AjYHUfxUBEz9EgVa+/YDcvsYA2/6GQIG+08BjvYgAEwDYwT6/KUF4vxoA679BwJZ/L8CgvrY/8z6zgCR9ekCawQ1"
            + "AzoAjgOv/5EBvP6GAH7+Zf79/Gf+YPxg/0f1SPs6B8EEGgEgAn4AsgAQABX/Av+l/oX9xfwp/lH7Xvgh8CcPagWUBAkAMwUE/tsCv/zxAk/8mwDY+oz+Z/nsAZ3u8/rBCB4H5f2FBnj+6QST+7sDKPs+A3D44wEI"
            + "9Z/+zPQe9wH0wQ7sAeAGKP5sBRL8iAWV+b4DMvl5BDf36P9D9cIJVuUE9WwRtwrmAD4I+P56BTP91QWJ+ScFz/v8/EHvQwCo9mv3JOFjFQMN/gmG/7YGl/iqCIL+SQO8/kYIU/ov/sX1YP3694f1uuMMHycQKAYF"
            + "AI4IBf9zBa0A0AOe/UoA3PhU/1n4TvvP+vL11+TzG9AT2gUBBNgLUP/rBNQDBgUt/yEE0/m0/fj2u/nr/GL6Q+W25XgfzxBVAhUJrgoYBOoFFwVpAeAAjAH1/m/7dvgg+Zr9CvWG36r9Sh24DD4FBQwqB4cDjAOP"
            + "B1T/sgHr/VD/r/m6+Hv0gflM9CXlhOM3IlQLnwk7B48NpwDrB/sCfgJ7+uIFbPmB/FjyFPs08vf6zOo63TMjLCUBBvQLPwrRC+T9uQjcASEDlv0NAzHz2v4W8yr5vPBI/oXeJQAFABDWmNEJMn0hR/rXCU8FSQs+"
            + "AWYNKvyUAM73SfSC8oD13uvh+v3nlytmJ1EGDQxWCm4Mh/96CkwGfwpW/Az9nfql/S30Jfv/7DD2eeu+3g7voCw7CDwNTgrPDnwEBgsV+9AGjfobBEz37P3K9Vv7KPf+95z08+R21aItIB3hCP8EgAmSCHYBM/+6"
            + "A/kBLv9T/f//f/0r+P36fvY89SH8M+Xu3GQk2Bl/BN4LjQHZBdMGdgISBNQBIgD+/tv/lfrB+CP1K/dU8ST6Sdt50SkqUh5vBQAPKQaHCmYA1wfBArQFDfq8A6X8OwA28eD5dPJi9fTzbusBy+8y2Rw7DX8JSw8z"
            + "A2AKRf9NC5/+LARQ+HMEi/lS+CPw0fsj68/8CO43354TBCU9A6sSJwYWCz8C1AlJAVwIRvxxAvT7BQNg8TX8wPIJ+Ijwl/7r1tPtfRuyFFoGYBGCAZ8MKf90Cj7/0gcf+fUCovqY/ofzf/vu8oT6BfWL5qnS3y3Z"
            + "E9EKzQhTDIAChgnPAAcJkP/UAwL6xwGT+az8hPYt+03zhvvI5rnlhhyUIsQBShDIBZsLrwAACLL8/gT2/gUGK/dgAfn3H//49Gz8nvYJ9+HfIR5kFyUL4wMoDRYDoAcnAbsEW/5ZAsP6ugJY9oIBx/R//vL0TfuH"
            + "7ZLkQx/xFTcCgAeqBZAIDQZCADgEL/+F/NYADgAU9hwCT/pu+nP0Vf0Q8YTmqyJcD9cDxQB3AHAIhv65AxUC7ANxAYUB0/pFAO36BAE9/HwBK/Xh8gID/xUaARYNs/74CeH9gAfiAcID//vhBwH6TASX+20Ct/rK"
            + "Anz1o/R/BHkXPAJwCjz6YQkZ/CYF7f9CCTn+iQF3A0YDevrP/Nr6lwfr+Db5ggDoCY73TAPCBQMDcgL5A7D/XgUr/eoIqfrPAdr7IQJZ+24GpPIZ/WgChwic/qsKEf0uBqj3mAIo+1AD0PxCA0b0q/9y9gwBFfvz"
            + "/RX2SwDE/mYBGgEMAIv6VPoP/wIBWAEB/7H9YAJV+lz+ifqPBCj7kQe1AA8JigYLDSn+HQLv+v794ABHAzT7aAgm/SD/UQAg/5QD9vjcAEH+2f1MA7IADAboAS76Lf/7+c4DfQApA6n7RwLe8Uv7kPgpBR4EwwIn"
            + "8AMBHP0lBCf4kgDI82z+4fs8AWP5egGU848G+/j6AwcNVAVz/Ij7BfggAHj+VgeP/aUBs/oyA+r/yP+L+3L9IOzeAa8DDgVCBpD+4fKvBDX8mgLX/b0An/k///j7CAHx9jD6DQJSBXb2+P4N/sYGSgD0Bjb+YQZ7"
            + "9T3/6/uX/An8sQJy7wMOiv9S/PH+3QUv+ukJQQLABRr9JwKW/KUCE/zoARv2tf6MA7YD5AGjBef/GwKb/w8CMv5oAmr9uv7Y/Cz///ma934LFAixABkD8QJlAvL/nQEWAWIBPQBW/cD8X/1a+gr22QpnC/8CWAOg"
            + "AR8Dnf6E/UD/WwGSAkUBL/lIAYP6C/RUCiQPZwGXA3MB8AGv/i8C2/5eAO/74/0d938A8PCB6wUelQexBn0DiQVgCEkJm/h8+3v/hvqe/lX6jvpZ8GH+vRDoCEYKZwTGAMv5TP+w/WkBJPnl/833mAB089XsuxGF"
            + "DmAD9gngBrcGw/1IAyL+JQHT+VcB2viJ8tng4SDPDJ4E/ASWC0MCBgFbAKYAZvrT/pP7d/nz7IzovRtYGCr9KQgxBBAGWviaALX6Gv4h90r/F/UR6m7vSxe1CkkE/wNOBVwC3gVg+aj8xvwZ/RL+NfIE5uIUZhT+"
            + "C60BQAAPBhEGK/sH/Kn8DPse9v/+Xeo26jcgfwnQAw0EGAVBA47/7gF3ABD6jvo/+BHy7d36H/YdBgG3AqsJFAPYAnn/rgFQ+ZL6cvTV9LThqQN0HGsK1wdSA1gAqwSH/v4BOPjo+aD5dvv14KznRB8RFVsBewid"
            + "AOYE+P8RBFf4KvuB+Wb4w9rC3FgmjRl7A9EHAQBMBCz+5gMs9l/8ZPIs+VraNN7mJ8UWnwPxCLr/ygOR/oMCBfU1/CLw5/js0qXhIC7IEpAAlwX4/6gCWv2dABL0rPmi8Jj2bcuZ5h84rxAJ89UKLQXrBlf+T//Q"
            + "/XX44O+H73TZDu+dL4ATbPavBKIFCwnj/qgFVvuh+13xbO440CQIKinHDqT49AcJAwgLe/77BRf6ePjr92jpTtVIJmIhlgdCA3YLZQloC0wBCQ==";

    private OpusSample() {
    }

    /**
     * The identification header.
     */
    static byte[] codecPrivate() {
        return new byte[] { 'O', 'p', 'u', 's', 'H', 'e', 'a', 'd', 1, CHANNELS, 0x38, 0x01, 0, 0, 0, 0, 0, 0, 0 };
    }

    static List<Packet> packets() {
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

    static short[] reference() {
        ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode(REFERENCE));
        short[] samples = new short[data.remaining() / 2];
        data.asShortBuffer().get(samples);
        return samples;
    }

    record Packet(byte[] data, int finalRange) {
    }

}
