package com.hubery.byd.auto.adb;

import com.hubery.byd.auto.adb.AdbProtocol;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

class AdbMessageManager {
    private AdbConnection conn;
    private ExecutorService executorService;
    private final ConcurrentMap<Integer, AdbStream> openStreams = new ConcurrentHashMap<>();
    private LinkedBlockingQueue<AdbProtocol.AdbMessage> msgQueue = new LinkedBlockingQueue<>();

    public AdbMessageManager(AdbConnection adbConnection) {
        this(adbConnection, true);
    }

    AdbMessageManager(AdbConnection adbConnection, boolean startMessageHandlers) {
        this.conn = adbConnection;
        ThreadPoolExecutor threadPoolExecutor = new ThreadPoolExecutor(5, Integer.MAX_VALUE, 0L, TimeUnit.MILLISECONDS, new SynchronousQueue());
        this.executorService = threadPoolExecutor;
        if (startMessageHandlers) {
            threadPoolExecutor.execute(getMessageHandler());
            this.executorService.execute(getMessageHandler());
            this.executorService.execute(getMessageHandler());
        }
    }

    private Runnable getMessageHandler() {
        return new Runnable() {
            @Override // java.lang.Runnable
            public void run() {
                while (true) {
                    try {
                        AdbProtocol.AdbMessage adbMessage = (AdbProtocol.AdbMessage) AdbMessageManager.this.msgQueue.poll(5000L, TimeUnit.MILLISECONDS);
                        if (adbMessage != null) {
                            AdbMessageManager.this.processAdbMessage(adbMessage);
                        }
                    } catch (InterruptedException e10) {
                        e10.printStackTrace();
                    }
                }
            }
        };
    }

    public void processAdbMessage(AdbProtocol.AdbMessage adbMessage) {
        AdbStream adbStream;
        byte[] bArrGenerateAuth;
        if (AdbProtocol.validateMessage(adbMessage)) {
            try {
                switch (adbMessage.command) {
                    case AdbProtocol.CMD_CLSE /* 1163086915 */:
                    case AdbProtocol.CMD_WRTE /* 1163154007 */:
                    case AdbProtocol.CMD_OKAY /* 1497451343 */:
                        if (this.conn.connected && (adbStream = this.openStreams.get(Integer.valueOf(adbMessage.arg1))) != null) {
                            synchronized (adbStream) {
                                int i10 = adbMessage.command;
                                if (i10 == 1497451343) {
                                    adbStream.updateRemoteId(adbMessage.arg0);
                                    adbStream.readyForWrite();
                                    adbStream.notify();
                                } else if (i10 == 1163154007) {
                                    adbStream.addPayload(adbMessage.payload);
                                    adbStream.sendReady();
                                } else if (i10 == 1163086915) {
                                    this.openStreams.remove(Integer.valueOf(adbMessage.arg1));
                                    adbStream.notifyClose();
                                }
                            }
                            return;
                        }
                        return;
                    case AdbProtocol.CMD_AUTH /* 1213486401 */:
                        if (adbMessage.arg0 == 1) {
                            AdbConnection adbConnection = this.conn;
                            if (adbConnection.sentSignature) {
                                bArrGenerateAuth = AdbProtocol.generateAuth(3, adbConnection.crypto.getAdbPublicKeyPayload());
                            } else {
                                bArrGenerateAuth = AdbProtocol.generateAuth(2, adbConnection.crypto.signAdbTokenPayload(adbMessage.payload));
                                this.conn.sentSignature = true;
                            }
                            this.conn.outputStream.write(bArrGenerateAuth);
                            this.conn.outputStream.flush();
                            return;
                        }
                        return;
                    case AdbProtocol.CMD_CNXN /* 1314410051 */:
                        synchronized (this.conn) {
                            AdbConnection adbConnection2 = this.conn;
                            adbConnection2.maxData = adbMessage.arg1;
                            adbConnection2.connected = true;
                            adbConnection2.notifyAll();
                        }
                        return;
                    default:
                        return;
                }
            } catch (Exception unused) {
                this.conn.stopFlag = true;
            }
            this.conn.stopFlag = true;
        }
    }

    public void addAdbStream(int i10, AdbStream adbStream) {
        this.openStreams.put(Integer.valueOf(i10), adbStream);
    }

    public void removeAdbStream(int i10) {
        this.openStreams.remove(Integer.valueOf(i10));
    }

    public void cleanupStreams() {
        List<AdbStream> streams = new ArrayList<>(this.openStreams.values());
        for (AdbStream stream : streams) {
            try {
                stream.close();
            } catch (IOException unused) {
            } finally {
                this.openStreams.remove(stream.getLocalId(), stream);
            }
        }
    }

    public void pushMessage(AdbProtocol.AdbMessage adbMessage) {
        this.msgQueue.add(adbMessage);
    }
}
