package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;

/**
 * A style of a script. All sizes are in units of the script resolution.<br><br>
 *
 * Colors are 0xAABBGGRR like in the script, which means the lowest byte is red. Alpha is the other way around than usual: 0 is opaque, 255 is invisible.
 *
 * @param fontName Can start with an @ for vertical text.
 * @param fontSize Can be 0 or negative in broken scripts.
 * @param primaryColor The color of the text.
 * @param secondaryColor Only for karaoke: the color of the text until it gets sung.
 * @param borderColor The color of the border, and of the box with border style 3.
 * @param shadowColor The color of the shadow, and of the box with border style 4.
 * @param weight Weight of the font: 400 is normal, 700 is bold. Only {@link #DEFAULT} has another one.
 * @param scaleX Horizontal scale as a factor. At least 0.
 * @param scaleY Vertical scale as a factor. At least 0.
 * @param spacing Additional space between characters. At least 0.
 * @param angle Rotation around the Z axis in degrees, counterclockwise.
 * @param borderStyle 3 for a box behind the text instead of a border, 4 for one box behind all lines together. Everything else is a normal border.
 * @param border Width of the border. At least 0.
 * @param shadow Distance of the shadow. At least 0.
 * @param alignment 1 to 9 like the number pad: 1 is bottom left, 5 is the middle, 9 is top right.
 * @param marginLeft Can be negative, like the other margins.
 * @param encoding Number of the character set, from Windows. The only one that matters is -1: the direction of the text depends on its first letter. Otherwise it's always left to right.
 */
public record AssStyle(@NotNull String name, @NotNull String fontName, double fontSize, int primaryColor, int secondaryColor, int borderColor, int shadowColor, int weight, boolean italic, boolean underline, boolean strikeout, double scaleX, double scaleY, double spacing, double angle, int borderStyle, double border, double shadow, int alignment, int marginLeft, int marginRight, int marginVertical, int encoding) {

    /**
     * The style of events whose style doesn't exist, if the script has no own style with the name "Default". Every script has it as its first one.
     */
    public static final AssStyle DEFAULT = new AssStyle("Default", "Arial", 18.0, 0x00FFFFFF, 0x00FFFF00, 0x00000000, 0x80000000, 200, false, false, false, 1.0, 1.0, 0.0, 0.0, 1, 2.0, 3.0, 2, 20, 20, 20, 0);

}
