package com.hubery.byd.auto.adb;

import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

class AdbProtocol {
    public static final int ADB_HEADER_LENGTH = 24;
    public static final int AUTH_TYPE_RSA_PUBLIC = 3;
    public static final int AUTH_TYPE_SIGNATURE = 2;
    public static final int AUTH_TYPE_TOKEN = 1;
    public static final int CMD_AUTH = 1213486401;
    public static final int CMD_CLSE = 1163086915;
    public static final int CMD_CNXN = 1314410051;
    public static final int CMD_OKAY = 1497451343;
    public static final int CMD_OPEN = 1313165391;
    public static final int CMD_SYNC = 1129208147;
    public static final int CMD_WRTE = 1163154007;
    public static final int CONNECT_MAXDATA = 4096;
    public static byte[] CONNECT_PAYLOAD = null;
    public static final int CONNECT_VERSION = 16777216;

    public static final class AdbMessage {
        public int arg0;
        public int arg1;
        public int checksum;
        public int command;
        public int magic;
        public byte[] payload;
        public int payloadLength;

        public static AdbMessage parseAdbMessage(InputStream inputStream) throws IOException {
            AdbMessage adbMessage = new AdbMessage();
            ByteBuffer byteBufferOrder = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
            int i10 = 0;
            int i11 = 0;
            do {
                int i12 = inputStream.read(byteBufferOrder.array(), i11, 24 - i11);
                if (i12 < 0) {
                    throw new IOException("Stream closed");
                }
                i11 += i12;
            } while (i11 < 24);
            adbMessage.command = byteBufferOrder.getInt();
            adbMessage.arg0 = byteBufferOrder.getInt();
            adbMessage.arg1 = byteBufferOrder.getInt();
            adbMessage.payloadLength = byteBufferOrder.getInt();
            adbMessage.checksum = byteBufferOrder.getInt();
            adbMessage.magic = byteBufferOrder.getInt();
            int i13 = adbMessage.payloadLength;
            if (i13 != 0) {
                adbMessage.payload = new byte[i13];
                do {
                    int i14 = inputStream.read(adbMessage.payload, i10, adbMessage.payloadLength - i10);
                    if (i14 < 0) {
                        throw new IOException("Stream closed");
                    }
                    i10 += i14;
                } while (i10 < adbMessage.payloadLength);
            }
            return adbMessage;
        }
    }

    static {
        try {
            CONNECT_PAYLOAD = "host::\u0000".getBytes("UTF-8");
        } catch (UnsupportedEncodingException unused) {
        }
    }

    public static byte[] generateAuth(int i10, byte[] bArr) {
        return generateMessage(CMD_AUTH, i10, 0, bArr);
    }

    public static byte[] generateClose(int i10, int i11) {
        return generateMessage(CMD_CLSE, i10, i11, null);
    }

    public static byte[] generateConnect() {
        return generateMessage(CMD_CNXN, CONNECT_VERSION, CONNECT_MAXDATA, CONNECT_PAYLOAD);
    }

    public static byte[] generateMessage(int i10, int i11, int i12, byte[] bArr) {
        int payloadChecksum;
        ByteBuffer byteBufferOrder = (bArr != null ? ByteBuffer.allocate(bArr.length + 24) : ByteBuffer.allocate(24)).order(ByteOrder.LITTLE_ENDIAN);
        byteBufferOrder.putInt(i10);
        byteBufferOrder.putInt(i11);
        byteBufferOrder.putInt(i12);
        if (bArr != null) {
            byteBufferOrder.putInt(bArr.length);
            payloadChecksum = getPayloadChecksum(bArr);
        } else {
            payloadChecksum = 0;
            byteBufferOrder.putInt(0);
        }
        byteBufferOrder.putInt(payloadChecksum);
        byteBufferOrder.putInt(~i10);
        if (bArr != null) {
            byteBufferOrder.put(bArr);
        }
        return byteBufferOrder.array();
    }

    public static byte[] generateOpen(int i10, String str) throws UnsupportedEncodingException {
        byte[] bytes = str.getBytes("UTF-8");
        ByteBuffer byteBufferAllocate = ByteBuffer.allocate(bytes.length + 1);
        byteBufferAllocate.put(bytes);
        byteBufferAllocate.put((byte) 0);
        return generateMessage(CMD_OPEN, i10, 0, byteBufferAllocate.array());
    }

    public static byte[] generateReady(int i10, int i11) {
        return generateMessage(CMD_OKAY, i10, i11, null);
    }

    public static byte[] generateWrite(int i10, int i11, byte[] bArr) {
        return generateMessage(CMD_WRTE, i10, i11, bArr);
    }

    private static int getPayloadChecksum(byte[] bArr) {
        int i10 = 0;
        for (int i11 : bArr) {
            if (i11 < 0) {
                i11 += AdbCrypto.KEY_LENGTH_BYTES;
            }
            i10 += i11;
        }
        return i10;
    }

    public static boolean validateMessage(AdbMessage adbMessage) {
        if (adbMessage.command != (~adbMessage.magic)) {
            return false;
        }
        return adbMessage.payloadLength == 0 || getPayloadChecksum(adbMessage.payload) == adbMessage.checksum;
    }
}
