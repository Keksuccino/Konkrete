package de.keksuccino.persephone.parameter.lookup;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServerStructuresTest {

    private static final List<Identifier> STRUCTURES = List.of(Identifier.withDefaultNamespace("mansion"));

    private final AtomicReference<Object> session = new AtomicReference<>(new Object());
    private final List<CompletableFuture<List<Identifier>>> requests = new ArrayList<>();
    private final ServerStructures structures = new ServerStructures(this.session::get, () -> {
        CompletableFuture<List<Identifier>> request = new CompletableFuture<>();
        this.requests.add(request);
        return request;
    });

    @Test
    void serverGetsAskedOncePerSession() {
        assertEquals(List.of(), this.structures.get());
        assertEquals(List.of(), this.structures.get());
        this.requests.getFirst().complete(STRUCTURES);
        assertEquals(STRUCTURES, this.structures.get());
        assertEquals(1, this.requests.size());

        this.session.set(new Object());
        assertEquals(List.of(), this.structures.get());
        assertEquals(2, this.requests.size());
    }

    @Test
    void lateAnswersStayInTheirSession() {
        this.structures.get();
        this.session.set(new Object());
        this.structures.get();
        this.requests.getFirst().complete(STRUCTURES);

        assertEquals(List.of(), this.structures.get());
        assertEquals(2, this.requests.size());
    }

    @Test
    void failedRequestsGetRepeatedByTheNextCall() {
        this.structures.get();
        this.requests.getFirst().completeExceptionally(new IOException());
        assertEquals(List.of(), this.structures.get());
        assertEquals(2, this.requests.size());

        this.requests.getLast().complete(STRUCTURES);
        assertEquals(STRUCTURES, this.structures.get());
        assertEquals(2, this.requests.size());
    }

}
