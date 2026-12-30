package de.keksuccino.persephone.debug.video;

import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Everything that the player told its listeners.
 */
final class EventsTab extends VideoDebugTab {

    EventsTab(@NotNull VideoDebugSession session, int width) {
        super("events", session, width);
    }

    @Override
    protected void build() {
        List<Component> events = this.session.events.getEvents();
        this.addRow(this.createButton("events.clear", this.session.events::clear));
        this.addText(events.isEmpty() ? Component.translatable(KEY + "events.empty") : joinLines(events));
    }

    @Override
    @NotNull
    protected Object getContentKey() {
        return this.session.events.getVersion();
    }

}
