package il.ac.braude.parking.client;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.protocol.ResponseStatus;
import il.ac.braude.ocsfplus.server.EnhancedServer;
import il.ac.braude.parking.common.MessageType;
import il.ac.braude.parking.common.ParkingSpotDTO;
import il.ac.braude.parking.common.ReleaseSpotRequest;
import il.ac.braude.parking.common.ReserveSpotRequest;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Isolated Layer 3 tests for parking-client (in-memory stub server - NO MySQL required!).
 * - test01 passes immediately out of the box (completed in Ex5).
 * - test02 turns GREEN after completing TODO 1a & TODO 1b (non-blocking async gateway methods).
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ParkingClientServiceTest {

    @Test
    @Order(1)
    void test01_pushListenerAndCleanDisconnectWork() throws Exception {
        int port = 5568;
        ParkingSpotDTO sample = new ParkingSpotDTO("A-01", "ZONE_A", "AVAILABLE", null, 1);

        EnhancedServer stubServer = new EnhancedServer(port) {
            {
                registerHandler(MessageType.SUBSCRIBE_ZONE, (req, client) -> {
                    getSessionManager().joinGroup(req.payloadAs(String.class), client);
                    return MessageEnvelope.ok(req, MessageEnvelope.serializableList(List.of(sample)));
                });
                registerHandler(MessageType.RESERVE_SPOT, (req, client) -> {
                    ReserveSpotRequest r = req.payloadAs(ReserveSpotRequest.class);
                    ParkingSpotDTO updated = new ParkingSpotDTO(r.spotId(), "ZONE_A", "RESERVED", r.studentId(), 2);
                    getSessionManager().sendToGroup("ZONE_A", MessageEnvelope.push(MessageType.SPOT_UPDATED, updated));
                    return MessageEnvelope.ok(req, updated);
                });
            }
        };

        ParkingClientService service = new ParkingClientService("localhost", port);
        CompletableFuture<ParkingSpotDTO> pushReceived = new CompletableFuture<>();
        service.onSpotUpdated(pushReceived::complete);

        try {
            stubServer.listen();
            Thread.sleep(100);
            service.connect();

            List<ParkingSpotDTO> spots = service.subscribeZone("ZONE_A");
            assertEquals(1, spots.size());

            service.reserveSpot("A-01", "S-3001", 1);
            ParkingSpotDTO pushed = pushReceived.get(3, TimeUnit.SECONDS);
            assertEquals("A-01", pushed.spotId());
            assertEquals("RESERVED", pushed.status());

            service.disconnect();
            assertFalse(service.isConnected(), "disconnect() must close the client connection cleanly");
        } finally {
            service.disconnect();
            stubServer.close();
        }
    }

    @Test
    @Order(2)
    void test02_asyncGatewayMethodsDoNotBlockCallerThread() throws Exception {
        int port = 5571;
        ParkingSpotDTO sample = new ParkingSpotDTO("A-01", "ZONE_A", "AVAILABLE", null, 1);

        EnhancedServer slowStubServer = new EnhancedServer(port) {
            {
                registerHandler(MessageType.SUBSCRIBE_ZONE, (req, client) -> {
                    Thread.sleep(250); // Simulates network / DB latency
                    getSessionManager().joinGroup(req.payloadAs(String.class), client);
                    return MessageEnvelope.ok(req, MessageEnvelope.serializableList(List.of(sample)));
                });
                registerHandler(MessageType.RELEASE_SPOT, (req, client) -> {
                    Thread.sleep(250); // Simulates network / DB latency
                    ReleaseSpotRequest r = req.payloadAs(ReleaseSpotRequest.class);
                    ParkingSpotDTO released = new ParkingSpotDTO(r.spotId(), "ZONE_A", "AVAILABLE", null, 3);
                    return MessageEnvelope.ok(req, released);
                });
            }
        };

        ParkingClientService service = new ParkingClientService("localhost", port);
        try {
            slowStubServer.listen();
            Thread.sleep(100);
            service.connect();

            long startSub = System.currentTimeMillis();
            CompletableFuture<List<ParkingSpotDTO>> subFuture = service.subscribeZoneAsync("ZONE_A");
            long subElapsed = System.currentTimeMillis() - startSub;
            assertTrue(subElapsed < 120,
                    "UI FREEZE DETECTED! subscribeZoneAsync blocked caller thread for " + subElapsed + " ms. Never call .get()!");

            List<ParkingSpotDTO> spots = subFuture.get(3, TimeUnit.SECONDS);
            assertEquals(1, spots.size());
            assertEquals("A-01", spots.get(0).spotId());

            long startRel = System.currentTimeMillis();
            CompletableFuture<MessageEnvelope> relFuture = service.releaseSpotAsync("A-01", "S-1001");
            long relElapsed = System.currentTimeMillis() - startRel;
            assertTrue(relElapsed < 120,
                    "UI FREEZE DETECTED! releaseSpotAsync blocked caller thread for " + relElapsed + " ms. Never call .get()!");

            MessageEnvelope relResp = relFuture.get(3, TimeUnit.SECONDS);
            assertEquals(ResponseStatus.OK, relResp.getStatus());
            assertEquals("AVAILABLE", relResp.payloadAs(ParkingSpotDTO.class).status());
        } finally {
            service.disconnect();
            slowStubServer.close();
        }
    }
}
