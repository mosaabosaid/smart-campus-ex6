package il.ac.braude.ocsfplus.server;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import ocsf.server.AbstractServer;
import ocsf.server.ConnectionToClient;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Upgraded OCSF Server built ON TOP OF AbstractServer (Open-Closed Principle).
 * Features:
 * - Command Dispatcher (Map<action, RequestHandler>) instead of giant switch-case blocks.
 * - ClientSessionManager for Unicast, Group (Multicast), Broadcast, and automatic disconnect cleanup.
 * - Clean lifecycle hooks (onClientConnected / onClientDisconnected) for domain subclasses.
 * - Exception boundary so one malformed request never crashes the server.
 */
public abstract class EnhancedServer extends AbstractServer {

    private final Map<String, RequestHandler> handlers = new ConcurrentHashMap<>();
    private final ClientSessionManager sessionManager = new ClientSessionManager();

    public EnhancedServer(int port) {
        super(port);
    }

    public ClientSessionManager getSessionManager() {
        return sessionManager;
    }

    protected final void registerHandler(Enum<?> action, RequestHandler handler) {
        Objects.requireNonNull(action, "action must not be null");
        Objects.requireNonNull(handler, "handler must not be null");
        handlers.put(action.name(), handler);
    }

    /** Optional hook for domain subclasses after a client is registered. */
    protected void onClientConnected(String clientId, ConnectionToClient client) {
    }

    /** Optional hook for domain subclasses after a client is disconnected & cleaned up. */
    protected void onClientDisconnected(String clientId, ConnectionToClient client, String reason) {
    }

    @Override
    protected final void clientConnected(ConnectionToClient client) {
        String clientId = sessionManager.registerClient(client);
        System.out.println("[SERVER] Client connected: " + clientId + " from " + client
                + " (total connected: " + sessionManager.getConnectedCount() + ")");
        onClientConnected(clientId, client);
    }

    @Override
    protected final synchronized void clientDisconnected(ConnectionToClient client) {
        String clientId = sessionManager.getClientId(client);
        sessionManager.unregisterClient(client);
        System.out.println("[SERVER] Client disconnected cleanly: " + clientId
                + " (total connected: " + sessionManager.getConnectedCount() + ")");
        onClientDisconnected(clientId, client, "clean disconnect");
    }

    @Override
    protected final synchronized void clientException(ConnectionToClient client, Throwable exception) {
        String clientId = sessionManager.getClientId(client);
        sessionManager.unregisterClient(client);
        String reason = exception != null ? exception.getMessage() : "connection lost";
        System.out.println("[SERVER] Client connection lost (" + clientId + "): " + reason
                + " (total connected: " + sessionManager.getConnectedCount() + ")");
        onClientDisconnected(clientId, client, reason);
    }

    @Override
    protected final void handleMessageFromClient(Object msg, ConnectionToClient client) {
        if (!(msg instanceof MessageEnvelope request)) {
            sessionManager.sendToClient(client,
                    MessageEnvelope.error(null, "Unsupported payload: expected MessageEnvelope"));
            return;
        }

        RequestHandler handler = handlers.get(request.getAction());
        if (handler == null) {
            sessionManager.sendToClient(client,
                    MessageEnvelope.error(request, "No handler registered for action: " + request.getAction()));
            return;
        }

        try {
            MessageEnvelope response = handler.handle(request, client);
            if (response != null) {
                sessionManager.sendToClient(client, response);
            }
        } catch (Exception ex) {
            System.err.println("[SERVER] Error handling action " + request.getAction() + ": " + ex.getMessage());
            sessionManager.sendToClient(client,
                    MessageEnvelope.error(request, "Server error: " + ex.getMessage()));
        }
    }
}
