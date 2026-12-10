package il.ac.braude.parking.client;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.parking.common.ParkingSpotDTO;

import java.util.List;
import java.util.Scanner;

/**
 * Interactive console boundary inside parking-client.
 * In Exercise 6, this console app is replaced by JavaFX using the EXACT same ParkingClientService!
 *
 * Optional args: <host> <port>  (defaults: localhost 5555)
 */
public class ConsoleClientApp {

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 5555;

        ParkingClientService service = new ParkingClientService(host, port);

        service.onSpotUpdated(spot -> {
            System.out.println("\n>>> [LIVE PUSH] Zone " + spot.zoneName()
                    + " | Spot " + spot.spotId()
                    + " -> " + spot.status()
                    + " (by: " + (spot.reservedBy() == null ? "-" : spot.reservedBy())
                    + ", version=" + spot.version() + ")");
            System.out.print("> ");
        });

        service.onDisconnected(reason ->
                System.out.println("\n[CLIENT] Disconnected from server: " + reason));

        try {
            service.connect();
            System.out.println("[CLIENT] Connected to SmartCampusServer at " + host + ":" + port);
            printHelp();
        } catch (Exception ex) {
            System.err.println("[CLIENT] Could not connect to " + host + ":" + port + " -> " + ex.getMessage());
            return;
        }

        try (Scanner scanner = new Scanner(System.in)) {
            while (service.isConnected()) {
                System.out.print("> ");
                if (!scanner.hasNextLine()) {
                    break;
                }
                String line = scanner.nextLine().trim();
                if (line.isEmpty()) {
                    continue;
                }
                String[] parts = line.split("\\s+");
                String cmd = parts[0].toLowerCase();

                try {
                    switch (cmd) {
                        case "sub" -> handleSub(service, parts);
                        case "reserve" -> handleReserve(service, parts);
                        case "release" -> handleRelease(service, parts);
                        case "help" -> printHelp();
                        case "quit", "exit" -> {
                            service.disconnect();
                            System.out.println("[CLIENT] Bye!");
                            return;
                        }
                        default -> System.out.println("Unknown command. Type 'help' to see available commands.");
                    }
                } catch (Exception ex) {
                    System.err.println("[ERROR] " + ex.getMessage());
                }
            }
        } finally {
            service.disconnect();
        }
    }

    private static void handleSub(ParkingClientService service, String[] parts) throws Exception {
        if (parts.length < 2) {
            System.out.println("Usage: sub <ZONE_A|ZONE_EV>");
            return;
        }
        String zone = parts[1].toUpperCase();
        List<ParkingSpotDTO> spots = service.subscribeZone(zone);
        System.out.println("Subscribed to " + zone + ". Current spots:");
        for (ParkingSpotDTO s : spots) {
            System.out.printf("  %-6s | %-10s | reservedBy=%-8s | version=%d%n",
                    s.spotId(), s.status(), s.reservedBy() == null ? "-" : s.reservedBy(), s.version());
        }
    }

    private static void handleReserve(ParkingClientService service, String[] parts) throws Exception {
        if (parts.length < 4) {
            System.out.println("Usage: reserve <spotId> <studentId> <expectedVersion>  (e.g. reserve A-01 S101 1)");
            return;
        }
        MessageEnvelope resp = service.reserveSpot(
                parts[1].toUpperCase(),
                parts[2],
                Integer.parseInt(parts[3])
        );
        if (resp.isOk()) {
            ParkingSpotDTO spot = resp.payloadAs(ParkingSpotDTO.class);
            System.out.println("SUCCESS! Reserved " + spot.spotId() + " (new version=" + spot.version() + ")");
        } else {
            System.out.println("REJECTED [" + resp.getStatus() + "]: " + resp.getErrorMessage());
        }
    }

    private static void handleRelease(ParkingClientService service, String[] parts) throws Exception {
        if (parts.length < 3) {
            System.out.println("Usage: release <spotId> <studentId>  (e.g. release A-01 S101)");
            return;
        }
        MessageEnvelope resp = service.releaseSpot(parts[1].toUpperCase(), parts[2]);
        if (resp.isOk()) {
            ParkingSpotDTO spot = resp.payloadAs(ParkingSpotDTO.class);
            System.out.println("RELEASED " + spot.spotId() + " (new version=" + spot.version() + ")");
        } else {
            System.out.println("FAILED [" + resp.getStatus() + "]: " + resp.getErrorMessage());
        }
    }

    private static void printHelp() {
        System.out.println("Commands:");
        System.out.println("  sub <ZONE_A|ZONE_EV>                     - Subscribe to a parking zone & list spots");
        System.out.println("  reserve <spotId> <studentId> <version>   - Reserve a spot (e.g. reserve A-01 S101 1)");
        System.out.println("  release <spotId> <studentId>             - Release your spot (e.g. release A-01 S101)");
        System.out.println("  quit                                     - Disconnect cleanly and exit");
    }
}
