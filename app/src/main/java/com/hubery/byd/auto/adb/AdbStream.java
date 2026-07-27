package com.hubery.byd.auto.adb;

import java.io.Closeable;
import java.io.IOException;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicBoolean;

class AdbStream implements Closeable {
    private AdbConnection adbConn;
    private int localId;
    private int remoteId;
    private ByteQueueInputStream readQueue = new ByteQueueInputStream();
    private AtomicBoolean writeReady = new AtomicBoolean(false);
    private boolean isClosed = false;

    public AdbStream(AdbConnection adbConnection, int i10) {
        this.adbConn = adbConnection;
        this.localId = i10;
    }

    public void addPayload(byte[] bArr) {
        this.readQueue.addBytes(bArr);
    }

    @Override // java.io.Closeable, java.lang.AutoCloseable
    public void close() throws IOException {
        synchronized (this) {
            if (this.isClosed) {
                return;
            }
            this.isClosed = true;
            notifyAll();
        }
        try {
            this.adbConn.outputStream.write(AdbProtocol.generateClose(this.localId, this.remoteId));
            this.adbConn.outputStream.flush();
        } catch (IOException e) {
        }
        this.adbConn.msgManager.removeAdbStream(this.localId);
    }

    public ByteQueueInputStream getInputStream() {
        return this.readQueue;
    }

    public int getLocalId() {
        return this.localId;
    }

    public Queue<byte[]> getReadQueue() {
        return this.readQueue.readQueue;
    }

    public boolean isClosed() {
        return this.isClosed;
    }

    public void notifyClose() {
        this.isClosed = true;
        synchronized (this) {
            notifyAll();
        }
    }

    public void readyForWrite() {
        this.writeReady.set(true);
    }

    public void sendReady() throws IOException {
        this.adbConn.outputStream.write(AdbProtocol.generateReady(this.localId, this.remoteId));
        this.adbConn.outputStream.flush();
    }

    public void specialWrite(byte[] bArr) throws IOException {
        synchronized (this) {
            while (!this.isClosed && !this.writeReady.compareAndSet(true, false)) {
                try {
                    wait();
                } catch (InterruptedException e) {
                }
            }
            if (this.isClosed) {
                throw new IOException("Stream closed");
            }
        }
        this.adbConn.outputStream.write(AdbProtocol.generateWrite(this.localId, this.remoteId, bArr));
        this.adbConn.outputStream.write(AdbProtocol.generateWrite(this.localId, this.remoteId, new byte[0]));
        this.adbConn.outputStream.flush();
    }

    public void updateRemoteId(int i10) {
        this.remoteId = i10;
    }

    public void write(String str) throws IOException {
        specialWrite(str.getBytes("UTF-8"));
    }

    public void write(byte[] bArr) throws IOException {
        write(bArr, true);
    }

    public void write(byte[] bArr, boolean z10) throws IOException {
        synchronized (this) {
            while (!this.isClosed && !this.writeReady.compareAndSet(true, false)) {
                try {
                    wait();
                } catch (InterruptedException e) {
                }
            }
            if (this.isClosed) {
                throw new IOException("Stream closed");
            }
        }
        this.adbConn.outputStream.write(AdbProtocol.generateWrite(this.localId, this.remoteId, bArr));
        if (z10) {
            this.adbConn.outputStream.flush();
        }
    }
}
