package il.ac.braude.parking.server;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.server.EnhancedServer;
import il.ac.braude.parking.common.MessageType;
import il.ac.braude.parking.common.ParkingSpotDTO;
import il.ac.braude.parking.common.ReleaseSpotRequest;
import il.ac.braude.parking.common.ReserveSpotRequest;
import ocsf.server.ConnectionToClient;

import java.util.List;
import java.util.Optional;

/**
 * Smart Campus Parking Server (Completed in Exercise 5 - ZERO changes needed in Exercise 6!).
 * Demonstrates clean layered decoupling: this server works identically for both ConsoleClientApp
 * and the new JavaFX 25 GUI client without knowing which UI layer connects to it.
 */
public class SmartCampusServer extends EnhancedServer {

    public static final int DEFAULT_PORT = 5555;

    private final ParkingSpotRepository repository;

    public SmartCampusServer(int port, ParkingSpotRepository repository) {
        super(port);
        this.repository = repository;
        registerHandlers();
    }

    private void registerHandlers() {
        registerHandler(MessageType.SUBSCRIBE_ZONE, this::handleSubscribeZone);
        registerHandler(MessageType.RESERVE_SPOT, this::handleReserveSpot);
        registerHandler(MessageType.RELEASE_SPOT, this::handleReleaseSpot);
    }

    private MessageEnvelope handleSubscribeZone(MessageEnvelope request, ConnectionToClient client) throws Exception {
        String zoneName = request.payloadAs(String.class);
        getSessionManager().joinGroup(zoneName, client);
        List<ParkingSpotDTO> spots = repository.findByZone(zoneName);
        return MessageEnvelope.ok(request, MessageEnvelope.serializableList(spots));
    }

    private MessageEnvelope handleReserveSpot(MessageEnvelope request, ConnectionToClient client) throws Exception {
        ReserveSpotRequest req = request.payloadAs(ReserveSpotRequest.class);
        Optional<ParkingSpotDTO> updatedOpt = repository.reserveSpot(
                req.spotId(), req.studentId(), req.expectedVersion()
        );
        if (updatedOpt.isEmpty()) {
            return MessageEnvelope.conflict(request,
                    "Spot " + req.spotId() + " is already reserved or version mismatch (expected v" + req.expectedVersion() + ")");
        }
        ParkingSpotDTO updated = updatedOpt.get();
        getSessionManager().sendToGroup(
                updated.zoneName(),
                MessageEnvelope.push(MessageType.SPOT_UPDATED, updated)
        );
        return MessageEnvelope.ok(request, updated);
    }

    private MessageEnvelope handleReleaseSpot(MessageEnvelope request, ConnectionToClient client) throws Exception {
        ReleaseSpotRequest req = request.payloadAs(ReleaseSpotRequest.class);
        Optional<ParkingSpotDTO> updatedOpt = repository.releaseSpot(req.spotId(), req.studentId());
        if (updatedOpt.isEmpty()) {
            return MessageEnvelope.notFound(request,
                    "Spot " + req.spotId() + " is not currently reserved by " + req.studentId());
        }
        ParkingSpotDTO updated = updatedOpt.get();
        getSessionManager().sendToGroup(
                updated.zoneName(),
                MessageEnvelope.push(MessageType.SPOT_UPDATED, updated)
        );
        return MessageEnvelope.ok(request, updated);
    }

    @Override
    protected void serverStarted() {
        System.out.println("[SERVER] SmartCampusServer is listening on port " + getPort());
    }

    @Override
    protected void serverStopped() {
        System.out.println("[SERVER] SmartCampusServer stopped listening.");
    }

    public static void main(String[] args) {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        ParkingSpotRepository repo = new JdbcParkingSpotRepository();

        try {
            int count = repo.findByZone("ZONE_A").size();
            System.out.println("[DB] Connected to MySQL successfully (ZONE_A spots loaded: " + count + ")");
        } catch (Exception ex) {
            System.err.println("[DB] ERROR: Could not connect to MySQL (" + DatabaseConfig.getUrl() + ")");
            System.err.println("[DB] Check that MySQL is running, sql/schema.sql was executed, and DatabaseConfig password is correct.");
            System.err.println("[DB] Details: " + ex.getMessage());
            return;
        }

        SmartCampusServer server = new SmartCampusServer(port, repo);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.close();
            } catch (Exception ignored) {
            }
        }));

        try {
            server.listen();
        } catch (Exception ex) {
            System.err.println("[SERVER] Failed to start on port " + port + ": " + ex.getMessage());
            System.err.println("[SERVER] Tip: If port is already in use, click Stop (Terminate) on any previous server run!");
        }
    }
}
