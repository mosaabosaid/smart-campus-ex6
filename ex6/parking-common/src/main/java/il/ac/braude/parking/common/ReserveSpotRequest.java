package il.ac.braude.parking.common;

import java.io.Serializable;

/**
 * Request DTO for reserving a parking spot with Optimistic Locking version check.
 */
public record ReserveSpotRequest(
        String spotId,
        String studentId,
        int expectedVersion
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
