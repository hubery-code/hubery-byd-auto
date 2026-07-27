package com.hubery.byd.auto.adb;

import java.io.InputStream;
import java.util.concurrent.LinkedBlockingQueue;

class ByteQueueInputStream extends InputStream {
    private boolean socketForward = false;
    protected int mark = 0;
    private final Object lock = new Object();
    private final Object addLock = new Object();
    protected final LinkedBlockingQueue<byte[]> readQueue = new LinkedBlockingQueue<>();
    private int pos = 0;
    protected int count = 0;
    private byte[] currentBytes = null;
    private boolean isRunning = true;

    private void pollToAvailable() {
        if (this.pos >= this.count) {
            synchronized (this.lock) {
                while (true) {
                    if (this.pos < this.count) {
                        break;
                    }
                    if (!this.socketForward && this.readQueue.isEmpty()) {
                        this.pos = 0;
                        this.count = 0;
                        return;
                    }
                    try {
                        this.currentBytes = this.readQueue.take();
                    } catch (InterruptedException e10) {
                        e10.printStackTrace();
                    }
                    byte[] bArr = this.currentBytes;
                    if (bArr == null) {
                        this.pos = 0;
                        this.count = 0;
                        break;
                    } else {
                        this.pos = 0;
                        this.count = bArr.length;
                    }
                }
            }
        }
    }

    public void addBytes(byte[] bArr) {
        System.currentTimeMillis();
        this.readQueue.add(bArr);
    }

    @Override // java.io.InputStream
    public int available() {
        return 0;
    }

    @Override // java.io.InputStream, java.io.Closeable, java.lang.AutoCloseable
    public void close() {
        this.isRunning = false;
    }

    public void closeSocketForwardingMode() {
        this.socketForward = false;
    }

    @Override // java.io.InputStream
    public void mark(int i10) {
    }

    @Override // java.io.InputStream
    public boolean markSupported() {
        return false;
    }

    public void openSocketForwardingMode() {
        this.socketForward = true;
    }

    @Override // java.io.InputStream
    public int read() {
        int i10 = -1;
        if (!this.isRunning) {
            return -1;
        }
        synchronized (this.addLock) {
            pollToAvailable();
            int i11 = this.pos;
            if (i11 < this.count) {
                byte[] bArr = this.currentBytes;
                this.pos = i11 + 1;
                i10 = bArr[i11] & 255;
            }
        }
        return i10;
    }

    @Override // java.io.InputStream
    public int read(byte[] bArr, int i10, int i11) {
        if (bArr == null) {
            throw null;
        }
        if (i10 < 0 || i11 < 0 || i11 > bArr.length - i10) {
            throw new IndexOutOfBoundsException();
        }
        int iMin = -1;
        if (!this.isRunning) {
            return -1;
        }
        synchronized (this.addLock) {
            pollToAvailable();
            int i12 = this.count;
            int i13 = this.pos;
            if (i12 - i13 > 0) {
                iMin = Math.min(i12 - i13, i11);
                System.arraycopy(this.currentBytes, this.pos, bArr, i10, iMin);
                this.pos += iMin;
            }
        }
        return iMin;
    }

    @Override // java.io.InputStream
    public void reset() {
    }

    @Override // java.io.InputStream
    public long skip(long j10) {
        long j11;
        synchronized (this.addLock) {
            pollToAvailable();
            int i10 = this.count - this.pos;
            if (j10 < 0) {
                j10 = 0;
            }
            j11 = 0;
            while (j10 > 0 && i10 > 0) {
                long jMin = Math.min(i10, j10);
                this.pos = (int) (((long) this.pos) + jMin);
                j10 -= jMin;
                j11 += jMin;
                pollToAvailable();
                i10 = this.count - this.pos;
            }
        }
        return j11;
    }
}
