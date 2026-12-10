package il.ac.braude.ocsfplus.client;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import ocsf.client.AbstractClient;

import java.io.IOException;
import java.io.Serializable;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Upgraded OCSF Client built ON TOP OF AbstractClient (Open-Closed Principle).
 * Features:
 * - Asynchronous request-response matching via correlationId + CompletableFuture (ready for JavaFX in Ex6!).
 * - Push notification listeners (onPush) for real-time updates from server groups.
 * - Clean client-side disconnect handling that fails pending futures immediately.
 */
public class EnhancedClient extends AbstractClient {

    private final Map<String, CompletableFuture<MessageEnvelope>> pendingRequests = new ConcurrentHashMap<>();
    private final Map<String, List<Consumer<MessageEnvelope>>> pushListeners = new ConcurrentHashMap<>();
    private volatile Consumer<String> onDisconnectedCallback;

    public EnhancedClient(String host, int port) {
        super(host, port);
    }

    public void connect() throws IOException {
        openConnection();
    }

    public void disconnect() {
        failAllPending("Client disconnected cleanly");
        if (isConnected()) {
            try {
                closeConnection();
            } catch (IOException ex) {
                System.err.println("[CLIENT] Error while closing connection: " + ex.getMessage());
            }
        }
    }

    public void onPush(Enum<?> action, Consumer<MessageEnvelope> listener) {
        Objects.requireNonNull(action, "action must not be null");
        Objects.requireNonNull(listener, "listener must not be null");
        pushListeners.computeIfAbsent(action.name(), k -> new CopyOnWriteArrayList<>()).add(listener);
    }

    public void setOnDisconnected(Consumer<String> callback) {
        this.onDisconnectedCallback = callback;
    }

    public CompletableFuture<MessageEnvelope> sendRequest(Enum<?> action, Serializable payload) {
        MessageEnvelope request = MessageEnvelope.request(action, payload);
        CompletableFuture<MessageEnvelope> future = new CompletableFuture<>();
        pendingRequests.put(request.getCorrelationId(), future);

        try {
            sendToServer(request);
        } catch (IOException ex) {
            pendingRequests.remove(request.getCorrelationId());
            future.completeExceptionally(ex);
        }
        return future;
    }

    public MessageEnvelope sendRequestSync(Enum<?> action, Serializable payload, long timeoutSeconds) throws Exception {
        CompletableFuture<MessageEnvelope> future = sendRequest(action, payload);
        try {
            return future.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (Exception ex) {
            future.cancel(true);
            throw ex;
        }
    }

    @Override
    protected void handleMessageFromServer(Object msg) {
        if (!(msg instanceof MessageEnvelope envelope)) {
            System.err.println("[CLIENT] Ignored unexpected message type: " + msg);
            return;
        }

        if (!envelope.isPush()) {
            CompletableFuture<MessageEnvelope> future = pendingRequests.remove(envelope.getCorrelationId());
            if (future != null) {
                future.complete(envelope);
            }
            return;
        }

        List<Consumer<MessageEnvelope>> listeners = pushListeners.get(envelope.getAction());
        if (listeners != null) {
            for (Consumer<MessageEnvelope> listener : listeners) {
                listener.accept(envelope);
            }
        }
    }

    @Override
    protected void connectionClosed() {
        failAllPending("Connection closed by server or client");
        if (onDisconnectedCallback != null) {
            onDisconnectedCallback.accept("Connection closed");
        }
    }

    @Override
    protected void connectionException(Exception exception) {
        failAllPending("Connection lost: " + exception.getMessage());
        if (onDisconnectedCallback != null) {
            onDisconnectedCallback.accept("Connection lost: " + exception.getMessage());
        }
    }

    protected void failAllPending(String reason) {
        IOException error = new IOException(reason);
        for (Map.Entry<String, CompletableFuture<MessageEnvelope>> entry : pendingRequests.entrySet()) {
            CompletableFuture<MessageEnvelope> future = pendingRequests.remove(entry.getKey());
            if (future != null && !future.isDone()) {
                future.completeExceptionally(error);
            }
        }
    }
}
