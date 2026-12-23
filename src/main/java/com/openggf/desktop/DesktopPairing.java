package com.openggf.desktop;

import com.openggf.isolation.SessionInput;
import com.openggf.isolation.SessionPairing;
import com.openggf.isolation.multiplayer.ContentHash;
import com.openggf.isolation.multiplayer.MultiplayerInvitation;
import com.openggf.isolation.multiplayer.MultiplayerMode;
import com.openggf.isolation.multiplayer.RestrictedMultiplayerClient;
import com.openggf.isolation.multiplayer.RestrictedMultiplayerHost;

import java.io.IOException;
import java.net.InetAddress;
import java.time.Instant;

/** Optional two-controller LAN mode. Invites and approval never cross the worker channel. */
final class DesktopPairing implements SessionPairing {
    private volatile RestrictedMultiplayerHost host;
    private volatile RestrictedMultiplayerClient guest;
    private MultiplayerInvitation pending;
    private boolean closed;

    @Override public synchronized String invite(String profile) throws IOException {
        if (closed || host != null || pending != null) throw new IOException("Pairing unavailable");
        InetAddress local = privateAddress(System.getProperty("openggf.modPairAddress", "127.0.0.1"));
        host = RestrictedMultiplayerHost.builder(ContentHash.parseHex(profile))
                .mode(MultiplayerMode.MIRRORED_INPUT).bindAddress(local).build();
        host.start();
        var invitation = host.createInvitation();
        try { return invitation.toToken(); }
        finally { invitation.destroyKey(); }
    }

    @Override public synchronized String inspect(String profile, String invitation) throws IOException {
        if (closed || host != null || pending != null || invitation == null || invitation.length() > 1024) {
            throw new IOException("Invalid invitation");
        }
        var parsed = MultiplayerInvitation.parseToken(invitation);
        try {
            if (parsed.isExpired(Instant.now()) || parsed.mode() != MultiplayerMode.MIRRORED_INPUT
                    || parsed.port() < 1024 || !parsed.contentHash().equals(ContentHash.parseHex(profile))) {
                throw new IOException("Incompatible invitation");
            }
            String peer = privateAddress(parsed.hostAddress()).getHostAddress() + ":" + parsed.port();
            pending = parsed;
            return peer;
        } finally {
            if (pending != parsed) parsed.destroyKey();
        }
    }

    /** Use a canonical numeric address only. Invitations cannot trigger DNS lookups or public connections. */
    private static InetAddress privateAddress(String host) throws IOException {
        if (!host.matches("[0-9]{1,3}([.][0-9]{1,3}){3}")) throw new IOException("LAN address required");
        String[] parts = host.split("[.]");
        byte[] bytes = new byte[4];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(parts[i]);
        InetAddress ip = InetAddress.getByAddress(bytes);
        if (!host.equals(ip.getHostAddress()) || (!ip.isLoopbackAddress() && !ip.isSiteLocalAddress())) {
            throw new IOException("LAN address required");
        }
        return ip;
    }

    @Override public void connect() throws IOException {
        MultiplayerInvitation invitation;
        RestrictedMultiplayerClient connecting;
        synchronized (this) {
            if (closed || pending == null || guest != null) throw new IOException("No pending invitation");
            invitation = pending;
            connecting = RestrictedMultiplayerClient.builder(invitation, invitation.contentHash()).build();
            guest = connecting;
            pending = null;
        }
        try {
            connecting.connect();
        } finally {
            invitation.destroyKey();
        }
    }

    @Override public boolean needsConsent() { return host != null && host.pendingJoinRequest().isPresent(); }

    @Override public boolean accept() {
        return host != null && host.pendingJoinRequest().map(req -> host.approveJoin(req.requestId())).orElse(false);
    }

    @Override public boolean connected() {
        return host != null ? host.state() == RestrictedMultiplayerHost.HostState.CONNECTED
                : guest != null && guest.state() == RestrictedMultiplayerClient.ClientState.CONNECTED;
    }

    @Override public SessionInput sample(SessionInput local) {
        int first = local.first(), second = 0;
        if (host != null) {
            host.submitHostMask(first);
            second = host.pollSecondPlayerMask();
        } else if (guest != null) {
            guest.submitLocalMask(first);
            second = first;
            first = guest.pollRemoteMask();
        }
        return new SessionInput(first, second, local.rewind(), local.back(), local.x(), local.y(),
                local.pressed(), local.wheel());
    }

    @Override public synchronized void close() {
        closed = true;
        if (pending != null) pending.destroyKey();
        if (host != null) host.close();
        if (guest != null) guest.close();
    }
}
