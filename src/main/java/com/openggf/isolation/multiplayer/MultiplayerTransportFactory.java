package com.openggf.isolation.multiplayer;

import javax.net.ServerSocketFactory;
import javax.net.SocketFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Objects;

/**
 * Host-supplied socket transport factory for restricted multiplayer.
 *
 * <p>All sessions always run mutual HMAC-SHA256 authentication and AES-256-GCM authenticated
 * encryption above the transport layer. Hosts may additionally wrap transport sockets in pinned
 * TLS (via {@link #pinnedTls} or {@link #custom}) for defense-in-depth.
 */
public final class MultiplayerTransportFactory {
    private static final int SERVER_BACKLOG = 4;

    private final ServerSocketFactory serverSocketFactory;
    private final SocketFactory socketFactory;
    private final String[] enabledTlsProtocols;
    private final String[] enabledTlsCipherSuites;
    private final boolean requireTlsClientAuth;

    private MultiplayerTransportFactory(
            ServerSocketFactory serverSocketFactory,
            SocketFactory socketFactory,
            String[] enabledTlsProtocols,
            String[] enabledTlsCipherSuites,
            boolean requireTlsClientAuth) {
        this.serverSocketFactory = Objects.requireNonNull(serverSocketFactory, "serverSocketFactory");
        this.socketFactory = Objects.requireNonNull(socketFactory, "socketFactory");
        this.enabledTlsProtocols = enabledTlsProtocols != null ? enabledTlsProtocols.clone() : null;
        this.enabledTlsCipherSuites = enabledTlsCipherSuites != null ? enabledTlsCipherSuites.clone() : null;
        this.requireTlsClientAuth = requireTlsClientAuth;
    }

    /**
     * Standard TCP transport relying on the mandatory pre-paired HMAC/HKDF/AES-256-GCM
     * authenticated encryption layer.
     */
    public static MultiplayerTransportFactory plainTcp() {
        return new MultiplayerTransportFactory(
                ServerSocketFactory.getDefault(),
                SocketFactory.getDefault(),
                null,
                null,
                false);
    }

    /**
     * Custom host-supplied socket factories (for example, pinned TLS {@code SSLServerSocketFactory}
     * and {@code SSLSocketFactory} or custom loopback transports).
     */
    public static MultiplayerTransportFactory custom(
            ServerSocketFactory serverSocketFactory,
            SocketFactory socketFactory) {
        return new MultiplayerTransportFactory(
                serverSocketFactory,
                socketFactory,
                null,
                null,
                false);
    }

    /**
     * Wraps a host-configured pinned {@link SSLContext} (trust/key managers owned by the host)
     * with explicit TLS protocol constraints.
     */
    public static MultiplayerTransportFactory pinnedTls(
            SSLContext sslContext,
            String[] enabledProtocols,
            String[] enabledCipherSuites,
            boolean requireClientAuth) {
        Objects.requireNonNull(sslContext, "sslContext");
        String[] protocols = (enabledProtocols == null || enabledProtocols.length == 0)
                ? new String[] { "TLSv1.3" }
                : enabledProtocols.clone();
        return new MultiplayerTransportFactory(
                sslContext.getServerSocketFactory(),
                sslContext.getSocketFactory(),
                protocols,
                enabledCipherSuites != null && enabledCipherSuites.length > 0 ? enabledCipherSuites.clone() : null,
                requireClientAuth);
    }

    ServerSocket bindServerSocket(InetAddress bindAddress, int port) throws IOException {
        Objects.requireNonNull(bindAddress, "bindAddress");
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Port out of range: " + port);
        }
        ServerSocket server = serverSocketFactory.createServerSocket();
        try {
            server.setReuseAddress(true);
            if (server instanceof SSLServerSocket sslServer) {
                if (enabledTlsProtocols != null) {
                    sslServer.setEnabledProtocols(enabledTlsProtocols);
                }
                if (enabledTlsCipherSuites != null) {
                    sslServer.setEnabledCipherSuites(enabledTlsCipherSuites);
                }
                if (requireTlsClientAuth) {
                    sslServer.setNeedClientAuth(true);
                }
            }
            server.bind(new InetSocketAddress(bindAddress, port), SERVER_BACKLOG);
            return server;
        } catch (IOException e) {
            closeQuietly(server);
            throw e;
        }
    }

    Socket connectSocket(String host, int port, int connectTimeoutMillis, int initialReadTimeoutMillis)
            throws IOException {
        Objects.requireNonNull(host, "host");
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Port out of range: " + port);
        }
        Socket socket = socketFactory.createSocket();
        try {
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(initialReadTimeoutMillis);
            if (socket instanceof SSLSocket sslSocket) {
                if (enabledTlsProtocols != null) {
                    sslSocket.setEnabledProtocols(enabledTlsProtocols);
                }
                if (enabledTlsCipherSuites != null) {
                    sslSocket.setEnabledCipherSuites(enabledTlsCipherSuites);
                }
            }
            socket.connect(new InetSocketAddress(host, port), connectTimeoutMillis);
            if (socket instanceof SSLSocket sslSocket) {
                sslSocket.startHandshake();
            }
            return socket;
        } catch (IOException e) {
            closeQuietly(socket);
            throw e;
        }
    }

    void configureAcceptedSocket(Socket socket, int readTimeoutMillis) throws IOException {
        socket.setTcpNoDelay(true);
        socket.setSoTimeout(readTimeoutMillis);
        if (socket instanceof SSLSocket sslSocket) {
            if (enabledTlsProtocols != null) {
                sslSocket.setEnabledProtocols(enabledTlsProtocols);
            }
            if (enabledTlsCipherSuites != null) {
                sslSocket.setEnabledCipherSuites(enabledTlsCipherSuites);
            }
            sslSocket.startHandshake();
        }
    }

    static void closeQuietly(ServerSocket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // Best-effort cleanup on failure or shutdown.
        }
    }

    static void closeQuietly(Socket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // Best-effort cleanup on failure or shutdown.
        }
    }
}
