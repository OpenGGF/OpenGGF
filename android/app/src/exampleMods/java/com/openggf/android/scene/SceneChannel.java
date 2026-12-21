package com.openggf.android.scene;

import android.os.ParcelFileDescriptor;
import android.os.SharedMemory;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import android.system.StructTimeval;
import com.openggf.mods.scene.host.SceneFrameCodec;

import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The only Binder call transfers one socket endpoint and one fixed-size mapping, one way.
 * A dead worker closes its socket. A stuck worker cannot pin a synchronous Binder call.
 * One request owns the scratch mapping until its matching reply, including nested I/O.
 */
final class SceneChannel implements AutoCloseable {
    static final int OPEN = 1, UPDATE = 2, DRAW = 3, FOCUS_LOST = 4, CLOSE = 5;
    static final int DONE = 6, ACK = 7;
    static final int READ = 9, WRITE = 10, LIST = 11, MUSIC = 12, SFX = 13, CLIP = 14, FADE = 15, STOP = 16;
    static final int KEY_CLAIMED = 1, GAME_TITLE = 2, MASTER_TITLE = 4;
    static final String DESCRIPTOR = "com.openggf.android.scene.v1";

    record Message(int sequence, int kind, int argument, int flags, int size) { }

    private final ParcelFileDescriptor socket;
    private final StructPollfd[] poll = {new StructPollfd()};
    private final ByteBuffer header = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN);
    private final ByteBuffer shared;
    private final boolean host;
    private long deadline;

    SceneChannel(ParcelFileDescriptor socket, SharedMemory memory, boolean host) throws ErrnoException {
        check(memory.getSize() == SceneFrameCodec.CAPACITY);
        this.socket = socket;
        this.host = host;
        FileDescriptor fd = socket.getFileDescriptor();
        poll[0].fd = fd;
        poll[0].events = (short) OsConstants.POLLIN;
        if (host) {
            // A host write is a single short header. Bound it even if a faulty peer
            // stops draining its socket. fcntlInt is only public from API 30.
            var timeout = StructTimeval.fromMillis(10);
            Os.setsockoptTimeval(fd, OsConstants.SOL_SOCKET, OsConstants.SO_SNDTIMEO, timeout);
            Os.setsockoptTimeval(fd, OsConstants.SOL_SOCKET, OsConstants.SO_RCVTIMEO, timeout);
        }
        shared = memory.mapReadWrite().order(ByteOrder.LITTLE_ENDIAN);
    }

    static void check(boolean valid) {
        if (!valid) throw new IllegalStateException("Invalid isolated scene message");
    }

    ByteBuffer buffer() {
        shared.clear();
        return shared;
    }

    ByteBuffer payload(int size) {
        check(size >= 0 && size <= shared.capacity());
        shared.clear();
        shared.limit(size);
        return shared;
    }

    void begin(long timeoutMillis) {
        deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
    }

    private int remainingMillis() {
        long left = deadline - System.nanoTime();
        if (left <= 0) throw new IllegalStateException("Isolated scene timed out");
        return (int) ((left + 999_999) / 1_000_000);
    }

    void send(int sequence, int kind, int argument, int flags, int size) {
        if (host) remainingMillis();
        header.clear();
        header.putInt(sequence).putInt(kind).putInt(argument).putInt(flags).putInt(size);
        try {
            // A blocked or short write ends the visit.
            int written = Os.write(socket.getFileDescriptor(), header.array(), 0, header.capacity());
            check(written == header.capacity());
        } catch (ErrnoException | IOException failure) {
            throw new IllegalStateException("Cannot send to isolated scene", failure);
        }
    }

    Message receive(int expected) {
        try {
            int offset = 0;
            while (offset < header.capacity()) {
                if (host && Os.poll(poll, remainingMillis()) == 0) {
                    throw new IllegalStateException("Isolated scene timed out");
                }
                int read = Os.read(socket.getFileDescriptor(), header.array(), offset, header.capacity() - offset);
                if (read <= 0) throw new IllegalStateException("Isolated scene disconnected");
                offset += read;
            }
        } catch (ErrnoException | IOException failure) {
            throw new IllegalStateException("Cannot receive from isolated scene", failure);
        }
        if (host) remainingMillis();
        // Os.read filled the backing array. It does not advance the buffer's position.
        header.clear();
        Message result = new Message(header.getInt(), header.getInt(), header.getInt(),
                header.getInt(), header.getInt());
        check(result.sequence() == expected && result.size() >= 0 && result.size() <= shared.capacity());
        return result;
    }

    @Override public void close() throws IOException {
        SharedMemory.unmap(shared);
        socket.close();
    }
}
