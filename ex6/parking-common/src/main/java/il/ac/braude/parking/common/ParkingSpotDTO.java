package il.ac.braude.parking.common;

import java.io.Serializable;

/**
 * Pure Serializable DTO representing a parking spot transferred over braude-ocsf-plus.
 */
public record ParkingSpotDTO(
        String spotId,
        String zoneName,
        String status,
        String reservedBy,
        int version
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
