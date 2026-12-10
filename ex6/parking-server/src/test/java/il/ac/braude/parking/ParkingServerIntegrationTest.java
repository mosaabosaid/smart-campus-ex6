package il.ac.braude.parking;

import il.ac.braude.ocsfplus.client.EnhancedClient;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.protocol.ResponseStatus;
import il.ac.braude.parking.common.MessageType;
import il.ac.braude.parking.common.ParkingSpotDTO;
import il.ac.braude.parking.common.ReleaseSpotRequest;
import il.ac.braude.parking.common.ReserveSpotRequest;
import il.ac.braude.parking.server.JdbcParkingSpotRepository;
import il.ac.braude.parking.server.ParkingSpotRepository;
import il.ac.braude.parking.server.SmartCampusServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-End Integration & Concurrency Test Suite (parking-server).
 *
 * Completed Exercise 5 Server Verification Suite (all 5/5 tests pass out of the box in Exercise 6).
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ParkingServerIntegrationTest {

    private static final int TEST_PORT = 5566;
    private static ParkingSpotRepository repository;
    private static SmartCampusServer server;

    @BeforeAll
    static void startServer() throws Exception {
        repository = new JdbcParkingSpotRepository();
        server = new SmartCampusServer(TEST_PORT, repository);
        server.listen();
        Thread.sleep(150);
    }

    @BeforeEach
    void resetDatabase() throws Exception {
        repository.resetAllSpotsForTesting();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    @Order(1)
    @SuppressWarnings("unchecked")
    void test01_subscribeZoneWorksOutOfTheBox() throws Exception {
        EnhancedClient client = new EnhancedClient("localhost", TEST_PORT);
        try {
            client.connect();
            MessageEnvelope response = client.sendRequestSync(MessageType.SUBSCRIBE_ZONE, "ZONE_A", 5);

            assertEquals(ResponseStatus.OK, response.getStatus(), "SUBSCRIBE_ZONE should succeed");
            ArrayList<ParkingSpotDTO> spots = response.payloadAs(ArrayList.class);
            assertNotNull(spots);
            assertEquals(3, spots.size(), "ZONE_A should contain 3 spots (A-01, A-02, A-03)");
            assertEquals("A-01", spots.get(0).spotId());
            assertEquals(1, spots.get(0).version());
        } finally {
            client.disconnect();
        }
    }

    @Test
    @Order(2)
    void test02_reserveAndReleaseSpotFlow() throws Exception {
        EnhancedClient client = new EnhancedClient("localhost", TEST_PORT);
        try {
            client.connect();

            MessageEnvelope reserveResp = client.sendRequestSync(
                    MessageType.RESERVE_SPOT,
                    new ReserveSpotRequest("A-01", "S-1001", 1),
                    5
            );
            assertEquals(ResponseStatus.OK, reserveResp.getStatus(),
                    "RESERVE_SPOT should return OK. Actual error: " + reserveResp.getErrorMessage());
            ParkingSpotDTO reserved = reserveResp.payloadAs(ParkingSpotDTO.class);
            assertEquals("RESERVED", reserved.status());
            assertEquals("S-1001", reserved.reservedBy());
            assertEquals(2, reserved.version(), "Version must increment from 1 to 2");

            MessageEnvelope releaseResp = client.sendRequestSync(
                    MessageType.RELEASE_SPOT,
                    new ReleaseSpotRequest("A-01", "S-1001"),
                    5
            );
            assertEquals(ResponseStatus.OK, releaseResp.getStatus(),
                    "RELEASE_SPOT should return OK. Actual error: " + releaseResp.getErrorMessage());
            ParkingSpotDTO released = releaseResp.payloadAs(ParkingSpotDTO.class);
            assertEquals("AVAILABLE", released.status());
            assertEquals(3, released.version(), "Version must increment from 2 to 3");
        } finally {
            client.disconnect();
        }
    }

    @Test
    @Order(3)
    void test03_groupPushAndAutoDisconnectCleanup() throws Exception {
        EnhancedClient zoneAClient1 = new EnhancedClient("localhost", TEST_PORT);
        EnhancedClient zoneAClient2 = new EnhancedClient("localhost", TEST_PORT);
        EnhancedClient zoneEvClient = new EnhancedClient("localhost", TEST_PORT);

        CompletableFuture<ParkingSpotDTO> client2Push = new CompletableFuture<>();
        AtomicBoolean evClientGotWrongPush = new AtomicBoolean(false);

        zoneAClient2.onPush(MessageType.SPOT_UPDATED, env ->
                client2Push.complete(env.payloadAs(ParkingSpotDTO.class)));
        zoneEvClient.onPush(MessageType.SPOT_UPDATED, env ->
                evClientGotWrongPush.set(true));

        try {
            zoneAClient1.connect();
            zoneAClient2.connect();
            zoneEvClient.connect();

            zoneAClient1.sendRequestSync(MessageType.SUBSCRIBE_ZONE, "ZONE_A", 5);
            zoneAClient2.sendRequestSync(MessageType.SUBSCRIBE_ZONE, "ZONE_A", 5);
            zoneEvClient.sendRequestSync(MessageType.SUBSCRIBE_ZONE, "ZONE_EV", 5);

            assertEquals(2, server.getSessionManager().getGroupSize("ZONE_A"));
            assertEquals(1, server.getSessionManager().getGroupSize("ZONE_EV"));

            MessageEnvelope reserveResp = zoneAClient1.sendRequestSync(
                    MessageType.RESERVE_SPOT,
                    new ReserveSpotRequest("A-01", "S-2001", 1),
                    5
            );
            assertEquals(ResponseStatus.OK, reserveResp.getStatus());

            ParkingSpotDTO pushedSpot = client2Push.get(3, TimeUnit.SECONDS);
            assertEquals("A-01", pushedSpot.spotId());
            assertEquals("RESERVED", pushedSpot.status());

            Thread.sleep(200);
            assertFalse(evClientGotWrongPush.get(),
                    "Client subscribed to ZONE_EV must NOT receive ZONE_A updates!");

            zoneAClient2.disconnect();
            assertFalse(zoneAClient2.isConnected(), "Client must be disconnected after disconnect()");

            long deadline = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < deadline
                    && server.getSessionManager().getGroupSize("ZONE_A") != 1) {
                Thread.sleep(50);
            }
            assertEquals(1, server.getSessionManager().getGroupSize("ZONE_A"),
                    "Disconnected client must be removed automatically from ZONE_A group!");
        } finally {
            zoneAClient1.disconnect();
            zoneAClient2.disconnect();
            zoneEvClient.disconnect();
        }
    }

    @Test
    @Order(4)
    void test04_optimisticLockingPreventsRaceCondition() throws Exception {
        int concurrentClients = 10;
        List<EnhancedClient> clients = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(concurrentClients);
        CountDownLatch readyLatch = new CountDownLatch(concurrentClients);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(concurrentClients);

        AtomicInteger okCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);
        AtomicInteger errorCount = new AtomicInteger(0);

        try {
            for (int i = 0; i < concurrentClients; i++) {
                EnhancedClient c = new EnhancedClient("localhost", TEST_PORT);
                c.connect();
                clients.add(c);
            }

            for (int i = 0; i < concurrentClients; i++) {
                final int idx = i;
                final EnhancedClient c = clients.get(i);
                pool.submit(() -> {
                    try {
                        readyLatch.countDown();
                        startGate.await();
                        MessageEnvelope resp = c.sendRequestSync(
                                MessageType.RESERVE_SPOT,
                                new ReserveSpotRequest("A-01", "STUDENT-" + idx, 1),
                                5
                        );
                        if (resp.getStatus() == ResponseStatus.OK) {
                            okCount.incrementAndGet();
                        } else if (resp.getStatus() == ResponseStatus.CONFLICT) {
                            conflictCount.incrementAndGet();
                        } else {
                            errorCount.incrementAndGet();
                        }
                    } catch (Exception ex) {
                        errorCount.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            assertTrue(readyLatch.await(5, TimeUnit.SECONDS), "All clients should be ready");
            startGate.countDown();
            assertTrue(doneLatch.await(15, TimeUnit.SECONDS), "All concurrent requests should finish");

            assertEquals(0, errorCount.get(), "No unexpected errors should occur");
            assertEquals(1, okCount.get(),
                    "RACE CONDITION DETECTED! Expected exactly 1 winner, but " + okCount.get() + " clients succeeded!");
            assertEquals(concurrentClients - 1, conflictCount.get(),
                    "All remaining 9 clients must receive ResponseStatus.CONFLICT");

            Optional<ParkingSpotDTO> finalSpot = repository.findById("A-01");
            assertTrue(finalSpot.isPresent());
            assertEquals("RESERVED", finalSpot.get().status());
            assertEquals(2, finalSpot.get().version(),
                    "Spot version in MySQL must be incremented exactly once (1 -> 2)");
        } finally {
            pool.shutdownNow();
            for (EnhancedClient c : clients) {
                c.disconnect();
            }
        }
    }
    @Test
    @Order(5)
    void test05_unauthorizedStudentCannotReleaseOthersSpot() throws Exception {
        EnhancedClient ownerClient = new EnhancedClient("localhost", TEST_PORT);
        EnhancedClient intruderClient = new EnhancedClient("localhost", TEST_PORT);
        try {
            ownerClient.connect();
            intruderClient.connect();

            MessageEnvelope reserveResp = ownerClient.sendRequestSync(
                    MessageType.RESERVE_SPOT,
                    new ReserveSpotRequest("A-01", "S-1001", 1),
                    5
            );
            assertEquals(ResponseStatus.OK, reserveResp.getStatus());

            MessageEnvelope releaseResp = intruderClient.sendRequestSync(
                    MessageType.RELEASE_SPOT,
                    new ReleaseSpotRequest("A-01", "S-2002"),
                    5
            );
            assertEquals(ResponseStatus.NOT_FOUND, releaseResp.getStatus(),
                    "Another student must NOT be able to release S-1001's reservation");

            Optional<ParkingSpotDTO> spot = repository.findById("A-01");
            assertTrue(spot.isPresent());
            assertEquals("RESERVED", spot.get().status());
            assertEquals("S-1001", spot.get().reservedBy());
        } finally {
            ownerClient.disconnect();
            intruderClient.disconnect();
        }
    }
}
