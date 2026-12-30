package de.keksuccino.persephone.media.subtitle.vtt.css;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * The rules of all style blocks of a file.
 */
public final class StyleSheet {

    private final List<StyleRule> rules = new ArrayList<>();
    private final boolean usesTime;

    /**
     * @param blocks The content of all style blocks in the order of the file.
     */
    public StyleSheet(@NotNull List<String> blocks) {
        StyleSheetParser parser = new StyleSheetParser(this.rules);
        blocks.forEach(parser::parse);
        this.usesTime = this.rules.stream().anyMatch(rule -> rule.targets().stream().anyMatch(StyleRule.Target::usesTime));
    }

    @NotNull
    List<StyleRule> getRules() {
        return this.rules;
    }

    /**
     * If any rule depends on the current time. Without one, the timestamps in the text of a cue change nothing.
     */
    public boolean usesTime() {
        return this.usesTime;
    }

}
