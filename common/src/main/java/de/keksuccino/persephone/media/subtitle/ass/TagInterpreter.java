package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.AssDrawing;
import de.keksuccino.persephone.media.subtitle.ass.script.AssEffect;
import de.keksuccino.persephone.media.subtitle.ass.script.AssEvent;
import de.keksuccino.persephone.media.subtitle.ass.script.AssItem;
import de.keksuccino.persephone.media.subtitle.ass.script.AssMarquee;
import de.keksuccino.persephone.media.subtitle.ass.script.AssStyle;
import de.keksuccino.persephone.media.subtitle.ass.script.AssTag;
import de.keksuccino.persephone.media.subtitle.ass.script.AssText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds out how an event looks at a certain time by applying its tags and its effect one after another. {@link de.keksuccino.persephone.media.subtitle.ass.script.AssTagType} describes what all of them do.
 */
final class TagInterpreter {

    private static final double MAX_BLUR = 100.0;
    private static final int MAX_EDGE_BLUR = 127;

    private AssEvent event;
    private long time;
    private EventState state;
    /** The style that tags without a value go back to. */
    private AssStyle style;
    /** The look at the current position in the text. */
    private final TextStyle look = new TextStyle();
    private int fade;
    private KaraokeType karaoke;
    /** Karaoke times are 32 bits large and overflow, because some scripts have absurdly large numbers and look right with that. */
    private int karaokeDelay;
    private int karaokeDuration;
    private boolean karaokeRestarted;

    /**
     * @param time In milliseconds of the video.
     */
    void evaluate(@NotNull AssEvent event, long time, @NotNull ScreenGeometry geometry, @NotNull EventState target) {
        this.event = event;
        this.time = time;
        this.state = target;
        this.style = event.getStyle();
        this.look.set(this.style);
        this.fade = 0;
        this.clearKaraoke();
        this.resetState(geometry);
        if (event.getEffect() != null) this.applyEffect(event.getEffect(), geometry);
        if (event.getMarquee() != null) this.applyMarquee(event.getMarquee());

        KaraokeType lastKaraoke = KaraokeType.NONE;
        for (AssItem item : event.getLine().getItems()) {
            if (item instanceof AssTag tag) {
                this.apply(tag, 1.0);
            } else if (item instanceof AssText text) {
                lastKaraoke = this.addRun(text.start(), text.end(), null, lastKaraoke);
            } else if (item instanceof AssDrawing drawing) {
                lastKaraoke = this.addRun(drawing.index(), drawing.index() + 1, drawing, lastKaraoke);
            }
        }
        target.lastStyle = this.style;
        target.lastLook.copyFrom(this.look);
        target.lastFade = this.fade;
    }

    private void resetState(@NotNull ScreenGeometry geometry) {
        EventState state = this.state;
        state.runCount = 0;
        state.alignment = this.style.alignment();
        state.encoding = this.style.encoding();
        state.avoidsCollisions = true;
        state.hasPosition = false;
        state.hasOrigin = false;
        state.hasClip = false;
        state.clipLeft = 0;
        state.clipTop = 0;
        state.clipRight = geometry.scriptWidth;
        state.clipBottom = geometry.scriptHeight;
        state.clipInverse = false;
        state.shapeClip = null;
        state.scrolled = 0.0;
        state.validFrom = Long.MIN_VALUE;
        state.validUntil = Long.MAX_VALUE;
    }

    /**
     * @return The kind of karaoke that counts for this run.
     */
    @NotNull
    private KaraokeType addRun(int start, int end, @Nullable AssDrawing drawing, @NotNull KaraokeType lastKaraoke) {
        EventState state = this.state;
        TextRun before = (state.runCount > 0) ? state.runs[state.runCount - 1] : null;
        TextRun run = state.addRun();
        run.start = start;
        run.end = end;
        run.drawing = drawing;
        run.style.copyFrom(this.look);
        run.fade = this.fade;
        run.karaoke = this.karaoke;
        run.karaokeDelay = this.karaokeDelay;
        run.karaokeDuration = this.karaokeDuration;
        run.karaokeRestarted = this.karaokeRestarted;
        run.startsSegment = (before == null) || run.hasToStartSegment(before, lastKaraoke);
        this.clearKaraoke();
        return (run.karaoke != KaraokeType.NONE) ? run.karaoke : lastKaraoke;
    }

    private void clearKaraoke() {
        this.karaoke = KaraokeType.NONE;
        this.karaokeDelay = 0;
        this.karaokeDuration = 0;
        this.karaokeRestarted = false;
    }

    /**
     * The speed is milliseconds per unit of the script, but it gets rounded down to whole milliseconds per pixel of the video, and is never faster than one pixel per millisecond.
     */
    private void applyEffect(@NotNull AssEffect effect, @NotNull ScreenGeometry geometry) {
        double pixelsPerUnit = effect.isBanner() ? (geometry.layoutWidth / geometry.scriptWidth) : (geometry.layoutHeight / geometry.scriptHeight);
        double delay = ((int) Math.max(effect.delay() / pixelsPerUnit, 1.0)) * pixelsPerUnit;
        this.state.scrolled = (this.time - this.event.getStart()) / delay;
        this.state.avoidsCollisions = false;
        this.state.changesAlways(this.time);
    }

    private void applyMarquee(@NotNull AssMarquee marquee) {
        this.state.marqueeIn = 1.0 - this.getProgress(marquee.inStart(), marquee.inEnd());
        this.state.marqueeOut = this.getProgress(marquee.outStart(), marquee.outEnd());
    }

    /**
     * How much of a steady movement is done, from 0 to 1. Also tells the state when that changes. Both times are milliseconds since the start of the event.
     */
    private double getProgress(long start, long end) {
        long now = this.time - this.event.getStart();
        if (now < start) {
            this.changesAt(start);
            return 0.0;
        }
        if (now >= end) {
            this.changesAt(end);
            return 1.0;
        }
        this.state.changesAlways(this.time);
        return (double) (now - start) / (end - start);
    }

    private void apply(@NotNull AssTag tag, double progress) {
        TextStyle look = this.look;
        AssStyle style = this.style;
        boolean set = tag.hasValue();
        switch (tag.getType()) {
            case BORDER -> {
                look.borderX = set ? Math.max(0.0, animate(look.borderX, tag.getValue(), progress)) : style.border();
                look.borderY = set ? Math.max(0.0, animate(look.borderY, tag.getValue(), progress)) : style.border();
            }
            case BORDER_X -> look.borderX = set ? Math.max(0.0, animate(look.borderX, tag.getValue(), progress)) : style.border();
            case BORDER_Y -> look.borderY = set ? Math.max(0.0, animate(look.borderY, tag.getValue(), progress)) : style.border();
            case SHADOW -> {
                look.shadowX = set ? Math.max(0.0, animate(look.shadowX, tag.getValue(), progress)) : style.shadow();
                look.shadowY = set ? Math.max(0.0, animate(look.shadowY, tag.getValue(), progress)) : style.shadow();
            }
            case SHADOW_X -> look.shadowX = set ? animate(look.shadowX, tag.getValue(), progress) : style.shadow();
            case SHADOW_Y -> look.shadowY = set ? animate(look.shadowY, tag.getValue(), progress) : style.shadow();
            case BLUR -> look.blur = set ? Math.max(0.0, Math.min(animate(look.blur, tag.getValue(), progress), MAX_BLUR)) : 0.0;
            case EDGE_BLUR -> look.edgeBlur = set ? Math.max(0, Math.min(toInt(animate(look.edgeBlur, tag.getValue(), progress) + 0.5), MAX_EDGE_BLUR)) : 0;
            case FONT_NAME -> look.fontName = set ? tag.getFontName() : style.fontName();
            case FONT_SIZE -> this.setFontSize(set ? animate(look.fontSize, tag.getValue(), progress) : 0.0);
            case FONT_SIZE_CHANGE -> this.setFontSize(look.fontSize * (1.0 + ((progress * tag.getValue()) / 10.0)));
            case SCALE_X -> look.scaleX = set ? Math.max(0.0, animate(look.scaleX, tag.getValue(), progress)) : style.scaleX();
            case SCALE_Y -> look.scaleY = set ? Math.max(0.0, animate(look.scaleY, tag.getValue(), progress)) : style.scaleY();
            case SPACING -> look.spacing = set ? animate(look.spacing, tag.getValue(), progress) : style.spacing();
            case WEIGHT -> look.weight = set ? (int) tag.getValue() : style.weight();
            case ITALIC -> look.italic = set ? (tag.getValue() != 0.0) : style.italic();
            case UNDERLINE -> look.underline = set ? (tag.getValue() != 0.0) : style.underline();
            case STRIKEOUT -> look.strikeout = set ? (tag.getValue() != 0.0) : style.strikeout();
            case ENCODING -> this.state.encoding = set ? (int) tag.getValue() : style.encoding();
            case ROTATION_X -> look.rotationX = set ? animate(look.rotationX, tag.getValue(), progress) : 0.0;
            case ROTATION_Y -> look.rotationY = set ? animate(look.rotationY, tag.getValue(), progress) : 0.0;
            case ROTATION_Z -> look.rotationZ = set ? animate(look.rotationZ, tag.getValue(), progress) : style.angle();
            case SHEAR_X -> look.shearX = set ? animate(look.shearX, tag.getValue(), progress) : 0.0;
            case SHEAR_Y -> look.shearY = set ? animate(look.shearY, tag.getValue(), progress) : 0.0;
            case PRIMARY_COLOR -> look.primaryColor = set ? animateColor(look.primaryColor, tag.getValue(), progress) : replaceColor(look.primaryColor, style.primaryColor());
            case SECONDARY_COLOR -> look.secondaryColor = set ? animateColor(look.secondaryColor, tag.getValue(), progress) : replaceColor(look.secondaryColor, style.secondaryColor());
            case BORDER_COLOR -> look.borderColor = set ? animateColor(look.borderColor, tag.getValue(), progress) : replaceColor(look.borderColor, style.borderColor());
            case SHADOW_COLOR -> look.shadowColor = set ? animateColor(look.shadowColor, tag.getValue(), progress) : replaceColor(look.shadowColor, style.shadowColor());
            case PRIMARY_ALPHA -> look.primaryColor = set ? animateAlpha(look.primaryColor, tag.getValue(), progress) : replaceColor(style.primaryColor(), look.primaryColor);
            case SECONDARY_ALPHA -> look.secondaryColor = set ? animateAlpha(look.secondaryColor, tag.getValue(), progress) : replaceColor(style.secondaryColor(), look.secondaryColor);
            case BORDER_ALPHA -> look.borderColor = set ? animateAlpha(look.borderColor, tag.getValue(), progress) : replaceColor(style.borderColor(), look.borderColor);
            case SHADOW_ALPHA -> look.shadowColor = set ? animateAlpha(look.shadowColor, tag.getValue(), progress) : replaceColor(style.shadowColor(), look.shadowColor);
            case ALPHA -> {
                look.primaryColor = set ? animateAlpha(look.primaryColor, tag.getValue(), progress) : replaceColor(style.primaryColor(), look.primaryColor);
                look.secondaryColor = set ? animateAlpha(look.secondaryColor, tag.getValue(), progress) : replaceColor(style.secondaryColor(), look.secondaryColor);
                look.borderColor = set ? animateAlpha(look.borderColor, tag.getValue(), progress) : replaceColor(style.borderColor(), look.borderColor);
                look.shadowColor = set ? animateAlpha(look.shadowColor, tag.getValue(), progress) : replaceColor(style.shadowColor(), look.shadowColor);
            }
            case ALIGNMENT -> this.state.alignment = set ? (int) tag.getValue() : style.alignment();
            case POSITION -> this.setPosition(tag.getValue(0), tag.getValue(1));
            case MOVEMENT -> this.move(tag);
            case ORIGIN -> {
                this.state.hasOrigin = true;
                this.state.originX = tag.getValue(0);
                this.state.originY = tag.getValue(1);
                this.state.avoidsCollisions = false;
            }
            case FADE -> this.fade(tag);
            case CLIP -> this.clip(tag, progress, false);
            case INVERSE_CLIP -> this.clip(tag, progress, true);
            case SHAPE_CLIP -> this.clipShape(tag, false);
            case INVERSE_SHAPE_CLIP -> this.clipShape(tag, true);
            case KARAOKE -> this.addKaraoke(KaraokeType.SWITCH, tag);
            case KARAOKE_FILL -> this.addKaraoke(KaraokeType.FILL, tag);
            case KARAOKE_BORDER -> this.addKaraoke(KaraokeType.BORDER, tag);
            case KARAOKE_START -> {
                this.karaokeDelay = set ? toInt(tag.getValue()) : 0;
                this.karaokeDuration = 0;
                this.karaokeRestarted = true;
            }
            case ANIMATION -> this.applyAnimation(tag);
            case RESET -> {
                this.style = set ? tag.getStyle() : this.event.getStyle();
                look.set(this.style);
                this.state.encoding = this.style.encoding();
            }
        }
    }

    private void setFontSize(double size) {
        this.look.fontSize = (size > 0.0) ? size : this.style.fontSize();
    }

    private void setPosition(double x, double y) {
        this.state.hasPosition = true;
        this.state.positionX = x;
        this.state.positionY = y;
        this.state.avoidsCollisions = false;
    }

    private void move(@NotNull AssTag tag) {
        long start = (long) tag.getValue(4);
        long end = (long) tag.getValue(5);
        if ((start <= 0) && (end <= 0)) {
            start = 0;
            end = this.event.getDuration();
        }
        long now = this.time - this.event.getStart();
        double progress;
        if (now <= start) {
            progress = 0.0;
            this.changesAt(start + 1);
        } else if (now >= end) {
            progress = 1.0;
            this.changesAt(Math.max(start + 1, end));
        } else {
            progress = (double) (now - start) / (end - start);
            this.state.changesAlways(this.time);
        }
        double x = tag.getValue(0);
        double y = tag.getValue(1);
        this.setPosition((progress * (tag.getValue(2) - x)) + x, (progress * (tag.getValue(3) - y)) + y);
    }

    private void fade(@NotNull AssTag tag) {
        int before = (int) tag.getValue(0);
        int middle = (int) tag.getValue(1);
        int after = (int) tag.getValue(2);
        long start = (long) tag.getValue(3);
        long shown = (long) tag.getValue(4);
        long hiding = (long) tag.getValue(5);
        long end = (long) tag.getValue(6);
        if ((start == -1) && (end == -1)) {
            start = 0;
            end = this.event.getDuration();
            hiding = end - hiding;
        }
        long now = this.time - this.event.getStart();
        if (now < start) {
            this.fade = before;
            this.changesAt(start);
        } else if (now < shown) {
            this.fade = fade(before, middle, now, start, shown);
            this.state.changesAlways(this.time);
        } else if (now < hiding) {
            this.fade = middle;
            this.changesAt(Math.max(start, shown));
            this.changesAt(hiding);
        } else if (now < end) {
            this.fade = fade(middle, after, now, hiding, end);
            this.state.changesAlways(this.time);
        } else {
            this.fade = after;
            this.changesAt(Math.max(Math.max(start, shown), Math.max(hiding, end)));
        }
    }

    private static int fade(int from, int to, long now, long start, long end) {
        double progress = (double) (now - start) / (end - start);
        return (int) ((from * (1.0 - progress)) + (to * progress));
    }

    private void clip(@NotNull AssTag tag, double progress, boolean inverse) {
        EventState state = this.state;
        state.clipLeft = (int) animate(state.clipLeft, tag.getValue(0), progress);
        state.clipTop = (int) animate(state.clipTop, tag.getValue(1), progress);
        state.clipRight = (int) animate(state.clipRight, tag.getValue(2), progress);
        state.clipBottom = (int) animate(state.clipBottom, tag.getValue(3), progress);
        state.clipInverse = inverse;
        state.hasClip = true;
    }

    private void clipShape(@NotNull AssTag tag, boolean inverse) {
        this.state.shapeClip = tag.getShape();
        this.state.shapeClipScale = tag.getValue();
        this.state.shapeClipInverse = inverse;
        this.state.hasClip = true;
    }

    private void addKaraoke(@NotNull KaraokeType type, @NotNull AssTag tag) {
        this.karaoke = type;
        this.karaokeDelay += this.karaokeDuration;
        this.karaokeDuration = toInt(tag.getValue());
    }

    private void applyAnimation(@NotNull AssTag tag) {
        this.state.avoidsCollisions = false;
        AssTag[] tags = tag.getTags();
        if (tags.length == 0) return;
        long start = (long) tag.getValue(0);
        long end = (long) tag.getValue(1);
        if (end == 0) end = this.event.getDuration();
        long now = this.time - this.event.getStart();
        double progress;
        if (now < start) {
            progress = 0.0;
            this.changesAt(start);
        } else if (now >= end) {
            progress = 1.0;
            this.changesAt(Math.max(start, end));
        } else {
            progress = Math.pow((double) (now - start) / (end - start), tag.getValue(2));
            this.state.changesAlways(this.time);
        }
        for (AssTag animated : tags) this.apply(animated, progress);
    }

    /**
     * @param change In milliseconds since the start of the event.
     */
    private void changesAt(long change) {
        this.state.changesAt(this.event.getStart() + change, this.time);
    }

    private static double animate(double old, double value, double progress) {
        return (old * (1.0 - progress)) + (value * progress);
    }

    /**
     * Animates every channel on its own and keeps the alpha.
     */
    private static int animateColor(int old, double value, double progress) {
        int target = (int) value;
        int color = old & 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int mask = 0xFF << shift;
            color |= toInt(animate(old & mask, target & mask, progress)) & mask;
        }
        return color;
    }

    private static int animateAlpha(int old, double value, double progress) {
        return ((toInt(animate(old >>> 24, value, progress)) & 0xFF) << 24) | (old & 0xFFFFFF);
    }

    /**
     * Takes the alpha of the first and everything else of the second color.
     */
    private static int replaceColor(int alpha, int color) {
        return (alpha & 0xFF000000) | (color & 0xFFFFFF);
    }

    /**
     * Cuts off the fraction. Numbers that are too large become the smallest possible one, not the largest one like in a normal cast, because that's what scripts with broken numbers got tested with.
     */
    private static int toInt(double value) {
        return ((value > Integer.MIN_VALUE) && (value < 0x80000000L)) ? (int) value : Integer.MIN_VALUE;
    }

}
