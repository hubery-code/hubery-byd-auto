package com.hubery.byd.auto.adb;

import com.hubery.byd.auto.adb.AdbProtocol;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.atomic.AtomicInteger;

class AdbConnection implements Closeable {
    protected boolean connectAttempted;
    protected boolean connected;
    protected AdbCrypto crypto;
    protected InputStream inputStream;
    protected int maxData;
    protected OutputStream outputStream;
    protected boolean sentSignature;
    protected Socket socket;
    protected volatile boolean isFine = true;
    protected volatile boolean stopFlag = false;
    protected AdbMessageManager msgManager = new AdbMessageManager(this);
    protected final AtomicInteger lastLocalId = new AtomicInteger();
    protected Thread connectionThread = createConnectionThread();

    private AdbConnection() {
    }

    public void cleanupStreams() {
        this.msgManager.cleanupStreams();
    }

    public static AdbConnection create(Socket socket, AdbCrypto adbCrypto) throws IOException {
        AdbConnection adbConnection = new AdbConnection();
        adbConnection.crypto = adbCrypto;
        adbConnection.socket = socket;
        adbConnection.inputStream = socket.getInputStream();
        adbConnection.outputStream = socket.getOutputStream();
        socket.setTcpNoDelay(true);
        socket.setSendBufferSize(16384);
        socket.setReceiveBufferSize(65536);
        socket.setTrafficClass(16);
        socket.setPerformancePreferences(0, 2, 1);
        return adbConnection;
    }

    private Thread createConnectionThread() {
        return new Thread(new Runnable() {
            @Override // java.lang.Runnable
            public void run() {
                try {
                    while (!AdbConnection.this.stopFlag && !AdbConnection.this.connectionThread.isInterrupted()) {
                        try {
                            AdbConnection.this.msgManager.pushMessage(AdbProtocol.AdbMessage.parseAdbMessage(AdbConnection.this.inputStream));
                        } catch (Exception unused) {
                        }
                    }
                } finally {
                    AdbConnection.this.stopFlag = false;
                    synchronized (this) {
                        AdbConnection.this.cleanupStreams();
                    }
                }
            }
        });
    }

    @Override // java.io.Closeable, java.lang.AutoCloseable
    public void close() throws IOException {
        if (this.connectionThread == null) {
            return;
        }
        this.socket.close();
        this.connectionThread.interrupt();
        try {
            this.connectionThread.join();
        } catch (InterruptedException unused) {
        }
    }

    public void connect() throws IOException {
        connect(0L);
    }

    public void connect(long j10) throws IOException {
        if (this.connected) {
            throw new IllegalStateException("Already connected");
        }
        this.outputStream.write(AdbProtocol.generateConnect());
        this.outputStream.flush();
        this.connectAttempted = true;
        this.connectionThread.start();
        synchronized (this) {
            if (!this.connected) {
                try {
                    wait(j10);
                } catch (InterruptedException e) {
                }
            }
            if (!this.connected) {
                throw new IOException("Connection failed");
            }
        }
    }

    public int getMaxData() throws IOException {
        if (!this.connectAttempted) {
            throw new IllegalStateException("connect() must be called first");
        }
        synchronized (this) {
            if (!this.connected) {
                try {
                    wait();
                } catch (InterruptedException e) {
                }
            }
            if (!this.connected) {
                throw new IOException("Connection failed");
            }
        }
        return this.maxData;
    }

    public boolean isFine() {
        return this.isFine && this.connectAttempted && this.connected;
    }

    public AdbStream open(String str) throws IOException {
        int i10 = this.lastLocalId.incrementAndGet();
        if (!this.connectAttempted) {
            throw new IllegalStateException("connect() must be called first");
        }
        if (!this.connected) {
            synchronized (this) {
                if (!this.connected) {
                    try {
                        wait();
                    } catch (InterruptedException e) {
                    }
                }
                if (!this.connected) {
                    throw new IOException("Connection failed");
                }
            }
        }
        AdbStream adbStream = new AdbStream(this, i10);
        this.msgManager.addAdbStream(i10, adbStream);
        this.outputStream.write(AdbProtocol.generateOpen(i10, str));
        this.outputStream.flush();
        synchronized (adbStream) {
            try {
                adbStream.wait(5000L);
            } catch (InterruptedException e) {
            }
        }
        return adbStream;
    }

    public synchronized void setFine(boolean z10) {
        this.isFine = z10;
    }
}
