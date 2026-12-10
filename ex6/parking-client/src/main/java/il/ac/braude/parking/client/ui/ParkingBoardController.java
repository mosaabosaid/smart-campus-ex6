package il.ac.braude.parking.client.ui;

import atlantafx.base.theme.PrimerDark;
import atlantafx.base.theme.PrimerLight;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.protocol.ResponseStatus;
import il.ac.braude.parking.client.ParkingClientService;
import il.ac.braude.parking.common.ParkingSpotDTO;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Layer 4: JavaFX Boundary Controller (ECB Pattern).
 *
 * Notice what this class DOES and DOES NOT depend on:
 * - Talks ONLY to Layer 3 (ParkingClientService) and Layer 3 DTOs (ParkingSpotDTO).
 * - ZERO socket code, ZERO MySQL imports, ZERO blocking .get() calls on the FX Thread!
 */
public class ParkingBoardController {

    @FXML private TextField studentIdField;
    @FXML private ComboBox<String> zoneComboBox;
    @FXML private Button subscribeButton;
    @FXML private ToggleButton themeToggleButton;
    @FXML private Label connectionBadgeLabel;
    @FXML private Label availableCountLabel;
    @FXML private Label reservedCountLabel;

    @FXML private TableView<ParkingSpotDTO> spotsTable;
    @FXML private TableColumn<ParkingSpotDTO, String> spotIdCol;
    @FXML private TableColumn<ParkingSpotDTO, String> zoneCol;
    @FXML private TableColumn<ParkingSpotDTO, String> statusCol;
    @FXML private TableColumn<ParkingSpotDTO, String> reservedByCol;
    @FXML private TableColumn<ParkingSpotDTO, Integer> versionCol;

    @FXML private Button reserveButton;
    @FXML private Button releaseButton;
    @FXML private ProgressIndicator loadingIndicator;
    @FXML private Label statusLabel;

    private final ObservableList<ParkingSpotDTO> spotItems = FXCollections.observableArrayList();
    private ParkingClientService service;
    private boolean busy = false;
    private boolean connected = false;

    @FXML
    public void initialize() {
        zoneComboBox.setItems(FXCollections.observableArrayList("ZONE_A", "ZONE_EV"));
        zoneComboBox.getSelectionModel().select("ZONE_A");

        // Java 25 Best Practice: Lambda cell value factories for Java records (never PropertyValueFactory!)
        spotIdCol.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().spotId()));
        zoneCol.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().zoneName()));
        statusCol.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().status()));
        reservedByCol.setCellValueFactory(cell -> {
            String owner = cell.getValue().reservedBy();
            return new SimpleStringProperty(owner == null ? "-" : owner);
        });
        versionCol.setCellValueFactory(cell -> new SimpleObjectProperty<>(cell.getValue().version()));

        // Color-coded status cell factory
        statusCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                getStyleClass().removeAll("status-available", "status-reserved");
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item);
                    if ("AVAILABLE".equals(item)) {
                        getStyleClass().add("status-available");
                    } else {
                        getStyleClass().add("status-reserved");
                    }
                }
            }
        });

        spotsTable.setItems(spotItems);
        spotsTable.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) ->
                updateActionButtonsState());

        updateSummaryCounters();
        updateActionButtonsState();
    }

    /**
     * Connects to SmartCampusServer asynchronously so the JavaFX window opens immediately.
     */
    public void initAndConnect(String host, int port, String defaultStudentId) {
        if (defaultStudentId != null && !defaultStudentId.isBlank()) {
            studentIdField.setText(defaultStudentId);
        }
        setBusy(true);
        showInfo("Connecting to " + host + ":" + port + "...");

        ParkingClientService newService = new ParkingClientService(host, port);
        CompletableFuture.runAsync(() -> {
            try {
                newService.connect();
                Platform.runLater(() -> {
                    attachConnectedService(newService, studentIdField.getText());
                    setBusy(false);
                    loadZoneAsync(zoneComboBox.getValue());
                });
            } catch (Exception ex) {
                Platform.runLater(() -> {
                    markDisconnected("Could not connect to " + host + ":" + port + " (" + ex.getMessage() + ")");
                    setBusy(false);
                });
            }
        });
    }

    /**
     * Wires an already-connected ParkingClientService (used both by initAndConnect and JUnit 5 tests).
     */
    void attachConnectedService(ParkingClientService connectedService, String studentId) {
        this.service = connectedService;
        if (studentId != null && !studentId.isBlank()) {
            studentIdField.setText(studentId);
        }
        this.connected = connectedService.isConnected();
        updateConnectionBadge(this.connected);
        updateActionButtonsState();

        wireDisconnectListener();
        wirePushListener();
    }

    private void wireDisconnectListener() {
        service.onDisconnected(reason -> Platform.runLater(() ->
                markDisconnected("Disconnected: " + reason)));
    }

    /**
     * TODO 3: Fix the Cross-Thread JavaFX UI Update Bug!
     *
     * Currently, EnhancedClient invokes the onSpotUpdated listener on the OCSF-ClientReader
     * background thread. Updating ObservableList / Labels directly from a background thread
     * violates JavaFX's single-threaded Scene Graph rule!
     *
     * Fix: Wrap applySpotUpdate(updatedSpot) and the status message inside Platform.runLater(() -> { ... }).
     */
    private void wirePushListener() {
        service.onSpotUpdated(updatedSpot -> Platform.runLater(() -> {
            applySpotUpdate(updatedSpot);
            showInfo("[LIVE PUSH] Spot " + updatedSpot.spotId() + " -> " + updatedSpot.status()
                    + " (v" + updatedSpot.version() + ")");
        }));
    }


    @FXML
    private void onSubscribeClicked() {
        String zone = zoneComboBox.getValue();
        if (zone != null) {
            loadZoneAsync(zone);
        }
    }

    void loadZoneAsync(String zoneName) {
        loadZoneAsync(zoneName, false);
    }

    /** Refreshes the table without erasing an existing CONFLICT status banner. */
    void refreshZoneQuietly(String zoneName) {
        loadZoneAsync(zoneName, true);
    }

    /**
     * TODO 2: Load and subscribe to a parking zone asynchronously (NO blocking .get()!).
     * Steps:
     * 1. Check that service != null && connected; if not, call showError("Not connected to server") and return.
     * 2. Call setBusy(true), and if (!preserveStatus) call showInfo("Subscribing to " + zoneName + "...").
     * 3. Call service.subscribeZoneAsync(zoneName):
     *    - .thenAccept(spots -> Platform.runLater(() -> {
     *          spotItems.setAll(spots);
     *          updateSummaryCounters();
     *          if (!preserveStatus) {
     *              showInfo("Subscribed to " + zoneName + " (" + spots.size() + " spots loaded)");
     *          }
     *          setBusy(false);
     *      }))
     *    - .exceptionally(ex -> {
     *          Platform.runLater(() -> {
     *              showError("Failed to subscribe: " + unwrapMessage(ex));
     *              setBusy(false);
     *          });
     *          return null;
     *      });
     */
    void loadZoneAsync(String zoneName, boolean preserveStatus) {
        if (service == null || !connected) {
            showError("Not connected to server");
            return;
        }

        setBusy(true);
        if (!preserveStatus) {
            showInfo("Subscribing to " + zoneName + "...");
        }

        service.subscribeZoneAsync(zoneName)
                .thenAccept(spots -> Platform.runLater(() -> {
                    spotItems.setAll(spots);
                    updateSummaryCounters();
                    if (!preserveStatus) {
                        showInfo("Subscribed to " + zoneName + " (" + spots.size() + " spots loaded)");
                    }
                    setBusy(false);
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> {
                        showError("Failed to subscribe: " + unwrapMessage(ex));
                        setBusy(false);
                    });
                    return null;
                });
    }

    @FXML
    private void onReserveClicked() {
        handleReserveSelected();
    }

    /**
     * TODO 4a (Part 1): Reserve the currently selected parking spot asynchronously.
     * Steps:
     * 1. Read selected = spotsTable.getSelectionModel().getSelectedItem() and studentId = studentIdField.getText().trim();
     *    validate service != null && connected, selected != null, and !studentId.isEmpty().
     * 2. Call setBusy(true) and invoke service.reserveSpotAsync(selected.spotId(), studentId, selected.version()).
     * 3. In .thenAccept(resp -> Platform.runLater(() -> { ... })):
     *    - Call setBusy(false).
     *    - If resp.isOk():
     *        ParkingSpotDTO updated = resp.payloadAs(ParkingSpotDTO.class);
     *        applySpotUpdate(updated);
     *        showInfo("Reserved " + updated.spotId() + " (v" + updated.version() + ")");
     *    - Else if resp.getStatus() == ResponseStatus.CONFLICT:
     *        showConflict("CONFLICT: " + resp.getErrorMessage() + " - refreshing zone...");
     *        refreshZoneQuietly(zoneComboBox.getValue());
     *    - Else:
     *        showError("Reserve failed [" + resp.getStatus() + "]: " + resp.getErrorMessage());
     * 4. Chain .exceptionally(...) to display errors safely on Platform.runLater and call setBusy(false).
     */
        void handleReserveSelected() {
            ParkingSpotDTO selected = spotsTable.getSelectionModel().getSelectedItem();
            String studentId = studentIdField.getText().trim();

            if (service == null || !connected) {
                showError("Not connected to server");
                return;
            }
            if (selected == null) {
                showError("Please select a parking spot first");
                return;
            }
            if (studentId.isEmpty()) {
                showError("Please enter a Student ID");
                return;
            }

            setBusy(true);
            service.reserveSpotAsync(selected.spotId(), studentId, selected.version())
                    .thenAccept(resp -> Platform.runLater(() -> {
                        setBusy(false);
                        if (resp.isOk()) {
                            ParkingSpotDTO updated = resp.payloadAs(ParkingSpotDTO.class);
                            applySpotUpdate(updated);
                            showInfo("Reserved " + updated.spotId() + " (v" + updated.version() + ")");
                        } else if (resp.getStatus() == ResponseStatus.CONFLICT) {
                            showConflict("CONFLICT: " + resp.getErrorMessage() + " - refreshing zone...");
                            refreshZoneQuietly(zoneComboBox.getValue());
                        } else {
                            showError("Reserve failed [" + resp.getStatus() + "]: " + resp.getErrorMessage());
                        }
                    }))
                    .exceptionally(ex -> {
                        Platform.runLater(() -> {
                            setBusy(false);
                            showError("Reserve failed: " + unwrapMessage(ex));
                        });
                        return null;
                    });
        }


    @FXML
    private void onReleaseClicked() {
        handleReleaseSelected();
    }

    /**
     * TODO 4a (Part 2): Release the currently selected parking spot asynchronously.
     * Steps:
     * 1. Read selected = spotsTable.getSelectionModel().getSelectedItem() and studentId = studentIdField.getText().trim();
     *    validate service != null && connected, selected != null, and !studentId.isEmpty().
     * 2. Call setBusy(true) and invoke service.releaseSpotAsync(selected.spotId(), studentId).
     * 3. In .thenAccept(resp -> Platform.runLater(() -> { ... })):
     *    - Call setBusy(false).
     *    - If resp.isOk():
     *        ParkingSpotDTO updated = resp.payloadAs(ParkingSpotDTO.class);
     *        applySpotUpdate(updated);
     *        showInfo("Released " + updated.spotId() + " (v" + updated.version() + ")");
     *    - Else:
     *        showError("Release failed [" + resp.getStatus() + "]: " + resp.getErrorMessage());
     * 4. Chain .exceptionally(...) to display errors safely on Platform.runLater and call setBusy(false).
     */
    void handleReleaseSelected() {
        ParkingSpotDTO selected = spotsTable.getSelectionModel().getSelectedItem();
        String studentId = studentIdField.getText().trim();

        if (service == null || !connected) {
            showError("Not connected to server");
            return;
        }
        if (selected == null) {
            showError("Please select a parking spot first");
            return;
        }
        if (studentId.isEmpty()) {
            showError("Please enter a Student ID");
            return;
        }

        setBusy(true);
        service.releaseSpotAsync(selected.spotId(), studentId)
                .thenAccept(resp -> Platform.runLater(() -> {
                    setBusy(false);
                    if (resp.isOk()) {
                        ParkingSpotDTO updated = resp.payloadAs(ParkingSpotDTO.class);
                        applySpotUpdate(updated);
                        showInfo("Released " + updated.spotId() + " (v" + updated.version() + ")");
                    } else {
                        showError("Release failed [" + resp.getStatus() + "]: " + resp.getErrorMessage());
                    }
                }))
                .exceptionally(ex -> {
                    Platform.runLater(() -> {
                        setBusy(false);
                        showError("Release failed: " + unwrapMessage(ex));
                    });
                    return null;
                });
    }

    @FXML
    private void onToggleThemeClicked() {
        if (themeToggleButton.isSelected()) {
            Application.setUserAgentStylesheet(new PrimerDark().getUserAgentStylesheet());
            themeToggleButton.setText("Light Theme");
        } else {
            Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());
            themeToggleButton.setText("Dark Theme");
        }
    }

    /**
     * TODO 4b: Perform a clean client-side disconnect when the JavaFX window closes.
     * Hint: If service != null, call service.disconnect() so the server removes this client
     *       immediately from all zone groups in ClientSessionManager.
     */
    public void onWindowClose() {
        if (service != null) {
            service.disconnect();
        }
    }

    // -------------------------------------------------------------------------
    // UI State Helpers (Must be called on JavaFX Application Thread!)
    // -------------------------------------------------------------------------

    void applySpotUpdate(ParkingSpotDTO updated) {
        if (updated == null) {
            return;
        }
        String currentZone = zoneComboBox.getValue();
        if (currentZone != null && !currentZone.equals(updated.zoneName())) {
            return;
        }
        boolean replaced = false;
        for (int i = 0; i < spotItems.size(); i++) {
            if (spotItems.get(i).spotId().equals(updated.spotId())) {
                spotItems.set(i, updated);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            spotItems.add(updated);
        }
        updateSummaryCounters();
        updateActionButtonsState();
    }

    private void updateSummaryCounters() {
        long available = spotItems.stream().filter(s -> "AVAILABLE".equals(s.status())).count();
        long reserved = spotItems.size() - available;
        availableCountLabel.setText("Available: " + available);
        reservedCountLabel.setText("Reserved: " + reserved);
    }

    private void markDisconnected(String message) {
        connected = false;
        updateConnectionBadge(false);
        showError(message);
        updateActionButtonsState();
    }

    private void updateConnectionBadge(boolean isConnected) {
        connectionBadgeLabel.getStyleClass().removeAll("badge-connected", "badge-disconnected");
        if (isConnected) {
            connectionBadgeLabel.setText("Connected");
            connectionBadgeLabel.getStyleClass().add("badge-connected");
        } else {
            connectionBadgeLabel.setText("Disconnected");
            connectionBadgeLabel.getStyleClass().add("badge-disconnected");
        }
    }

    private void setBusy(boolean isBusy) {
        this.busy = isBusy;
        loadingIndicator.setVisible(isBusy);
        subscribeButton.setDisable(isBusy || !connected);
        updateActionButtonsState();
    }

    private void updateActionButtonsState() {
        boolean hasSelection = spotsTable.getSelectionModel().getSelectedItem() != null;
        boolean disabled = busy || !connected || !hasSelection;
        reserveButton.setDisable(disabled);
        releaseButton.setDisable(disabled);
        subscribeButton.setDisable(busy || !connected);
    }

    private void showInfo(String text) {
        statusLabel.getStyleClass().removeAll("status-info", "status-conflict", "status-error");
        statusLabel.getStyleClass().add("status-info");
        statusLabel.setText(text);
    }

    private void showConflict(String text) {
        statusLabel.getStyleClass().removeAll("status-info", "status-conflict", "status-error");
        statusLabel.getStyleClass().add("status-conflict");
        statusLabel.setText(text);
    }

    private void showError(String text) {
        statusLabel.getStyleClass().removeAll("status-info", "status-conflict", "status-error");
        statusLabel.getStyleClass().add("status-error");
        statusLabel.setText(text);
    }

    private String unwrapMessage(Throwable ex) {
        Throwable cause = ex;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
    }

    // -------------------------------------------------------------------------
    // Package-private accessors for clean JUnit 5 verification
    // -------------------------------------------------------------------------

    ObservableList<ParkingSpotDTO> getSpotItems() {
        return spotItems;
    }

    String getStatusText() {
        return statusLabel.getText();
    }

    String getConnectionBadgeText() {
        return connectionBadgeLabel.getText();
    }

    boolean isReserveButtonDisabled() {
        return reserveButton.isDisabled();
    }

    boolean isReleaseButtonDisabled() {
        return releaseButton.isDisabled();
    }

    void selectSpotById(String spotId) {
        for (int i = 0; i < spotItems.size(); i++) {
            if (spotItems.get(i).spotId().equals(spotId)) {
                spotsTable.getSelectionModel().select(i);
                return;
            }
        }
    }

    void setZoneSelection(String zone) {
        zoneComboBox.getSelectionModel().select(zone);
    }
}
