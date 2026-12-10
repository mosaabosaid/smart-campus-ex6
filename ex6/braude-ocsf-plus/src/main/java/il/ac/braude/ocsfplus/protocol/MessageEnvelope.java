package il.ac.braude.ocsfplus.protocol;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Objects;
import java.util.UUID;

/**
 * Generic, compile-time-safe protocol envelope for OCSF+ communication.
 *
 * Key guarantees:
 * 1. Compile-time Serializable enforcement on payload (prevents NotSerializableException at runtime).
 * 2. correlationId matches asynchronous responses to requests (essential for JavaFX in Ex6).
 * 3. Unified status & errorMessage fields instead of ad-hoc string parsing.
 * 4. Domain-independent: reuse as-is across Exercises 5-8 and your mini-project.
 */
public final class MessageEnvelope implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String action;
    private final String correlationId;
    private final ResponseStatus status;
    private final Serializable payload;
    private final String errorMessage;

    private MessageEnvelope(String action, String correlationId,
                            ResponseStatus status, Serializable payload, String errorMessage) {
        this.action = Objects.requireNonNull(action, "action must not be null");
        this.correlationId = correlationId;
        this.status = status;
        this.payload = payload;
        this.errorMessage = errorMessage;
    }

    public static MessageEnvelope request(Enum<?> action, Serializable payload) {
        Objects.requireNonNull(action, "action must not be null");
        return new MessageEnvelope(action.name(), UUID.randomUUID().toString(), null, payload, null);
    }

    public static MessageEnvelope ok(MessageEnvelope request, Serializable payload) {
        return new MessageEnvelope(request.action, request.correlationId, ResponseStatus.OK, payload, null);
    }

    public static MessageEnvelope conflict(MessageEnvelope request, String reason) {
        return new MessageEnvelope(request.action, request.correlationId, ResponseStatus.CONFLICT, null, reason);
    }

    public static MessageEnvelope notFound(MessageEnvelope request, String reason) {
        return new MessageEnvelope(request.action, request.correlationId, ResponseStatus.NOT_FOUND, null, reason);
    }

    public static MessageEnvelope badRequest(MessageEnvelope request, String reason) {
        return new MessageEnvelope(request.action, request.correlationId, ResponseStatus.BAD_REQUEST, null, reason);
    }

    public static MessageEnvelope error(MessageEnvelope request, String reason) {
        String act = (request != null) ? request.action : "ERROR";
        String id = (request != null) ? request.correlationId : null;
        return new MessageEnvelope(act, id, ResponseStatus.ERROR, null, reason);
    }

    public static MessageEnvelope push(Enum<?> action, Serializable payload) {
        Objects.requireNonNull(action, "action must not be null");
        return new MessageEnvelope(action.name(), null, ResponseStatus.OK, payload, null);
    }

    /**
     * Safely converts any Collection of Serializable DTOs into a concrete Serializable ArrayList.
     * Prevents sending non-serializable List views or ORM collections (e.g. Hibernate PersistentBag).
     */
    public static <T extends Serializable> ArrayList<T> serializableList(Collection<T> items) {
        return new ArrayList<>(items);
    }

    public String getAction() { return action; }
    public String getCorrelationId() { return correlationId; }
    public ResponseStatus getStatus() { return status; }
    public Serializable getPayload() { return payload; }
    public String getErrorMessage() { return errorMessage; }

    public boolean isAction(Enum<?> expected) {
        return expected != null && expected.name().equals(this.action);
    }

    public boolean isPush() {
        return correlationId == null;
    }

    public boolean isOk() {
        return status == ResponseStatus.OK;
    }

    @SuppressWarnings("unchecked")
    public <T extends Serializable> T payloadAs(Class<T> expectedType) {
        if (payload == null) {
            return null;
        }
        if (!expectedType.isInstance(payload)) {
            throw new IllegalArgumentException(
                    "Expected payload of type " + expectedType.getSimpleName()
                            + " for action " + action
                            + ", but got " + payload.getClass().getSimpleName()
            );
        }
        return (T) payload;
    }

    @Override
    public String toString() {
        return "MessageEnvelope{action='" + action + "', status=" + status
                + ", corrId=" + (correlationId == null ? "PUSH" : correlationId.substring(0, Math.min(8, correlationId.length())))
                + (errorMessage != null ? ", error='" + errorMessage + "'" : "")
                + "}";
    }
}
