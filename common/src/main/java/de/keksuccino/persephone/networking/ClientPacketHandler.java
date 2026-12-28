package de.keksuccino.persephone.networking;

import net.minecraft.network.Connection;
import org.jetbrains.annotations.NotNull;

/**
 * Handles packets that the server sent to the client. Runs in the main thread of the client, and never on dedicated servers.
 *
 * <p>Always use a lambda if the code inside of it needs client classes, no method reference: {@code (packet, connection) -> MyScreens.open(packet)}. Lambdas only load the classes
 * they use when they run, so the packet can get registered on dedicated servers too.</p>
 */
@FunctionalInterface
public interface ClientPacketHandler<T> {

    /**
     * @param packet Comes from the server, so don't trust it: every field can be NULL or have a value that makes no sense.
     * @param connection The connection the packet came from.
     * @throws Exception Gets logged. The connection stays open.
     */
    void handle(@NotNull T packet, @NotNull Connection connection) throws Exception;

}
