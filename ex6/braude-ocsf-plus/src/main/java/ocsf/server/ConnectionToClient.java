package ocsf.server;

import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Core OCSF ConnectionToClient class (Java 25 ready).
 * GOLDEN RULE: Do NOT modify this class!
 */
public class ConnectionToClient extends Thread {

    private final AbstractServer server;
    private Socket clientSocket;
    private ObjectInputStream input;
    private ObjectOutputStream output;
    private volatile boolean readyToStop;
    private final Map<String, Object> savedInfo = new ConcurrentHashMap<>();

    ConnectionToClient(ThreadGroup group, Socket clientSocket, AbstractServer server) throws IOException {
        super(group, (Runnable) null);
        this.clientSocket = clientSocket;
        this.server = server;

        clientSocket.setSoTimeout(0);
        try {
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
        start();
    }

    public final void sendToClient(Object msg) throws IOException {
        if (clientSocket == null || output == null || readyToStop) {
            throw new SocketException("Socket does not exist or is closed");
        }
        synchronized (output) {
            output.reset();
            output.writeObject(msg);
            output.flush();
        }
    }

    public final void close() throws IOException {
        readyToStop = true;
        try {
            closeAll();
        } finally {
            server.clientDisconnected(this);
        }
    }

    public final InetAddress getInetAddress() {
        return clientSocket == null ? null : clientSocket.getInetAddress();
    }

    @Override
    public String toString() {
        return clientSocket == null
                ? "DisconnectedClient"
                : clientSocket.getInetAddress().getHostName() + " (" + clientSocket.getInetAddress().getHostAddress() + ")";
    }

    public void setInfo(String infoType, Object info) {
        if (info == null) {
            savedInfo.remove(infoType);
        } else {
            savedInfo.put(infoType, info);
        }
    }

    public Object getInfo(String infoType) {
        return savedInfo.get(infoType);
    }

    @Override
    public final void run() {
        server.clientConnected(this);
        try {
            while (!readyToStop) {
                Object msg = input.readObject();
                if (!readyToStop) {
                    server.receiveMessageFromClient(msg, this);
                }
            }
        } catch (EOFException eof) {
            if (!readyToStop) {
                readyToStop = true;
                try {
                    closeAll();
                } catch (IOException ignored) {
                }
                server.clientDisconnected(this);
            }
        } catch (Exception exception) {
            if (!readyToStop) {
                readyToStop = true;
                try {
                    closeAll();
                } catch (IOException ignored) {
                }
                server.clientException(this, exception);
            }
        }
    }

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
