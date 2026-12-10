package il.ac.braude.parking.server;

import il.ac.braude.parking.common.ParkingSpotDTO;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * JDBC implementation of ParkingSpotRepository over MySQL (Completed in Exercise 5).
 * Uses atomic Optimistic Locking (WHERE version = ?) to prevent Race Conditions.
 * In Exercise 7, this class will be replaced by a Hibernate/JPA implementation.
 */
public class JdbcParkingSpotRepository implements ParkingSpotRepository {

    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(
                DatabaseConfig.getUrl(),
                DatabaseConfig.getUser(),
                DatabaseConfig.getPassword()
        );
    }

    @Override
    public List<ParkingSpotDTO> findByZone(String zoneName) throws SQLException {
        String sql = "SELECT spot_id, zone_name, status, reserved_by, version "
                + "FROM parking_spots WHERE zone_name = ? ORDER BY spot_id";
        List<ParkingSpotDTO> spots = new ArrayList<>();
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, zoneName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    spots.add(mapRow(rs));
                }
            }
        }
        return spots;
    }

    @Override
    public Optional<ParkingSpotDTO> findById(String spotId) throws SQLException {
        String sql = "SELECT spot_id, zone_name, status, reserved_by, version "
                + "FROM parking_spots WHERE spot_id = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, spotId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<ParkingSpotDTO> reserveSpot(String spotId, String studentId, int expectedVersion) throws SQLException {
        String optimisticSql = "UPDATE parking_spots "
                + "SET status = 'RESERVED', reserved_by = ?, version = version + 1 "
                + "WHERE spot_id = ? AND status = 'AVAILABLE' AND version = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(optimisticSql)) {
            ps.setString(1, studentId);
            ps.setString(2, spotId);
            ps.setInt(3, expectedVersion);
            int updated = ps.executeUpdate();
            if (updated == 1) {
                return findById(spotId);
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<ParkingSpotDTO> releaseSpot(String spotId, String studentId) throws SQLException {
        String sql = "UPDATE parking_spots "
                + "SET status = 'AVAILABLE', reserved_by = NULL, version = version + 1 "
                + "WHERE spot_id = ? AND status = 'RESERVED' AND reserved_by = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, spotId);
            ps.setString(2, studentId);
            int updated = ps.executeUpdate();
            if (updated == 1) {
                return findById(spotId);
            }
        }
        return Optional.empty();
    }

    @Override
    public void resetAllSpotsForTesting() throws SQLException {
        String sql = "UPDATE parking_spots SET status = 'AVAILABLE', reserved_by = NULL, version = 1";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.executeUpdate();
        }
    }

    private ParkingSpotDTO mapRow(ResultSet rs) throws SQLException {
        return new ParkingSpotDTO(
                rs.getString("spot_id"),
                rs.getString("zone_name"),
                rs.getString("status"),
                rs.getString("reserved_by"),
                rs.getInt("version")
        );
    }
}
