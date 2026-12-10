# Smart Campus Parking - Exercise 6 Submission

## Team Details
* **Student 1:** [nati tehaok] | [207785825]
* **Student 2:** [Mosa Abo Said] | [212761282]
* **GitHub Repository:** [https://github.com/your-username/smart-campus-parking-ex6]
* **Course:** 61756 - Software Engineering Methods, Braude College of Engineering, Karmiel

## 4-Layer System Architecture
* **Layer 1 (`ocsf.*`) + Layer 2 (`braude-ocsf-plus`):** Standalone reusable communication framework (untouched from Ex5).
* **Layer 3 (`parking-common` + `parking-server`):** Immutable `Serializable` DTO records and solved MySQL Optimistic Locking server (untouched from Ex5).
* **Layer 3 (`parking-client` -> `ParkingClientService`):** Decoupled async client gateway exposing `CompletableFuture` methods (`subscribeZoneAsync`, `reserveSpotAsync`, `releaseSpotAsync`) with zero MySQL and zero JavaFX imports.
* **Layer 4 (`parking-client` -> `il.ac.braude.parking.client.ui`):** Modern JavaFX 25 GUI styled with AtlantaFX 3.0.0 (`PrimerLight` / `PrimerDark`), designed with Gluon Scene Builder 25 (`parking-board.fxml`), enforcing strict ECB separation and `Platform.runLater(...)` thread safety.

## Build & Run Instructions
1. Execute `ex6/sql/schema.sql` on MySQL 8.0+ (port `3306`) to initialize `smart_campus_parking.parking_spots`.
2. Open `ex6/pom.xml` in IntelliJ IDEA Ultimate (BellSoft Liberica Full JDK 25, Language level `SDK default` / `25`) and click **Sync All Maven Projects** (`Ctrl + Shift + O`).
3. Run JUnit 5 suites: `OcsfPlusFrameworkTest` (1/1), `ParkingServerIntegrationTest` (5/5), `ParkingClientServiceTest` (2/2), and `ParkingBoardControllerTest` (5/5).
4. Live multi-window demo (`Run -> Run...`): Start `1. SmartCampusServer (Port 5555)`, then launch `2. JavaFX Client - Student 1 (S-1001)` and `3. JavaFX Client - Student 2 (S-2002)` (plus optional `4. Legacy ConsoleClient` for CLI + GUI interoperability).

## Thread Safety & AI Verification Summary
* **Non-Blocking UI (`TODO 1 & 2`):** Replaced blocking network calls with `CompletableFuture` chains so the JavaFX Application Thread remains responsive.
* **Thread Confinement (`TODO 3`):** Wrapped `onSpotUpdated` live pushes in `Platform.runLater(...)`, verified empirically via `Platform.isFxApplicationThread()` in `test03`.
* **Conflict UX & Clean Shutdown (`TODO 4`):** Handled `ResponseStatus.CONFLICT` with user-visible feedback + quiet table reload, and wired `onWindowClose()` to `service.disconnect()`.
* **AI Workflows:** Used AI for JavaFX thread-safety review (`TODO 3`) and to generate the server-crash UI resilience test (`test05`).

## Verification Checklist
- [ ] `OcsfPlusFrameworkTest` (1/1) - PASSED
- [ ] `ParkingServerIntegrationTest` (5/5) - PASSED
- [ ] `ParkingClientServiceTest` (2/2) - PASSED
- [ ] `ParkingBoardControllerTest` (5/5, including AI-generated `test05`) - PASSED
