package il.ac.braude.parking.client;

import il.ac.braude.ocsfplus.client.EnhancedClient;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.parking.common.MessageType;
import il.ac.braude.parking.common.ParkingSpotDTO;
import il.ac.braude.parking.common.ReleaseSpotRequest;
import il.ac.braude.parking.common.ReserveSpotRequest;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Layer 3: Domain Client Gateway built on top of braude-ocsf-plus.
 *
 * Architectural role (ECB Control / Gateway):
 * - ZERO MySQL dependency and ZERO JavaFX imports!
 * - Serves BOTH ConsoleClientApp (Ex5) and the new JavaFX ParkingBoardController (Ex6).
 * - Exposes non-blocking CompletableFuture methods so the JavaFX Application Thread never freezes.
 */
public class ParkingClientService {

    private final EnhancedClient client;

    public ParkingClientService(String host, int port) {
        this.client = new EnhancedClient(host, port);
    }

    public void connect() throws IOException {
        client.connect();
    }

    public boolean isConnected() {
        return client.isConnected();
    }

    // -------------------------------------------------------------------------
    // Synchronous methods (used by ConsoleClientApp - NEVER call on FX Thread!)
    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    public List<ParkingSpotDTO> subscribeZone(String zoneName) throws Exception {
        MessageEnvelope resp = client.sendRequestSync(MessageType.SUBSCRIBE_ZONE, zoneName, 5);
        if (!resp.isOk()) {
            throw new IllegalStateException("Subscribe failed: " + resp.getErrorMessage());
        }
        return resp.payloadAs(ArrayList.class);
    }

    public MessageEnvelope reserveSpot(String spotId, String studentId, int expectedVersion) throws Exception {
        ReserveSpotRequest req = new ReserveSpotRequest(spotId, studentId, expectedVersion);
        return client.sendRequestSync(MessageType.RESERVE_SPOT, req, 5);
    }

    public MessageEnvelope releaseSpot(String spotId, String studentId) throws Exception {
        ReleaseSpotRequest req = new ReleaseSpotRequest(spotId, studentId);
        return client.sendRequestSync(MessageType.RELEASE_SPOT, req, 5);
    }

    // -------------------------------------------------------------------------
    // Asynchronous methods (Layer 4 JavaFX GUI calls ONLY these!)
    // -------------------------------------------------------------------------

    /**
     * Working reference example: non-blocking reservation request returning CompletableFuture.
     */
    public CompletableFuture<MessageEnvelope> reserveSpotAsync(String spotId, String studentId, int expectedVersion) {
        ReserveSpotRequest req = new ReserveSpotRequest(spotId, studentId, expectedVersion);
        return client.sendRequest(MessageType.RESERVE_SPOT, req);
    }

    /**
     * TODO 1a: Implement non-blocking zone subscription for JavaFX.
     * Steps:
     * 1. Call client.sendRequest(MessageType.SUBSCRIBE_ZONE, zoneName).
     * 2. Chain .thenApply(resp -> ...):
     *    - If !resp.isOk(), throw new IllegalStateException("Subscribe failed: " + resp.getErrorMessage()).
     *    - Extract and return List<ParkingSpotDTO> via resp.payloadAs(ArrayList.class).
     * IMPORTANT: Do NOT call .get() or sendRequestSync(...) here — this must return immediately!
     */
    @SuppressWarnings("unchecked")
    public CompletableFuture<List<ParkingSpotDTO>> subscribeZoneAsync(String zoneName) {
        // TODO 1a: Replace stub with non-blocking client.sendRequest(...).thenApply(...)
        return client.sendRequest(MessageType.SUBSCRIBE_ZONE, zoneName)
                .thenApply(resp -> {
                    if (!resp.isOk()) {
                        throw new IllegalStateException("Subscribe failed: " + resp.getErrorMessage());
                    }
                    return (List<ParkingSpotDTO>) resp.payloadAs(ArrayList.class);
                });
    }

    /**
     * TODO 1b: Implement non-blocking spot release for JavaFX.
     * Hint: Create a ReleaseSpotRequest(spotId, studentId) and return
     *       client.sendRequest(MessageType.RELEASE_SPOT, req);
     */
    public CompletableFuture<MessageEnvelope> releaseSpotAsync(String spotId, String studentId) {
        ReleaseSpotRequest req = new ReleaseSpotRequest(spotId, studentId);
        return client.sendRequest(MessageType.RELEASE_SPOT, req);
    }

    // -------------------------------------------------------------------------
    // Lifecycle & Live Server Push (Completed in Exercise 5)
    // -------------------------------------------------------------------------

    public void onSpotUpdated(Consumer<ParkingSpotDTO> listener) {
        client.onPush(MessageType.SPOT_UPDATED, envelope ->
                listener.accept(envelope.payloadAs(ParkingSpotDTO.class)));
    }

    public void onDisconnected(Consumer<String> callback) {
        client.setOnDisconnected(callback);
    }

    public void disconnect() {
        client.disconnect();
    }
}
