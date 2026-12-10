package ocsf.client;

import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketException;

/**
 * Core OCSF AbstractClient class (Java 25 ready).
 * GOLDEN RULE: Do NOT modify this class! Extend il.ac.braude.ocsfplus.client.EnhancedClient instead.
 */
public abstract class AbstractClient implements Runnable {

    private Socket clientSocket;
    private ObjectOutputStream output;
    private ObjectInputStream input;
    private Thread clientReader;
    private volatile boolean readyToStop = false;
    private String host;
    private int port;

    public AbstractClient(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public final void openConnection() throws IOException {
        if (isConnected()) {
            return;
        }
        try {
            clientSocket = new Socket(host, port);
            output = new ObjectOutputStream(clientSocket.getOutputStream());
            output.flush();
            input = new ObjectInputStream(clientSocket.getInputStream());
        } catch (IOException ex) {
            try {
                closeAll();
            } catch (Exception ignored) {
            }
            throw ex;
        }

        readyToStop = false;
        clientReader = new Thread(this, "OCSF-ClientReader-" + host + ":" + port);
        clientReader.setDaemon(true);
        clientReader.start();
    }

    public final void sendToServer(Object msg) throws IOException {
        if (clientSocket == null || output == null || readyToStop) {
            throw new SocketException("Socket does not exist or is closed");
        }
        synchronized (output) {
            output.reset();
            output.writeObject(msg);
            output.flush();
        }
    }

    public final void closeConnection() throws IOException {
        readyToStop = true;
        try {
            closeAll();
        } finally {
            connectionClosed();
        }
    }

    public final boolean isConnected() {
        return clientReader != null && clientReader.isAlive() && !readyToStop;
    }

    public final int getPort() {
        return port;
    }

    public final void setPort(int port) {
        this.port = port;
    }

    public final String getHost() {
        return host;
    }

    public final void setHost(String host) {
        this.host = host;
    }

    public final InetAddress getInetAddress() {
        return clientSocket != null ? clientSocket.getInetAddress() : null;
    }

    @Override
    public final void run() {
        connectionEstablished();
        try {
            while (!readyToStop) {
                Object msg = input.readObject();
                if (!readyToStop) {
                    handleMessageFromServer(msg);
                }
            }
        } catch (EOFException eof) {
            if (!readyToStop) {
                readyToStop = true;
                try {
                    closeAll();
                } catch (IOException ignored) {
                }
                connectionClosed();
            }
        } catch (Exception exception) {
            if (!readyToStop) {
                readyToStop = true;
                try {
                    closeAll();
                } catch (IOException ignored) {
                }
                connectionException(exception);
            }
        } finally {
            clientReader = null;
        }
    }

    protected void connectionClosed() {
    }

    protected void connectionException(Exception exception) {
    }

    protected void connectionEstablished() {
    }

    protected abstract void handleMessageFromServer(Object msg);

    private void closeAll() throws IOException {
        try {
            if (clientSocket != null) {
                clientSocket.close();
            }
        } finally {
            if (output != null) {
                try { output.close(); } catch (IOException ignored) {}
            }
            if (input != null) {
                try { input.close(); } catch (IOException ignored) {}
            }
            output = null;
            input = null;
            clientSocket = null;
        }
    }
}
