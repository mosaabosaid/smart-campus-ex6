package il.ac.braude.parking.server;

import il.ac.braude.parking.common.ParkingSpotDTO;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Data Access abstraction (Repository Pattern).
 * Exercise 5: JDBC implementation over MySQL.
 * Exercise 7: Swap to JPA/Hibernate without touching the Server or Client!
 */
public interface ParkingSpotRepository {

    List<ParkingSpotDTO> findByZone(String zoneName) throws SQLException;

    Optional<ParkingSpotDTO> findById(String spotId) throws SQLException;

    Optional<ParkingSpotDTO> reserveSpot(String spotId, String studentId, int expectedVersion) throws SQLException;

    Optional<ParkingSpotDTO> releaseSpot(String spotId, String studentId) throws SQLException;

    void resetAllSpotsForTesting() throws SQLException;
}
