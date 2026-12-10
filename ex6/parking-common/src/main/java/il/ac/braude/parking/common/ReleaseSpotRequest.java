package il.ac.braude.parking.common;

import java.io.Serializable;

/**
 * Request DTO for releasing a previously reserved parking spot.
 */
public record ReleaseSpotRequest(
        String spotId,
        String studentId
) implements Serializable {
    private static final long serialVersionUID = 1L;
}
