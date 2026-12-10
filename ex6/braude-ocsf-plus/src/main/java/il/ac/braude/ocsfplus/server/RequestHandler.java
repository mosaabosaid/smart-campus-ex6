package il.ac.braude.ocsfplus.server;

import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import ocsf.server.ConnectionToClient;

/**
 * Functional interface for the Command Dispatcher pattern inside EnhancedServer.
 */
@FunctionalInterface
public interface RequestHandler {
    MessageEnvelope handle(MessageEnvelope request, ConnectionToClient client) throws Exception;
}
