package ocsf.server;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Core OCSF AbstractServer class (Java 25 ready).
 * GOLDEN RULE: Do NOT modify this class! Extend il.ac.braude.ocsfplus.server.EnhancedServer instead.
 */
public abstract class AbstractServer implements Runnable {

    private ServerSocket serverSocket = null;
    private Thread connectionListener = null;
    private int port;
    private int timeout = 500;
    private int backlog = 50;
    private final ThreadGroup clientThreadGroup;
    private volatile boolean readyToStop = true;

    public AbstractServer(int port) {
        this.port = port;
        this.clientThreadGroup = new ThreadGroup("ConnectionToClient threads");
    }

    public final void listen() throws IOException {
        if (!isListening()) {
            if (serverSocket == null) {
                serverSocket = new ServerSocket(getPort(), backlog);
            }
            serverSocket.setSoTimeout(timeout);
            readyToStop = false;
            connectionListener = new Thread(this, "OCSF-ServerListener-" + port);
            connectionListener.start();
        }
    }

    public final void stopListening() {
        readyToStop = true;
    }

    public final void close() throws IOException {
        if (serverSocket == null) {
            return;
        }
        stopListening();
        try {
            serverSocket.close();
        } finally {
            Thread[] clientThreads = getClientConnections();
            for (Thread t : clientThreads) {
                if (t instanceof ConnectionToClient) {
                    try {
                        ((ConnectionToClient) t).close();
                    } catch (Exception ignored) {
                    }
                }
            }
            serverSocket = null;
            serverClosed();
        }
    }

    public void sendToAllClients(Object msg) {
        Thread[] clientThreads = getClientConnections();
        for (Thread t : clientThreads) {
            if (t instanceof ConnectionToClient) {
                try {
                    ((ConnectionToClient) t).sendToClient(msg);
                } catch (Exception ignored) {
                }
            }
        }
    }

    public final boolean isListening() {
        return connectionListener != null && connectionListener.isAlive() && !readyToStop;
    }

    public final synchronized Thread[] getClientConnections() {
        Thread[] clientThreads = new Thread[clientThreadGroup.activeCount()];
        clientThreadGroup.enumerate(clientThreads);
        return clientThreads;
    }

    public final int getNumberOfClients() {
        return clientThreadGroup.activeCount();
    }

    public final int getPort() {
        return port;
    }

    public final void setPort(int port) {
        this.port = port;
    }

    public final void setTimeout(int timeout) {
        this.timeout = timeout;
    }

    public final void setBacklog(int backlog) {
        this.backlog = backlog;
    }

    @Override
    public final void run() {
        serverStarted();
        try {
            while (!readyToStop) {
                try {
                    Socket clientSocket = serverSocket.accept();
                    synchronized (this) {
                        if (!readyToStop) {
                            new ConnectionToClient(this.clientThreadGroup, clientSocket, this);
                        } else {
                            clientSocket.close();
                        }
                    }
                } catch (InterruptedIOException ignored) {
                    // Allows periodic readyToStop check
                }
            }
        } catch (IOException exception) {
            if (!readyToStop) {
                listeningException(exception);
            }
        } finally {
            readyToStop = true;
            connectionListener = null;
            serverStopped();
        }
    }

    protected void clientConnected(ConnectionToClient client) {
    }

    protected synchronized void clientDisconnected(ConnectionToClient client) {
    }

    protected synchronized void clientException(ConnectionToClient client, Throwable exception) {
    }

    protected void listeningException(Throwable exception) {
    }

    protected void serverStarted() {
    }

    protected void serverStopped() {
    }

    protected void serverClosed() {
    }

    protected abstract void handleMessageFromClient(Object msg, ConnectionToClient client);

    /**
     * Intentionally NOT synchronized so multiple clients can be served concurrently.
     */
    final void receiveMessageFromClient(Object msg, ConnectionToClient client) {
        this.handleMessageFromClient(msg, client);
    }
}
