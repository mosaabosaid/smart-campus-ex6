package il.ac.braude.ocsfplus;

import il.ac.braude.ocsfplus.client.EnhancedClient;
import il.ac.braude.ocsfplus.protocol.MessageEnvelope;
import il.ac.braude.ocsfplus.protocol.ResponseStatus;
import il.ac.braude.ocsfplus.server.EnhancedServer;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Self-contained sanity tests for the standalone braude-ocsf-plus framework.
 */
class OcsfPlusFrameworkTest {

    enum TestAction { JOIN, ECHO, NOTIFY }

    @Test
    void unicastGroupPushAndAutoDisconnectCleanupWork() throws Exception {
        int port = 5577;
        EnhancedServer server = new EnhancedServer(port) {
            {
                registerHandler(TestAction.JOIN, (req, client) -> {
                    String room = req.payloadAs(String.class);
                    getSessionManager().joinGroup(room, client);
                    return MessageEnvelope.ok(req, "JOINED:" + room);
                });
                registerHandler(TestAction.ECHO, (req, client) -> {
                    String text = req.payloadAs(String.class);
                    getSessionManager().sendToGroup("ROOM_1", MessageEnvelope.push(TestAction.NOTIFY, text));
                    return MessageEnvelope.ok(req, text);
                });
            }
        };

        EnhancedClient c1 = new EnhancedClient("localhost", port);
        EnhancedClient c2 = new EnhancedClient("localhost", port);
        EnhancedClient c3 = new EnhancedClient("localhost", port);

        CompletableFuture<String> c2Push = new CompletableFuture<>();
        AtomicBoolean c3GotWrongPush = new AtomicBoolean(false);
        c2.onPush(TestAction.NOTIFY, env -> c2Push.complete(env.payloadAs(String.class)));
        c3.onPush(TestAction.NOTIFY, env -> c3GotWrongPush.set(true));

        try {
            server.listen();
            Thread.sleep(100);
            c1.connect();
            c2.connect();
            c3.connect();

            assertEquals(ResponseStatus.OK, c1.sendRequestSync(TestAction.JOIN, "ROOM_1", 3).getStatus());
            assertEquals(ResponseStatus.OK, c2.sendRequestSync(TestAction.JOIN, "ROOM_1", 3).getStatus());
            assertEquals(ResponseStatus.OK, c3.sendRequestSync(TestAction.JOIN, "ROOM_2", 3).getStatus());

            MessageEnvelope echoResp = c1.sendRequestSync(TestAction.ECHO, "hello-room", 3);
            assertEquals("hello-room", echoResp.payloadAs(String.class));
            assertEquals("hello-room", c2Push.get(3, TimeUnit.SECONDS));

            Thread.sleep(150);
            assertFalse(c3GotWrongPush.get(), "ROOM_2 client must not receive ROOM_1 push");

            c2.disconnect();
            long deadline = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < deadline && server.getSessionManager().getGroupSize("ROOM_1") != 1) {
                Thread.sleep(40);
            }
            assertEquals(1, server.getSessionManager().getGroupSize("ROOM_1"));
            assertEquals(2, server.getSessionManager().getConnectedCount());
        } finally {
            c1.disconnect();
            c2.disconnect();
            c3.disconnect();
            server.close();
        }
    }
}
