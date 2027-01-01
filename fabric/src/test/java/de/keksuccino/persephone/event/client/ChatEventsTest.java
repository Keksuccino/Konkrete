package de.keksuccino.persephone.event.client;

import com.mojang.authlib.GameProfile;
import de.keksuccino.persephone.event.EventTrigger;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.placeholder.LocalVariables;
import de.keksuccino.persephone.text.ComponentConverter;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FilterMask;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

class ChatEventsTest {

    private static final GameProfile STEVE = new GameProfile(UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5"), "Steve");
    private static HolderLookup.Provider registries;

    private final List<LocalVariables> happened = new ArrayList<>();
    private final List<EventType.Listener> listeners = new ArrayList<>();

    @BeforeAll
    static void prepareRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        registries = VanillaRegistries.createWorldLookup();
    }

    @AfterEach
    void removeListeners() {
        this.listeners.forEach(EventType.Listener::remove);
        ClientExecutor.TICK_END.runTasks();
    }

    private void listen(EventType<?> event) {
        this.listeners.add(EventTrigger.of(event).listen(context -> this.happened.add(context.getVariables())));
    }

    private LocalVariables getOnlyEvent() {
        assertTrue(this.happened.isEmpty(), "Listeners must never run while the game still handles the message");
        ClientExecutor.TICK_END.runTasks();
        assertEquals(1, this.happened.size());
        return this.happened.removeFirst();
    }

    /**
     * Does the same as the game: shows the message with the name of the sender.
     */
    private static BooleanSupplier createHandler(Component content, ChatType.Bound type) {
        return () -> {
            ChatMessageTracker.onShown(type.decorate(content), GuiMessageSource.PLAYER, registries);
            return true;
        };
    }

    @Test
    void knowsWhoWroteTheMessage() {
        this.listen(ChatEvents.MESSAGE_RECEIVED);
        ChatType.Bound type = ChatType.bind(ChatType.MSG_COMMAND_INCOMING, registries, Component.literal("[VIP] Steve"));
        String content = "$$name {\"placeholder\":\"x\"} 100% §aok";
        PlayerChatMessage message = PlayerChatMessage.unsigned(STEVE.id(), content).withUnsignedContent(Component.literal("changed by the server"));
        BooleanSupplier handler = ChatMessageTracker.trackPlayerMessage(createHandler(message.decoratedContent(), type), message, STEVE, type);
        ClientExecutor.TICK_END.runTasks();
        assertTrue(this.happened.isEmpty(), "The message still waits because of the chat delay");

        assertTrue(handler.getAsBoolean());
        LocalVariables variables = this.getOnlyEvent();
        assertEquals(type.decorate(message.decoratedContent()).getString(), variables.get("chat_message_string"));
        assertEquals(variables.get("chat_message_string"), ComponentConverter.fromJson(variables.get("chat_message_component"), registries).getString());
        assertEquals(List.of(content, "Steve", STEVE.id().toString(), "minecraft:msg_command_incoming"), List.of(variables.get("chat_message_content"), variables.get("sender_name"), variables.get("sender_uuid"), variables.get("chat_type_key")));
    }

    @Test
    void neverShowsFilteredWords() {
        this.listen(ChatEvents.MESSAGE_RECEIVED);
        ChatType.Bound type = ChatType.bind(ChatType.CHAT, registries, Component.literal("Steve"));
        FilterMask mask = new FilterMask(8);
        for (int i = 4; i < 8; i++) mask.setFiltered(i);
        PlayerChatMessage message = PlayerChatMessage.unsigned(STEVE.id(), "You evil").filter(mask);
        ChatMessageTracker.trackPlayerMessage(createHandler(mask.applyWithFormatting(message.signedContent()), type), message, STEVE, type).getAsBoolean();
        assertEquals("You ####", this.getOnlyEvent().get("chat_message_content"));
    }

    @Test
    void messagesInTheNameOfSomeoneHaveNoUuid() {
        this.listen(ChatEvents.MESSAGE_RECEIVED);
        ChatType.Bound type = ChatType.bind(ChatType.SAY_COMMAND, registries, Component.literal("Server"));
        Component content = Component.literal("Restart").append(" soon");
        ChatMessageTracker.trackUnsignedMessage(createHandler(content, type), content, type).getAsBoolean();
        LocalVariables variables = this.getOnlyEvent();
        assertEquals(List.of("Restart soon", "Server", ""), List.of(variables.get("chat_message_content"), variables.get("sender_name"), variables.get("sender_uuid")));
    }

    @Test
    void onlyShownMessagesCount() {
        this.listen(ChatEvents.MESSAGE_RECEIVED);
        ChatType.Bound type = ChatType.bind(ChatType.CHAT, registries, Component.literal("Steve"));
        PlayerChatMessage message = PlayerChatMessage.unsigned(STEVE.id(), "Hi");
        assertFalse(ChatMessageTracker.trackPlayerMessage(() -> false, message, STEVE, type).getAsBoolean());
        assertThrows(IllegalStateException.class, ChatMessageTracker.trackPlayerMessage(() -> { throw new IllegalStateException(); }, message, STEVE, type)::getAsBoolean);
        // The notice about messages that the game couldn't verify, which must not belong to the sender from before
        ChatMessageTracker.onShown(Component.literal("Invalid"), GuiMessageSource.PLAYER, registries);
        ClientExecutor.TICK_END.runTasks();
        assertTrue(this.happened.isEmpty());
    }

    @Test
    void systemMessagesAreTheirOwnEvent() {
        this.listen(ChatEvents.MESSAGE_RECEIVED);
        this.listen(ChatEvents.SYSTEM_MESSAGE_RECEIVED);
        ChatType.Bound type = ChatType.bind(ChatType.CHAT, registries, Component.literal("Steve"));
        // A mod can show something while the game handles the message of a player
        BooleanSupplier handler = () -> {
            ChatMessageTracker.onShown(Component.literal("From a mod"), GuiMessageSource.SYSTEM_SERVER, registries);
            ChatMessageTracker.onShown(Component.literal("From a debug key"), GuiMessageSource.SYSTEM_CLIENT, registries);
            return true;
        };
        ChatMessageTracker.trackPlayerMessage(handler, PlayerChatMessage.unsigned(STEVE.id(), "Hi"), STEVE, type).getAsBoolean();
        assertEquals("From a mod", this.getOnlyEvent().get("system_message_string"));
    }

    /** Players show enchanted items in the chat, and mods write messages that open files. */
    @Test
    void everyMessageHasJson() {
        this.listen(ChatEvents.SYSTEM_MESSAGE_RECEIVED);
        ItemEnchantments.Mutable enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        enchantments.set(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 5);
        ItemStackTemplate item = new ItemStackTemplate(Items.NETHERITE_SWORD, DataComponentPatch.builder().set(DataComponents.ENCHANTMENTS, enchantments.toImmutable()).build());
        Component sword = Component.literal("[Sword]").withStyle(style -> style.withHoverEvent(new HoverEvent.ShowItem(item)));
        ChatMessageTracker.onShown(sword, GuiMessageSource.SYSTEM_SERVER, registries);
        assertEquals(sword, ComponentConverter.fromJson(this.getOnlyEvent().get("system_message_component"), registries));

        ChatMessageTracker.onShown(sword, GuiMessageSource.SYSTEM_SERVER, null);
        assertEquals("[Sword]", ComponentConverter.fromJson(this.getOnlyEvent().get("system_message_component")).getString());

        Component file = Component.literal("Open the config").withStyle(style -> style.withClickEvent(new ClickEvent.OpenFile(Path.of("config.txt"))));
        ChatMessageTracker.onShown(file, GuiMessageSource.SYSTEM_SERVER, registries);
        assertEquals("Open the config", ComponentConverter.fromJson(this.getOnlyEvent().get("system_message_component"), registries).getString());
    }

    @Test
    void answeringMessagesCannotFreezeTheGame() {
        List<String> messages = new ArrayList<>();
        this.listeners.add(ChatEvents.SYSTEM_MESSAGE_RECEIVED.listen(message -> {
            messages.add(message.text());
            ChatMessageTracker.onShown(Component.literal("Answer " + messages.size()), GuiMessageSource.SYSTEM_SERVER, null);
        }));
        ChatMessageTracker.onShown(Component.literal("Question"), GuiMessageSource.SYSTEM_SERVER, null);
        ClientExecutor.TICK_END.runTasks();
        assertEquals(List.of("Question"), messages);
        ClientExecutor.TICK_END.runTasks();
        assertEquals(List.of("Question", "Answer 1"), messages);
    }

    @Test
    void sentMessagesKeepTheirText() {
        this.listen(ChatEvents.MESSAGE_SENT);
        String message = "{\"text\":\"Hi\"} $$x";
        ChatMessageTracker.onSent(message);
        LocalVariables variables = this.getOnlyEvent();
        assertEquals(message, variables.get("chat_message_string"));
        assertEquals(Component.literal(message), ComponentConverter.fromJson(variables.get("chat_message_component")));
    }

}
