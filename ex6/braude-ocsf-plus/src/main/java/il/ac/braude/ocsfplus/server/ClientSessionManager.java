package il.ac.braude.ocsfplus.server;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import ocsf.server.ConnectionToClient;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe manager for active clients and logical groups (rooms/topics/zones).
 * Supports:
 * - Unicast: sendToClient(clientId / client, msg)
 * - Group / Multicast: sendToGroup(groupName, msg)
 * - Broadcast: broadcast(msg)
 * - Automatic neutralization/cleanup on disconnect or broken socket
 */
public class ClientSessionManager {

    private static final String CLIENT_ID_KEY = "clientId";

    private final AtomicInteger idGenerator = new AtomicInteger(1);
    private final Map<String, ConnectionToClient> clientsById = new ConcurrentHashMap<>();
    private final Map<ConnectionToClient, String> idsByClient = new ConcurrentHashMap<>();
    private final Map<String, Set<ConnectionToClient>> groups = new ConcurrentHashMap<>();

    public String registerClient(ConnectionToClient client) {
        String existing = idsByClient.get(client);
        if (existing != null) {
            return existing;
        }
        String clientId = "CLIENT-" + idGenerator.getAndIncrement();
        clientsById.put(clientId, client);
        idsByClient.put(client, clientId);
        client.setInfo(CLIENT_ID_KEY, clientId);
        return clientId;
    }

    public void joinGroup(String groupName, ConnectionToClient client) {
        if (groupName == null || client == null) {
            return;
        }
        groups.computeIfAbsent(groupName, key -> ConcurrentHashMap.newKeySet()).add(client);
    }

    public void leaveGroup(String groupName, ConnectionToClient client) {
        if (groupName == null || client == null) {
            return;
        }
        Set<ConnectionToClient> members = groups.get(groupName);
        if (members != null) {
            members.remove(client);
            if (members.isEmpty()) {
                groups.remove(groupName, members);
            }
        }
    }

    /** Unicast by logical clientId. */
    public boolean sendToClient(String clientId, MessageEnvelope message) {
        ConnectionToClient client = clientsById.get(clientId);
        return client != null && sendToClient(client, message);
    }

    /** Unicast directly to a ConnectionToClient; neutralizes dead clients automatically. */
    public boolean sendToClient(ConnectionToClient client, MessageEnvelope message) {
        if (client == null || message == null) {
            return false;
        }
        try {
            client.sendToClient(message);
            return true;
        } catch (IOException ex) {
            System.err.println("[OCSF+ SESSION] Failed sending to " + getClientId(client) + " -> neutralizing dead client.");
            unregisterClient(client);
            return false;
        }
    }

    /** Group / Multicast delivery: sends ONLY to clients subscribed to groupName. */
    public int sendToGroup(String groupName, MessageEnvelope message) {
        if (groupName == null || message == null) {
            return 0;
        }
        Set<ConnectionToClient> members = groups.get(groupName);
        if (members == null || members.isEmpty()) {
            return 0;
        }
        int delivered = 0;
        for (ConnectionToClient member : members) {
            if (sendToClient(member, message)) {
                delivered++;
            }
        }
        return delivered;
    }

    /** Broadcast delivery: sends to all connected clients. */
    public int broadcast(MessageEnvelope message) {
        int delivered = 0;
        for (ConnectionToClient client : idsByClient.keySet()) {
            if (sendToClient(client, message)) {
                delivered++;
            }
        }
        return delivered;
    }

    /** Removes the client from active maps and EVERY group (cleans empty groups). */
    public void unregisterClient(ConnectionToClient client) {
        if (client == null) {
            return;
        }
        String clientId = idsByClient.remove(client);
        if (clientId != null) {
            clientsById.remove(clientId, client);
        }
        for (Map.Entry<String, Set<ConnectionToClient>> entry : groups.entrySet()) {
            Set<ConnectionToClient> members = entry.getValue();
            members.remove(client);
            if (members.isEmpty()) {
                groups.remove(entry.getKey(), members);
            }
        }
    }

    public String getClientId(ConnectionToClient client) {
        if (client == null) {
            return "UNKNOWN";
        }
        String id = idsByClient.get(client);
        if (id != null) {
            return id;
        }
        Object info = client.getInfo(CLIENT_ID_KEY);
        return info != null ? info.toString() : client.toString();
    }

    public int getConnectedCount() {
        return idsByClient.size();
    }

    public int getGroupSize(String groupName) {
        Set<ConnectionToClient> members = groups.get(groupName);
        return members == null ? 0 : members.size();
    }
}
