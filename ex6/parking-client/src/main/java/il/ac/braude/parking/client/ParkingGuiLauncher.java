package il.ac.braude.parking.client;

import il.ac.braude.parking.client.ui.ParkingGuiApp;

/**
 * Non-Application entry point for launching the JavaFX 25 GUI smoothly from IntelliJ IDEA
 * (avoids JavaFX module-path launcher pitfalls across environments).
 *
 * Optional args: <host> <port> <studentId>  (defaults: localhost 5555 S-1001)
 */
public final class ParkingGuiLauncher {

    private ParkingGuiLauncher() {
    }

    public static void main(String[] args) {
        ParkingGuiApp.launchApp(args);
    }
}
