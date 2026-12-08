package dev.chifir4ik.overscreen.share;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Сервер «демки»: собирает чанки кадров от показывающего и рассылает собранные кадры тем, кто смотрит.
 * Одна и та же логика для плагина Paper и для серверов Fabric (как {@code ShareRelay} у Overtone).
 * Не знает про Minecraft: игроков ей даёт платформа через {@link Peer}.
 * <p>
 * Без приватности мимо: кадры уходят только тем, кто сам нажал «смотреть», и прекращаются вместе с показом.
 */
public final class ScreenRelay {
    public interface Peer {
        UUID id();
        String name();
        void send(byte[] data);
    }

    private final Map<UUID, Peer> members = new HashMap<>();   // кто на сервере с модом
    private final Map<UUID, Long> hosts = new HashMap<>();                 // показывающий -> время последнего кадра
    private final Map<UUID, LinkedHashSet<UUID>> viewers = new HashMap<>(); // показывающий -> смотрящие
    private final Map<UUID, UUID> watchOf = new HashMap<>();               // смотрящий -> чей кадр
    private final Map<UUID, Buf> bufs = new HashMap<>();                   // показывающий -> сборка кадра
    private final Map<UUID, Buf> audioBufs = new HashMap<>();              // показывающий -> сборка аудио-блока

    private static final class Buf {
        int stream = -1, total, have;
        byte[] data;
        long started;
    }

    public synchronized void receive(Peer from, byte[] data) {
        ShareProto.Msg m = ShareProto.read(data);
        if (m == null) return;
        UUID me = from.id();
        switch (m.type) {
            case ShareProto.HELLO -> members.put(me, from);
            case ShareProto.START -> startShow(me, from.name());
            case ShareProto.STOP -> endShow(me);
            case ShareProto.CHUNK -> chunk(me, m);
            case ShareProto.AUDIO -> audioChunk(me, m);
            case ShareProto.WATCH -> watch(me, m.who);
            case ShareProto.UNWATCH -> unwatch(me, m.who);
            default -> { }
        }
    }

    /** Игрок вышел с сервера (или сменил мир на некоторых платформах). */
    public synchronized void quit(UUID id) {
        members.remove(id);
        endShow(id);
        audioBufs.remove(id);
        UUID host = watchOf.remove(id);
        if (host != null) {
            LinkedHashSet<UUID> set = viewers.get(host);
            if (set != null) { set.remove(id); if (set.isEmpty()) viewers.remove(host); }
        }
    }

    private void startShow(UUID host, String name) {
        endShow(host);
        hosts.put(host, 0L);
        byte[] msg = ShareProto.show(host, name);
        for (Map.Entry<UUID, Peer> e : members.entrySet()) {
            if (e.getKey().equals(host)) continue;
            e.getValue().send(msg);
        }
    }

    private void endShow(UUID host) {
        if (hosts.remove(host) == null) return;
        bufs.remove(host);
        audioBufs.remove(host);
        LinkedHashSet<UUID> set = viewers.remove(host);
        if (set == null) return;
        byte[] msg = ShareProto.hide(host);
        for (UUID v : set) {
            watchOf.remove(v);
            Peer p = members.get(v);
            if (p != null) p.send(msg);
        }
    }

    private void chunk(UUID host, ShareProto.Msg m) {
        if (!hosts.containsKey(host)) return;
        Buf b = bufs.get(host);
        if (b == null || b.stream != m.stream || m.index == 0 || System.currentTimeMillis() - b.started > 1000) {
            b = new Buf(); b.stream = m.stream; b.total = m.total; b.data = new byte[m.total * ShareProto.MAX_BYTES]; b.have = 0; b.started = System.currentTimeMillis(); bufs.put(host, b);
        }
        if (b.total != m.total || m.data.length == 0) { bufs.remove(host); return; }
        System.arraycopy(m.data, 0, b.data, m.index * ShareProto.MAX_BYTES, m.data.length);
        b.have += m.data.length;
        if (m.index < m.total - 1) return;
        bufs.remove(host);
        long now = System.currentTimeMillis();
        Long last = hosts.get(host);
        if (last != null && now - last < ShareProto.MIN_FRAME_MS) return;        // спамим чаще лимита — кадр выбрасывается
        int filled = m.index * ShareProto.MAX_BYTES + m.data.length;
        if (filled < 8 || filled > ShareProto.MAX_FRAME) return;
        byte[] frame = new byte[filled];
        System.arraycopy(b.data, 0, frame, 0, filled);
        hosts.put(host, now);
        byte[] out = ShareProto.frame(host, frame);
        for (UUID v : viewersOf(host)) {
            Peer p = members.get(v);
            if (p != null) p.send(out);
        }
    }

    /** Аудио-блок: без лимита частоты, собрал — сразу зрителям. */
    private void audioChunk(UUID host, ShareProto.Msg m) {
        if (!hosts.containsKey(host)) return;
        Buf b = audioBufs.get(host);
        if (b == null || b.stream != m.stream || m.index == 0 || System.currentTimeMillis() - b.started > 1000) {
            b = new Buf(); b.stream = m.stream; b.total = m.total; b.data = new byte[m.total * ShareProto.MAX_BYTES]; b.have = 0; b.started = System.currentTimeMillis(); audioBufs.put(host, b);
        }
        if (b.total != m.total || m.data.length == 0) { audioBufs.remove(host); return; }
        System.arraycopy(m.data, 0, b.data, m.index * ShareProto.MAX_BYTES, m.data.length);
        b.have += m.data.length;
        if (m.index < m.total - 1) return;
        audioBufs.remove(host);
        int filled = m.index * ShareProto.MAX_BYTES + m.data.length;
        if (filled < 2 || filled > ShareProto.MAX_BYTES) return;
        byte[] pcm = new byte[filled];
        System.arraycopy(b.data, 0, pcm, 0, filled);
        byte[] out = ShareProto.audio(host, pcm);
        for (UUID v : viewersOf(host)) {
            Peer p = members.get(v);
            if (p != null) p.send(out);
        }
    }

    private void watch(UUID viewer, UUID host) {
        if (viewer.equals(host)) return;
        if (!hosts.containsKey(host) || watchOf.containsKey(viewer)) { deny(viewer); return; }
        LinkedHashSet<UUID> set = viewers.get(host);
        if (set == null) { set = new LinkedHashSet<>(); viewers.put(host, set); }
        if (set.size() >= ShareProto.MAX_VIEWERS) { deny(viewer); return; }
        set.add(viewer);
        watchOf.put(viewer, host);
    }

    private void unwatch(UUID viewer, UUID host) {
        UUID cur = watchOf.get(viewer);
        if (cur == null || !cur.equals(host)) return;
        watchOf.remove(viewer);
        LinkedHashSet<UUID> set = viewers.get(host);
        if (set != null) { set.remove(viewer); if (set.isEmpty()) viewers.remove(host); }
    }

    private void deny(UUID to) { Peer p = members.get(to); if (p != null) p.send(ShareProto.denied()); }

    private List<UUID> viewersOf(UUID host) {
        LinkedHashSet<UUID> set = viewers.get(host);
        return set == null ? List.of() : new ArrayList<>(set);
    }
}
