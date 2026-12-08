package dev.chifir4ik.overscreen.share;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;

/**
 * Сообщения «демки в дискорде, но в игре» между модом и сервером. Тот же файл лежит в плагине для Paper,
 * поэтому здесь только чистая Java, как у Overtone.
 * <p>
 * Идея: показывающий шлёт кадры чанками (клиентский пакет ограничен 32 КБ), сервер собирает кадр целиком
 * и рассылает его смотрящим одним большим пакетом (клиентский лимит ~1 МБ) — так у зрителей нормальные
 * fps и качество. Сервер видит только байты кадров и никуда их не пишет.
 */
public final class ShareProto {
    private ShareProto() {}

    public static final String CHANNEL = "overscreen:share";
    public static final int VERSION = 2;
    /** От клиента к серверу: с запасом меньше ванильного лимита 32 КБ. */
    public static final int MAX_BYTES = 30_000;
    /** От сервера к зрителю: один собранный кадр, с запасом меньше лимита 1 МБ. */
    public static final int MAX_PACKET = 900_000;
    public static final int MAX_FRAME = 850_000;
    public static final int MAX_STR = 32;
    public static final int MAX_VIEWERS = 8;
    /** Не чаще одного кадра в столько миллисекунд от одного показывающего (<= 33 fps). */
    public static final int MIN_FRAME_MS = 30;

    // клиент -> сервер
    public static final int HELLO = 1, START = 2, CHUNK = 3, STOP = 4, WATCH = 5, UNWATCH = 6, AUDIO = 7;
    // сервер -> клиент
    public static final int SHOW = 20, HIDE = 21, FRAME = 22, DENIED = 23, AUDIO_MSG = 24;

    /** Сообщение: читается только то, что нужно для данного типа. */
    public static final class Msg {
        public int type;
        public UUID who;
        public String name = "";
        public int stream, total, index;
        public byte[] data = new byte[0];
    }

    public static byte[] hello() { return raw(HELLO); }

    public static byte[] start() { return raw(START); }

    public static byte[] stop() { return raw(STOP); }

    public static byte[] chunk(int stream, int total, int index, byte[] part) {
        return build(CHUNK, out -> {
            out.writeInt(stream);
            out.writeShort(total);
            out.writeShort(index);
            out.write(part);
        });
    }

    /** Блок PCM 16 бит 48 кГц моно: та же нарезка чанками, что у кадров. */
    public static byte[] audioChunk(int stream, int total, int index, byte[] part) {
        return build(AUDIO, out -> {
            out.writeInt(stream);
            out.writeShort(total);
            out.writeShort(index);
            out.write(part);
        });
    }

    public static byte[] watch(UUID host) { return withWho(WATCH, host); }

    public static byte[] unwatch(UUID host) { return withWho(UNWATCH, host); }

    public static byte[] show(UUID host, String name) {
        return build(SHOW, out -> { out.writeLong(host.getMostSignificantBits()); out.writeLong(host.getLeastSignificantBits()); out.writeUTF(cut(name)); });
    }

    public static byte[] hide(UUID host) { return withWho(HIDE, host); }

    public static byte[] frame(UUID host, byte[] jpeg) {
        return build(FRAME, out -> { out.writeLong(host.getMostSignificantBits()); out.writeLong(host.getLeastSignificantBits()); out.writeInt(jpeg.length); out.write(jpeg); });
    }

    public static byte[] audio(UUID host, byte[] pcm) {
        return build(AUDIO_MSG, out -> { out.writeLong(host.getMostSignificantBits()); out.writeLong(host.getLeastSignificantBits()); out.write(pcm); });
    }

    public static byte[] denied() { return raw(DENIED); }

    public static Msg read(byte[] data) {
        if (data == null || data.length == 0 || data.length > MAX_PACKET) return null;
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
            Msg m = new Msg();
            m.type = in.readUnsignedByte();
            switch (m.type) {
                case CHUNK, AUDIO -> {
                    m.stream = in.readInt();
                    m.total = in.readUnsignedShort();
                    m.index = in.readUnsignedShort();
                    if (m.total < 1 || m.total > 64 || m.index >= m.total) return null;
                    byte[] part = new byte[in.available()];
                    in.readFully(part);
                    if (part.length > MAX_BYTES) return null;
                    m.data = part;
                }
                case WATCH, UNWATCH, HIDE -> m.who = uuid(in);
                case SHOW -> { m.who = uuid(in); m.name = cut(in.readUTF()); }
                case FRAME -> {
                    m.who = uuid(in);
                    int n = in.readInt();
                    if (n < 0 || n > MAX_FRAME || n > in.available()) return null;
                    m.data = new byte[n];
                    in.readFully(m.data);
                }
                case AUDIO_MSG -> {
                    m.who = uuid(in);
                    if (in.available() < 1 || in.available() > MAX_BYTES) return null;
                    m.data = new byte[in.available()];
                    in.readFully(m.data);
                }
                case HELLO, START, STOP, DENIED -> { }
                default -> { return null; }
            }
            return m;
        } catch (IOException e) {
            return null;
        }
    }

    private static byte[] raw(int type) { return build(type, out -> { }); }

    private static byte[] withWho(int type, UUID who) {
        return build(type, out -> { out.writeLong(who.getMostSignificantBits()); out.writeLong(who.getLeastSignificantBits()); });
    }

    private static UUID uuid(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }

    private static String cut(String s) { return s.length() > MAX_STR ? s.substring(0, MAX_STR) : s; }

    private interface Writer { void write(DataOutputStream out) throws IOException; }

    private static byte[] build(int type, Writer w) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(64);
            DataOutputStream out = new DataOutputStream(bos);
            out.writeByte(type);
            w.write(out);
            return bos.toByteArray();
        } catch (IOException e) {
            return new byte[0];
        }
    }
}
