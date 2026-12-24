package com.hubery.byd.auto.adb;

import android.app.Application;
import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import java.io.Closeable;
import java.io.File;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class LocalAdbClient {
    private static String TAG = "LocalAdbClient";
    private static volatile AdbConnection connection;
    private static ScheduledExecutorService scheduledExecutorService;
    private static ExecutorService cachedExecutor = Executors.newCachedThreadPool();
    private static List<Process> processes = new ArrayList();
    private static List<AdbStream> streams = new ArrayList();
    private static volatile String mServer = "127.0.0.1:5555";
    
    private static int getAdbPort() {
        try {
            Class<?> clazz = Class.forName("android.os.SystemProperties");
            String port = (String) clazz.getMethod("get", String.class, String.class).invoke(null, "service.adb.tcp.port", "");
            if (port == null || port.trim().isEmpty() || port.equals("-1")) {
                port = (String) clazz.getMethod("get", String.class, String.class).invoke(null, "persist.adb.tcp.port", "5555");
            }
            if (port != null && !port.trim().isEmpty() && !port.equals("-1")) {
                int parsed = Integer.parseInt(port.trim());
                if (parsed > 0 && parsed <= 65535) {
                    return parsed;
                }
            }
        } catch (Exception e) {}
        return 5555;
    }

    public int getResolvedPort() {
        return getAdbPort();
    }

    public boolean isConnected() {
        return connection != null && connection.isFine();
    }
    
    private static Context mContext = null;
    private static LocalAdbClient INSTANCE = new LocalAdbClient();
    private static volatile long LAST_RUNNING_TIME = 0;

    private LocalAdbClient() {
    }

    private int checkAdbStatus() {
        String strExec;
        String strExec2;
        try {
            strExec = exec("echo '1'", 1000);
        } catch (Exception e10) {
            e(e10);
            strExec = null;
        }
        if (!trimEquals("1", strExec)) {
            SystemClock.sleep(2000L);
            try {
                strExec2 = exec("echo '1'", 1000);
            } catch (Exception e11) {
                e(e11);
                strExec2 = null;
            }
            if (!trimEquals("1", strExec2)) {
                boolean zGenerateConnection = false;
                for (int i10 = 0; i10 < 3; i10++) {
                    if (connection != null && connection.isFine()) {
                        try {
                            try {
                                connection.close();
                            } finally {
                                connection = null;
                            }
                        } catch (Exception e12) {
                            e(e12);
                        }
                    }
                    clearProcesses();
                    zGenerateConnection = generateConnection();
                    if (zGenerateConnection) {
                        break;
                    }
                }
                if (!zGenerateConnection) {
                    return -1;
                }
            }
        }
        return 0;
    }

    public static void clearProcesses() {
        try {
            Iterator<Process> it = processes.iterator();
            while (it.hasNext()) {
                it.next().destroy();
            }
            processes.clear();
            Iterator<AdbStream> it2 = streams.iterator();
            while (it2.hasNext()) {
                close(it2.next());
            }
            streams.clear();
        } catch (Throwable th) {
            e(th);
        }
    }

    private static void close(Object... objArr) {
        if (objArr == null || objArr.length < 1) {
            return;
        }
        for (Object obj : objArr) {
            try {
                if (obj instanceof Closeable) {
                    ((Closeable) obj).close();
                }
            } catch (Throwable th) {
                e(th);
            }
        }
    }

    private static void e(String str) {
    }

    private static void e(Throwable th) {
    }

    private static String execAdbCmdWithStatus(String str, int i10) {
        if (connection == null) {
            e(new NullPointerException("[execAdbCmdWithStatus] connection is null"));
            return "";
        }
        try {
            AdbStream adbStreamOpen = connection.open("shell:" + str);
            logcatCmd(adbStreamOpen.getLocalId() + "@shell:" + str);
            streams.add(adbStreamOpen);
            if (i10 == 0) {
                while (!adbStreamOpen.isClosed()) {
                    Thread.sleep(10L);
                }
            } else {
                long jCurrentTimeMillis = System.currentTimeMillis();
                while (!adbStreamOpen.isClosed() && System.currentTimeMillis() - jCurrentTimeMillis < i10) {
                    Thread.sleep(10L);
                }
                if (!adbStreamOpen.isClosed()) {
                    adbStreamOpen.close();
                }
            }
            Queue<byte[]> readQueue = adbStreamOpen.getReadQueue();
            StringBuilder sb = new StringBuilder();
            for (byte[] bArr : readQueue) {
                if (bArr != null) {
                    sb.append(new String(bArr));
                }
            }
            logcatCmd(adbStreamOpen.getLocalId() + "@shell:->" + sb.toString());
            streams.remove(adbStreamOpen);
            return sb.toString();
        } catch (Throwable th) {
            e(th);
            return "";
        }
    }

    public static AdbBase64 getBase64Impl() {
        return new AdbBase64() {
            @Override // com.hubery.byd.auto.adb.AdbBase64
            public String encodeToString(byte[] bArr) {
                return Base64.encodeToString(bArr, 2);
            }
        };
    }

    public static Context getContext() {
        Object objCall = ReflectionHelper.call("android.app.ActivityThread", "currentActivityThread");
        Object objCall2 = ReflectionHelper.call(objCall.getClass(), "getApplication", objCall);
        if (objCall2 == null) {
            objCall2 = ReflectionHelper.call("android.app.AppGlobals", "getInitialApplication");
        }
        if (objCall2 != null) {
            return ((Application) objCall2).getApplicationContext();
        }
        Object objCall3 = ReflectionHelper.call(objCall.getClass(), "getSystemContext", objCall);
        if (objCall3 == null) {
            objCall3 = ReflectionHelper.call(objCall.getClass(), "getSystemUiContext", objCall);
        }
        if (objCall3 != null) {
            return (Context) objCall3;
        }
        return null;
    }

    public static LocalAdbClient getInstance(Context context) {
        mContext = context;
        return INSTANCE;
    }

    private static void i(String str) {
    }

    public static void logcatCmd(String str) {
    }

    private static String retryExecAdb(String str, long j10) {
        try {
            AdbStream adbStreamOpen = connection.open("shell:" + str);
            logcatCmd(adbStreamOpen.getLocalId() + "@shell:" + str);
            streams.add(adbStreamOpen);
            if (j10 == 0) {
                while (!adbStreamOpen.isClosed()) {
                    Thread.sleep(10L);
                }
            } else {
                long jCurrentTimeMillis = System.currentTimeMillis();
                while (!adbStreamOpen.isClosed() && System.currentTimeMillis() - jCurrentTimeMillis < j10) {
                    Thread.sleep(10L);
                }
                if (!adbStreamOpen.isClosed()) {
                    adbStreamOpen.close();
                }
            }
            Queue<byte[]> readQueue = adbStreamOpen.getReadQueue();
            StringBuilder sb = new StringBuilder();
            for (byte[] bArr : readQueue) {
                if (bArr != null) {
                    sb.append(new String(bArr));
                }
            }
            logcatCmd(adbStreamOpen.getLocalId() + "@shell:->" + sb.toString());
            streams.remove(adbStreamOpen);
            return sb.toString();
        } catch (Throwable th) {
            e(th);
            return "";
        }
    }

    private void startAdbStatusCheck() {
        if (scheduledExecutorService == null) {
            scheduledExecutorService = Executors.newSingleThreadScheduledExecutor();
        }
        scheduledExecutorService.schedule(new Runnable() {
            @Override // java.lang.Runnable
            public void run() {
                long jCurrentTimeMillis = System.currentTimeMillis();
                if (jCurrentTimeMillis - LocalAdbClient.LAST_RUNNING_TIME < 14000) {
                    return;
                }
                long unused = LocalAdbClient.LAST_RUNNING_TIME = jCurrentTimeMillis;
                if (LocalAdbClient.this.checkAdbStatus() < 0) {
                    return;
                }
                LocalAdbClient.scheduledExecutorService.schedule(this, 15L, TimeUnit.SECONDS);
            }
        }, 15L, TimeUnit.SECONDS);
    }

    public static String trim(CharSequence charSequence) {
        if (charSequence == null) {
            return null;
        }
        return charSequence.toString().trim();
    }

    public static boolean trimEquals(CharSequence charSequence, CharSequence charSequence2) {
        String strTrim = trim(charSequence);
        String strTrim2 = trim(charSequence2);
        if (strTrim == null && strTrim2 == null) {
            return true;
        }
        if (strTrim == null || strTrim2 == null) {
            return false;
        }
        return strTrim.toString().equals(strTrim2.toString());
    }

    private static void w(String str) {
    }

    public String _execAdbCmd(String str, int i10) {
        if (connection == null) {
            generateConnection();
        }
        try {
            AdbStream adbStreamOpen = connection.open("shell:" + str);
            if (!str.contains("echo")) {
                logcatCmd("命令：" + adbStreamOpen.getLocalId() + "@shell:" + str);
            }
            streams.add(adbStreamOpen);
            if (i10 == 0) {
                while (!adbStreamOpen.isClosed()) {
                    Thread.sleep(10L);
                }
            } else {
                long jCurrentTimeMillis = System.currentTimeMillis();
                while (!adbStreamOpen.isClosed() && System.currentTimeMillis() - jCurrentTimeMillis < i10) {
                    Thread.sleep(10L);
                }
                if (!adbStreamOpen.isClosed()) {
                    adbStreamOpen.close();
                }
            }
            Queue<byte[]> readQueue = adbStreamOpen.getReadQueue();
            StringBuilder sb = new StringBuilder();
            for (byte[] bArr : readQueue) {
                if (bArr != null) {
                    sb.append(new String(bArr));
                }
            }
            if (!str.contains("echo")) {
                logcatCmd("结果：" + adbStreamOpen.getLocalId() + "@shell:->" + sb.toString());
            }
            streams.remove(adbStreamOpen);
            return sb.toString();
        } catch (IllegalStateException e10) {
            e(e10);
            if (connection != null) {
                connection.setFine(false);
            }
            return generateConnection() ? retryExecAdb(str, i10) : "";
        } catch (Throwable th) {
            e(th);
            return "";
        }
    }

    public String exec(String str) {
        return exec(str, 0);
    }

    public String exec(final String str, final int i10) {
        final int finalTimeout = (i10 > 5000 || i10 == 0) ? 5000 : i10;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            return _execAdbCmd(str, finalTimeout);
        }
        try {
            return (String) cachedExecutor.submit(new Callable<String>() {
                @Override // java.util.concurrent.Callable
                public String call() {
                    return LocalAdbClient.this._execAdbCmd(str, finalTimeout);
                }
            }).get();
        } catch (Throwable th) {
            e(th);
            return null;
        }
    }

    public synchronized boolean generateConnection() {
        AdbCrypto adbCryptoGenerateAdbKeyPair;
        if (mContext == null) {
            mContext = getContext();
        }
        if (connection != null && connection.isFine()) {
            return true;
        }
        if (connection != null) {
            try {
                try {
                    connection.close();
                } catch (Exception e) {
                }
            } finally {
                connection = null;
            }
        }
        AdbBase64 base64Impl = getBase64Impl();
        File file = new File(mContext.getFilesDir(), "privKey");
        File file2 = new File(mContext.getFilesDir(), "pubKey");
        if (file.exists() && file2.exists()) {
            try {
                adbCryptoGenerateAdbKeyPair = AdbCrypto.loadAdbKeyPair(base64Impl, file, file2);
            } catch (Throwable th) {
                e(th);
                try {
                    adbCryptoGenerateAdbKeyPair = AdbCrypto.generateAdbKeyPair(base64Impl);
                    file.delete();
                    file2.delete();
                    adbCryptoGenerateAdbKeyPair.saveAdbKeyPair(file, file2);
                } catch (Throwable th2) {
                    e(th2);
                    return false;
                }
            }
        } else {
            try {
                adbCryptoGenerateAdbKeyPair = AdbCrypto.generateAdbKeyPair(base64Impl);
                file.delete();
                file2.delete();
                adbCryptoGenerateAdbKeyPair.saveAdbKeyPair(file, file2);
            } catch (Throwable th3) {
                e(th3);
                return false;
            }
        }
        try {
            int port = getAdbPort();
            mServer = "127.0.0.1:" + port;
            Socket socket = new Socket();
            socket.setReuseAddress(true);
            try {
                socket.connect(new InetSocketAddress("127.0.0.1", port), 2000);
                AdbConnection adbConnectionCreate = AdbConnection.create(socket, adbCryptoGenerateAdbKeyPair);
                adbConnectionCreate.connect(10000L);
                connection = adbConnectionCreate;
                startAdbStatusCheck();
                return true;
            } catch (Throwable th4) {
                e(th4);
                try {
                    socket.close();
                } catch (Throwable th5) {
                    e(th5);
                }
                return false;
            }
        } catch (Throwable th6) {
            e(th6);
            return false;
        }
    }
}
