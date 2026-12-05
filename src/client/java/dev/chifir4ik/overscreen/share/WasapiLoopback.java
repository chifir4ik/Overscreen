package dev.chifir4ik.overscreen.share;

import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.ptr.PointerByReference;

/**
 * Захват звука Windows для показа: WASAPI loopback с устройства вывода по умолчанию — тот звук,
 * который слышит сам хост (браузер, игра, всё). Работает без прав администратора, как «звук»
 * в дискорде при шаринге экрана. JNA уже идёт внутри Minecraft (jna + jna-platform), зависимостей нет.
 * <p>
 * Выдаёт блоки PCM 16 бит моно 48 кГц по 40 мс (3840 байта) — их режет и рассылает {@link Share}.
 * Если WASAPI недоступен, поток просто остаётся без звука: статус виден в {@link #status()}.
 */
public final class WasapiLoopback {
	/** 40 мс моно 48 кГц 16 бит. */
	public static final int BLOCK_MS = 40, RATE = 48_000, BLOCK_BYTES = RATE / 1000 * BLOCK_MS * 2;

	public interface Ole extends Library {
		Ole I = Native.load("ole32", Ole.class);
		int CoInitializeEx(Pointer reserved, int model);
		int CoUninitialize();
		int CoCreateInstance(Guid clsid, Pointer outer, int clsctx, Guid iid, PointerByReference out);
		void CoTaskMemFree(Pointer p);
	}

	@Structure.FieldOrder({"d1", "d2", "d3", "d4"})
	public static class Guid extends Structure {
		public int d1; public short d2, d3; public byte[] d4 = new byte[8];
		public Guid(int d1, int d2, int d3, byte... d4) { this.d1 = d1; this.d2 = (short) d2; this.d3 = (short) d3; this.d4 = d4.clone(); }
	}

	@Structure.FieldOrder({"tag", "channels", "rate", "avg", "align", "bits", "cb"})
	public static class Wfx extends Structure {
		public short tag, channels; public int rate, avg; public short align, bits, cb;
		public Wfx(Pointer p) { super(p); read(); }
	}

	// стандартные GUID из Windows SDK
	private static final Guid CLSID_MMDEVICE_ENUMERATOR = new Guid(0xBCDE0395, 0xE52F, 0x467C, b(0x8E, 0x3D, 0xC4, 0x57, 0x92, 0x91, 0x69, 0x2E));
	private static final Guid IID_IMMDEVICE_ENUMERATOR = new Guid(0xA95664D2, 0x9614, 0x4F35, b(0xA7, 0x46, 0xDE, 0x8D, 0xB6, 0x36, 0x17, 0xE6));
	private static final Guid IID_IAUDIO_CLIENT = new Guid(0x1CB9AD4C, 0xDBFA, 0x4C32, b(0xB1, 0x78, 0xC2, 0xF5, 0x68, 0xA7, 0x03, 0xB2));
	private static final Guid IID_IAUDIO_CAPTURE_CLIENT = new Guid(0xC8ADBD64, 0xE71E, 0x48A0, b(0xA4, 0xDE, 0x18, 0x5C, 0x39, 0x5C, 0xD3, 0x17));

	private static final int CLSCTX_ALL = 0x17, LOOPBACK = 0x00020000;
	// слоты vtable: первые 3 — IUnknown
	private static final int SLOT_INIT = 3, SLOT_MIXFORMAT = 8, SLOT_START = 10, SLOT_STOP = 11, SLOT_GETSERVICE = 14;
	private static final int SLOT_GET_ENDPOINT = 4, SLOT_ACTIVATE = 3, SLOT_ENUM_ENDPOINTS = 3, SLOT_COUNT = 3, SLOT_ITEM = 4;
	private static final int SLOT_NEXT_SIZE = 3, SLOT_GET_BUFFER = 4, SLOT_RELEASE = 5;

	private volatile String status = "";
	private volatile boolean running;
	private Thread thread;

	public boolean running() { return running; }
	public String status() { return status; }

	/** Начинает захват; blocks = PCM-блоки по {@link #BLOCK_BYTES} байт (поток захвата). */
	public synchronized void start(java.util.function.Consumer<byte[]> blocks) {
		stop();
		status = "";
		running = true;
		thread = new Thread(() -> run(blocks), "overscreen-share-audio");
		thread.setDaemon(true);
		thread.start();
	}

	public synchronized void stop() {
		running = false;
		Thread t = thread;
		thread = null;
		if (t != null) try { t.join(200); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
	}

	private void run(java.util.function.Consumer<byte[]> blocks) {
		Pointer enumerator = null, device = null, client = null, capture = null;
		try {
			int hr = Ole.I.CoInitializeEx(null, 0);
			if (hr < 0 && hr != 1 && hr != 0x80010106) throw fail("COM " + Integer.toHexString(hr));   // CHANGED_MODE — уже настроен, ок
			PointerByReference r = new PointerByReference();
			if (Ole.I.CoCreateInstance(CLSID_MMDEVICE_ENUMERATOR, null, CLSCTX_ALL, IID_IMMDEVICE_ENUMERATOR, r) < 0) throw fail("нет аудио-устройств");
			enumerator = r.getValue();
			int hrDev = 0;
			for (int role = 0; role < 3 && device == null; role++) {          // eConsole, eMultimedia, eCommunications
				hrDev = invoke(enumerator, SLOT_GET_ENDPOINT, enumerator, 0, role, r);
				if (hrDev >= 0) device = r.getValue();
			}
			if (device == null) device = firstActive(enumerator, r);          // запасной путь: первое активное устройство вывода
			if (device == null) throw fail("нет устройства вывода (" + Integer.toHexString(hrDev) + ")");
			if (invoke(device, SLOT_ACTIVATE, device, IID_IAUDIO_CLIENT, CLSCTX_ALL, null, r) < 0) throw fail("WASAPI недоступен");
			client = r.getValue();
			PointerByReference fr = new PointerByReference();
			if (invoke(client, SLOT_MIXFORMAT, client, fr) < 0 || fr.getValue() == null) throw fail("нет формата");
			Wfx fmt = new Wfx(fr.getValue());
			try { Ole.I.CoTaskMemFree(fr.getValue()); } catch (Throwable ignored) { }
			if (fmt.channels < 1 || fmt.rate <= 0 || fmt.align <= 0) throw fail("странный формат звука");
			if (invoke(client, SLOT_INIT, client, 0, LOOPBACK, 10_000_000L, 0L, fmt, null) < 0) throw fail("loopback не запустился");
			if (invoke(client, SLOT_GETSERVICE, client, IID_IAUDIO_CAPTURE_CLIENT, r) < 0 || r.getValue() == null) throw fail("нет capture-клиента");
			capture = r.getValue();
			if (invoke(client, SLOT_START, client) < 0) throw fail("capture не стартовал");

			int step = Math.max(1, Math.round(fmt.rate / (float) RATE));      // почти всегда 1: микс-формат 48 кГц
			boolean float32 = fmt.tag == 3 || (fmt.tag == -2 && fmt.bits == 32);   // микс Windows — IEEE float 32 бит
			byte[] block = new byte[BLOCK_BYTES];
			int filled = 0;
			while (running) {
				Thread.sleep(8);
				for (;;) {
					int[] size = new int[1];
					if (invoke(capture, SLOT_NEXT_SIZE, capture, size) < 0) throw fail("capture отвалился");
					if (size[0] == 0) break;
					PointerByReference data = new PointerByReference();
					int[] frames = new int[1], flags = new int[1];
					long[] pos = new long[1], qpc = new long[1];
					if (invoke(capture, SLOT_GET_BUFFER, capture, data, frames, flags, pos, qpc) < 0) throw fail("capture отвалился");
					int n = frames[0];
					if (n > 0 && data.getValue() != null) {
						if ((flags[0] & 2) != 0) {                              // AUDCLNT_BUFFERFLAGS_SILENT
							for (int i = 0; i < n && filled < BLOCK_BYTES - 1; i += step) { block[filled++] = 0; block[filled++] = 0; }
						} else if (float32) {
							java.nio.FloatBuffer f = data.getValue().getByteBuffer(0, (long) n * fmt.align)
								.order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
							for (int i = 0; i < n && filled < BLOCK_BYTES - 1; i += step) {
								float sum = 0;
								for (int c = 0; c < fmt.channels; c++) sum += f.get(i * fmt.channels + c);
								int v = Math.max(-32768, Math.min(32767, Math.round(sum / fmt.channels * 32767f)));
								block[filled++] = (byte) v; block[filled++] = (byte) (v >> 8);
							}
						} else {
							java.nio.ShortBuffer s = data.getValue().getByteBuffer(0, (long) n * fmt.align)
								.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer();
							for (int i = 0; i < n && filled < BLOCK_BYTES - 1; i += step) {
								int sum = 0;
								for (int c = 0; c < fmt.channels; c++) sum += s.get(i * fmt.channels + c);
								int v = Math.max(-32768, Math.min(32767, sum / fmt.channels));
								block[filled++] = (byte) v; block[filled++] = (byte) (v >> 8);
							}
						}
					}
					invoke(capture, SLOT_RELEASE, capture, n);
					if (filled >= BLOCK_BYTES) {
						blocks.accept(block.clone());
						filled = 0;
					}
				}
			}
			invoke(client, SLOT_STOP, client);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Throwable e) {
			String msg = e.getMessage();
			status = msg == null || msg.isEmpty() ? "звук: ошибка" : msg;
		} finally {
			running = false;
		}
	}

	/** Первое активное устройство вывода из списка (если дефолт взять не удалось). */
	private static Pointer firstActive(Pointer enumerator, PointerByReference r) {
		try {
			if (invoke(enumerator, SLOT_ENUM_ENDPOINTS, enumerator, 0, 1, r) < 0) return null;   // eRender, DEVICE_STATE_ACTIVE
			Pointer col = r.getValue();
			int[] n = new int[1];
			if (invoke(col, SLOT_COUNT, col, n) < 0) return null;
			for (int i = 0; i < n[0]; i++) {
				PointerByReference d = new PointerByReference();
				if (invoke(col, SLOT_ITEM, col, i, d) >= 0 && d.getValue() != null) return d.getValue();
			}
		} catch (Throwable ignored) { }
		return null;
	}

	private static RuntimeException fail(String s) { return new RuntimeException(s); }

	/** Вызов метода COM-объекта по индексу vtable. */
	private static int invoke(Pointer obj, int slot, Object... args) {
		Object[] all = new Object[args.length + 1];
		all[0] = obj;
		System.arraycopy(args, 0, all, 1, args.length);
		Pointer vtbl = obj.getPointer(0);
		return Function.getFunction(vtbl.getPointer((long) slot * Native.POINTER_SIZE)).invokeInt(all);
	}

	private static byte[] b(int... v) {
		byte[] out = new byte[v.length];
		for (int i = 0; i < v.length; i++) out[i] = (byte) v[i];
		return out;
	}
}
