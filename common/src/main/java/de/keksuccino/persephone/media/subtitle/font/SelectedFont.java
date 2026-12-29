package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * A font that got chosen for a {@link FontSelection}, together with everything that has to be faked, because the font itself isn't bold or italic enough.
 *
 * @param fakeBold The outline has to get thicker by <code>unitsPerEm / 64</code>. The advance stays the same.
 * @param fakeItalic The outline has to get sheared by {@link #getShear()}. The advance stays the same. Comes before the fake bold.
 */
@ApiStatus.Internal
public record SelectedFont(@NotNull OpenTypeFont font, boolean fakeBold, boolean fakeItalic) {

    /** 10 degrees. */
    private static final double POSTSCRIPT_SHEAR = 0x2D24 / 65536.0D;
    /** About 18.8 degrees, what Windows does. */
    private static final double TRUETYPE_SHEAR = 0x5700 / 65536.0D;

    /**
     * How far everything moves to the right per unit above the baseline. 0 without {@link #fakeItalic()}.
     */
    public double getShear() {
        if (!this.fakeItalic) return 0.0D;
        return this.font.isPostScript() ? POSTSCRIPT_SHEAR : TRUETYPE_SHEAR;
    }

}
