package il.ac.braude.parking.client.ui;

import atlantafx.base.theme.PrimerLight;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.net.URL;
import java.util.List;

/**
 * Layer 4: Modern JavaFX 25 Application Boundary styled with AtlantaFX 3.0.0.
 * Replaces ConsoleClientApp while reusing the EXACT same Layer 1-3 architecture underneath.
 */
public class ParkingGuiApp extends Application {

    private ParkingBoardController controller;

    public static void launchApp(String[] args) {
        launch(ParkingGuiApp.class, args);
    }

    @Override
    public void start(Stage primaryStage) throws Exception {
        // Upgrade default JavaFX look to AtlantaFX 3.0.0 modern PrimerLight theme
        Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());

        List<String> rawArgs = getParameters().getRaw();
        String host = rawArgs.size() > 0 ? rawArgs.get(0) : "localhost";
        int port = rawArgs.size() > 1 ? Integer.parseInt(rawArgs.get(1)) : 5555;
        String studentId = rawArgs.size() > 2 ? rawArgs.get(2) : "S-1001";

        URL fxmlUrl = ParkingGuiApp.class.getResource("/il/ac/braude/parking/client/ui/parking-board.fxml");
        if (fxmlUrl == null) {
            throw new IllegalStateException("Could not find parking-board.fxml on classpath");
        }

        FXMLLoader loader = new FXMLLoader(fxmlUrl);
        Parent root = loader.load();
        controller = loader.getController();

        Scene scene = new Scene(root, 920, 620);
        URL cssUrl = ParkingGuiApp.class.getResource("/il/ac/braude/parking/client/ui/styles.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }

        primaryStage.setTitle("Smart Campus Parking - JavaFX Client (" + studentId + ")");
        primaryStage.setMinWidth(820);
        primaryStage.setMinHeight(540);
        primaryStage.setScene(scene);

        // Ensure clean server-side session cleanup when the user clicks [X]
        primaryStage.setOnCloseRequest(event -> {
            if (controller != null) {
                controller.onWindowClose();
            }
        });

        primaryStage.show();

        // Connect asynchronously so the window opens immediately even if the server is offline
        controller.initAndConnect(host, port, studentId);
    }

    @Override
    public void stop() {
        if (controller != null) {
            controller.onWindowClose();
        }
    }
}
