package il.ac.braude.parking.client.ui;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.server.EnhancedServer;
import il.ac.braude.parking.client.ParkingClientService;
import il.ac.braude.parking.common.MessageType;
import il.ac.braude.parking.common.ParkingSpotDTO;
import il.ac.braude.parking.common.ReleaseSpotRequest;
import il.ac.braude.parking.common.ReserveSpotRequest;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Layer 4 JavaFX Controller & Threading Verification Suite (uses in-memory stub server - NO MySQL!).
 *
 * Progression guide:
 * - test01 passes IMMEDIATELY out of the box (verifies parking-board.fxml + @FXML wiring + connection).
 * - test02 turns GREEN after completing TODO 1 & TODO 2 (non-blocking zone subscription onto FX Thread).
 * - test03 turns GREEN after completing TODO 3 (fixing cross-thread Live Server Push with Platform.runLater).
 * - test04 turns GREEN after completing TODO 4a & TODO 4b (async reserve/release, CONFLICT feedback, clean close).
 * - test05 (AI-Assisted Edge-Case Test): Add your AI-generated server-disconnect UI test below!
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ParkingBoardControllerTest {

    private static final int TEST_PORT = 5569;
    private static final Map<String, ParkingSpotDTO> IN_MEMORY_SPOTS = new ConcurrentHashMap<>();
    private static EnhancedServer stubServer;

    @BeforeAll
    static void initToolkitAndStubServer() throws Exception {
        CountDownLatch fxLatch = new CountDownLatch(1);
        try {
            Platform.startup(fxLatch::countDown);
        } catch (IllegalStateException alreadyStarted) {
            fxLatch.countDown();
        }
        assertTrue(fxLatch.await(5, TimeUnit.SECONDS), "JavaFX Toolkit failed to start");

        stubServer = createStubServer(TEST_PORT);
        stubServer.listen();
        Thread.sleep(120);
    }

    @BeforeEach
    void resetSpots() {
        IN_MEMORY_SPOTS.clear();
        IN_MEMORY_SPOTS.put("A-01", new ParkingSpotDTO("A-01", "ZONE_A", "AVAILABLE", null, 1));
        IN_MEMORY_SPOTS.put("A-02", new ParkingSpotDTO("A-02", "ZONE_A", "AVAILABLE", null, 1));
        IN_MEMORY_SPOTS.put("A-03", new ParkingSpotDTO("A-03", "ZONE_A", "AVAILABLE", null, 1));
        IN_MEMORY_SPOTS.put("EV-01", new ParkingSpotDTO("EV-01", "ZONE_EV", "AVAILABLE", null, 1));
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (stubServer != null) {
            stubServer.close();
        }
        Platform.exit();
    }

    private static EnhancedServer createStubServer(int port) {
        return new EnhancedServer(port) {
            {
                registerHandler(MessageType.SUBSCRIBE_ZONE, (req, client) -> {
                    Thread.sleep(180); // Realistic latency to expose blocking calls on the FX Thread
                    String zone = req.payloadAs(String.class);
                    getSessionManager().joinGroup(zone, client);
                    List<ParkingSpotDTO> zoneSpots = IN_MEMORY_SPOTS.values().stream()
                            .filter(s -> zone.equals(s.zoneName()))
                            .sorted((a, b) -> a.spotId().compareTo(b.spotId()))
                            .toList();
                    return MessageEnvelope.ok(req, MessageEnvelope.serializableList(zoneSpots));
                });

                registerHandler(MessageType.RESERVE_SPOT, (req, client) -> {
                    ReserveSpotRequest r = req.payloadAs(ReserveSpotRequest.class);
                    synchronized (IN_MEMORY_SPOTS) {
                        ParkingSpotDTO current = IN_MEMORY_SPOTS.get(r.spotId());
                        if (current == null || !"AVAILABLE".equals(current.status())
                                || current.version() != r.expectedVersion()) {
                            return MessageEnvelope.conflict(req,
                                    "Spot " + r.spotId() + " already reserved or stale version");
                        }
                        ParkingSpotDTO updated = new ParkingSpotDTO(
                                current.spotId(), current.zoneName(), "RESERVED", r.studentId(), current.version() + 1);
                        IN_MEMORY_SPOTS.put(updated.spotId(), updated);
                        getSessionManager().sendToGroup(updated.zoneName(),
                                MessageEnvelope.push(MessageType.SPOT_UPDATED, updated));
                        return MessageEnvelope.ok(req, updated);
                    }
                });

                registerHandler(MessageType.RELEASE_SPOT, (req, client) -> {
                    ReleaseSpotRequest r = req.payloadAs(ReleaseSpotRequest.class);
                    synchronized (IN_MEMORY_SPOTS) {
                        ParkingSpotDTO current = IN_MEMORY_SPOTS.get(r.spotId());
                        if (current == null || !"RESERVED".equals(current.status())
                                || !r.studentId().equals(current.reservedBy())) {
                            return MessageEnvelope.notFound(req, "Spot not reserved by " + r.studentId());
                        }
                        ParkingSpotDTO updated = new ParkingSpotDTO(
                                current.spotId(), current.zoneName(), "AVAILABLE", null, current.version() + 1);
                        IN_MEMORY_SPOTS.put(updated.spotId(), updated);
                        getSessionManager().sendToGroup(updated.zoneName(),
                                MessageEnvelope.push(MessageType.SPOT_UPDATED, updated));
                        return MessageEnvelope.ok(req, updated);
                    }
                });
            }
        };
    }

    private <T> T runOnFxThread(Callable<T> action) throws Exception {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(action.call());
            } catch (Throwable t) {
                result.completeExceptionally(t);
            }
        });
        return result.get(5, TimeUnit.SECONDS);
    }

    private ParkingBoardController loadControllerAndConnect(ParkingClientService service, String studentId) throws Exception {
        service.connect();
        return runOnFxThread(() -> {
            URL fxmlUrl = ParkingGuiApp.class.getResource("/il/ac/braude/parking/client/ui/parking-board.fxml");
            assertNotNull(fxmlUrl, "parking-board.fxml must exist on classpath");
            FXMLLoader loader = new FXMLLoader(fxmlUrl);
            Parent root = loader.load();
            assertNotNull(root);
            ParkingBoardController controller = loader.getController();
            assertNotNull(controller, "fx:controller must bind to ParkingBoardController");
            controller.attachConnectedService(service, studentId);
            return controller;
        });
    }

    @Test
    @Order(1)
    void test01_fxmlLoadsAndConnectsOutOfTheBox() throws Exception {
        ParkingClientService service = new ParkingClientService("localhost", TEST_PORT);
        try {
            ParkingBoardController controller = loadControllerAndConnect(service, "S-1001");
            String badge = runOnFxThread(controller::getConnectionBadgeText);
            assertEquals("Connected", badge, "Connection badge should show Connected after attaching service");
            assertTrue(runOnFxThread(controller::isReserveButtonDisabled),
                    "Reserve button should remain disabled until a table row is selected");
        } finally {
            service.disconnect();
        }
    }

    @Test
    @Order(2)
    void test02_subscribeZoneLoadsTableAsynchronouslyOnFxThread() throws Exception {
        ParkingClientService service = new ParkingClientService("localhost", TEST_PORT);
        try {
            ParkingBoardController controller = loadControllerAndConnect(service, "S-1001");

            CountDownLatch loadedLatch = new CountDownLatch(1);
            AtomicBoolean updatedOnFxThread = new AtomicBoolean(false);

            runOnFxThread(() -> {
                controller.getSpotItems().addListener((ListChangeListener<ParkingSpotDTO>) change -> {
                    if (!controller.getSpotItems().isEmpty()) {
                        updatedOnFxThread.set(Platform.isFxApplicationThread());
                        loadedLatch.countDown();
                    }
                });
                long start = System.currentTimeMillis();
                controller.loadZoneAsync("ZONE_A");
                long elapsed = System.currentTimeMillis() - start;
                assertTrue(elapsed < 100,
                        "UI FREEZE DETECTED! loadZoneAsync blocked the JavaFX Application Thread for " + elapsed + " ms!");
                return null;
            });

            assertTrue(loadedLatch.await(3, TimeUnit.SECONDS),
                    "TODO 2: TableView ObservableList should populate with ZONE_A spots asynchronously");
            assertTrue(updatedOnFxThread.get(),
                    "THREADING BUG: ObservableList must be updated inside Platform.runLater(...)!");

            int rowCount = runOnFxThread(() -> controller.getSpotItems().size());
            assertEquals(3, rowCount, "ZONE_A should display 3 spots (A-01, A-02, A-03)");
        } finally {
            service.disconnect();
        }
    }

    @Test
    @Order(3)
    void test03_liveServerPushUpdatesTableSafelyOnFxThread() throws Exception {
        ParkingClientService guiService = new ParkingClientService("localhost", TEST_PORT);
        ParkingClientService otherStudent = new ParkingClientService("localhost", TEST_PORT);
        try {
            ParkingBoardController controller = loadControllerAndConnect(guiService, "S-1001");

            // Load initial ZONE_A spots (either via TODO 2 or directly subscribing if needed)
            List<ParkingSpotDTO> initialSpots = guiService.subscribeZone("ZONE_A");
            runOnFxThread(() -> {
                controller.getSpotItems().setAll(initialSpots);
                return null;
            });

            CountDownLatch pushAppliedLatch = new CountDownLatch(1);
            AtomicBoolean updatedOnFxThread = new AtomicBoolean(false);
            AtomicReference<String> updatingThreadName = new AtomicReference<>("UNKNOWN");

            runOnFxThread(() -> {
                controller.getSpotItems().addListener((ListChangeListener<ParkingSpotDTO>) change -> {
                    updatedOnFxThread.set(Platform.isFxApplicationThread());
                    updatingThreadName.set(Thread.currentThread().getName());
                    pushAppliedLatch.countDown();
                });
                return null;
            });

            // Second student reserves A-01 -> triggers live SPOT_UPDATED push from server to GUI client
            otherStudent.connect();
            otherStudent.reserveSpot("A-01", "S-2002", 1);

            assertTrue(pushAppliedLatch.await(3, TimeUnit.SECONDS),
                    "GUI ObservableList must update when server pushes SPOT_UPDATED");
            assertTrue(updatedOnFxThread.get(),
                    "THREADING BUG DETECTED! ObservableList was modified on thread ["
                            + updatingThreadName.get()
                            + "] instead of the JavaFX Application Thread! Wrap applySpotUpdate(...) in Platform.runLater(...).");

            ParkingSpotDTO updatedA01 = runOnFxThread(() -> controller.getSpotItems().stream()
                    .filter(s -> "A-01".equals(s.spotId())).findFirst().orElseThrow());
            assertEquals("RESERVED", updatedA01.status());
            assertEquals("S-2002", updatedA01.reservedBy());
            assertEquals(2, updatedA01.version());
        } finally {
            otherStudent.disconnect();
            guiService.disconnect();
        }
    }

    @Test
    @Order(4)
    void test04_reserveConflictFeedbackAndCleanWindowClose() throws Exception {
        ParkingClientService guiService = new ParkingClientService("localhost", TEST_PORT);
        ParkingClientService rivalClient = new ParkingClientService("localhost", TEST_PORT);
        try {
            ParkingBoardController controller = loadControllerAndConnect(guiService, "S-1001");

            CountDownLatch loadedLatch = new CountDownLatch(1);
            runOnFxThread(() -> {
                controller.getSpotItems().addListener((ListChangeListener<ParkingSpotDTO>) c -> {
                    if (controller.getSpotItems().size() == 3) {
                        loadedLatch.countDown();
                    }
                });
                controller.loadZoneAsync("ZONE_A");
                return null;
            });
            assertTrue(loadedLatch.await(3, TimeUnit.SECONDS), "Initial ZONE_A load must complete");

            // 1. Reserve A-01 through the JavaFX Controller
            runOnFxThread(() -> {
                controller.selectSpotById("A-01");
                controller.handleReserveSelected();
                return null;
            });

            waitUntil(3000, () -> "RESERVED".equals(runOnFxThread(() -> controller.getSpotItems().get(0).status())));
            assertEquals("S-1001", runOnFxThread(() -> controller.getSpotItems().get(0).reservedBy()));

            // 2. Release A-01 through the JavaFX Controller
            runOnFxThread(() -> {
                controller.selectSpotById("A-01");
                controller.handleReleaseSelected();
                return null;
            });
            waitUntil(3000, () -> "AVAILABLE".equals(runOnFxThread(() -> controller.getSpotItems().get(0).status())));

            // 3. Simulate stale UI state: rival reserves A-02 behind the scenes, GUI still holds stale v1
            rivalClient.connect();
            // Inject stale A-02 (v=1) into GUI table after rival takes it -> must trigger CONFLICT feedback
            rivalClient.reserveSpot("A-02", "S-9999", 1);
            Thread.sleep(150);
            runOnFxThread(() -> {
                controller.applySpotUpdate(new ParkingSpotDTO("A-02", "ZONE_A", "AVAILABLE", null, 1));
                controller.selectSpotById("A-02");
                controller.handleReserveSelected();
                return null;
            });

            waitUntil(3000, () -> runOnFxThread(() -> controller.getStatusText().toUpperCase().contains("CONFLICT")));
            // After conflict refresh, A-02 in the table must reflect S-9999 (v=2)
            waitUntil(3000, () -> "S-9999".equals(runOnFxThread(() -> controller.getSpotItems().stream()
                    .filter(s -> "A-02".equals(s.spotId())).findFirst().orElseThrow().reservedBy())));

            // 4. Clean disconnect on window close (TODO 4b)
            runOnFxThread(() -> {
                controller.onWindowClose();
                return null;
            });
            assertFalse(guiService.isConnected(),
                    "TODO 4b: onWindowClose() must call service.disconnect() to close socket cleanly");
            waitUntil(2000, () -> stubServer.getSessionManager().getGroupSize("ZONE_A") == 0);
        } finally {
            rivalClient.disconnect();
            guiService.disconnect();
        }
    }

    private void waitUntil(long timeoutMs, Callable<Boolean> condition) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (Boolean.TRUE.equals(condition.call())) {
                return;
            }
            Thread.sleep(40);
        }
        assertTrue(Boolean.TRUE.equals(condition.call()), "Condition was not satisfied within " + timeoutMs + " ms");
    }

    // =========================================================================
    // TODO 5 (AI-Assisted Resilience Edge-Case Test — Station 5):
    // Use an AI assistant to generate @Test @Order(5) void test05_serverCrashUpdatesBadgeAndDisablesButtons()
    // Scenario:
    //   1. Start a dedicated temporary EnhancedServer on port 5572.
    //   2. Connect ParkingClientService + load ParkingBoardController via loadControllerAndConnect(...).
    //   3. Abruptly close the temporary server (tempServer.close()).
    //   4. Wait until controller.getConnectionBadgeText() equals "Disconnected",
    //      and assert that controller.isReserveButtonDisabled() and controller.isReleaseButtonDisabled() are true!
    // Paste and run your AI-generated test method right here!
    // =========================================================================
    @Test
    @Order(5)
    void test05_serverCrashUpdatesBadgeAndDisablesButtons() throws Exception {
        EnhancedServer tempServer = createStubServer(5572);
        tempServer.listen();
        Thread.sleep(120);

        ParkingClientService service = new ParkingClientService("localhost", 5572);
        boolean serverClosed = false;
        try {
            ParkingBoardController controller = loadControllerAndConnect(service, "S-1001");

            tempServer.close();
            serverClosed = true;

            waitUntil(3000, () -> runOnFxThread(() ->
                    "Disconnected".equals(controller.getConnectionBadgeText())
                            && controller.isReserveButtonDisabled()
                            && controller.isReleaseButtonDisabled()));
        } finally {
            service.disconnect();
            if (!serverClosed) {
                tempServer.close();
            }
        }
    }
}
