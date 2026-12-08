package dev.chifir4ik.overscreen.share;

import com.sun.jna.Callback;
import com.sun.jna.CallbackReference;
import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.platform.win32.Guid;
import com.sun.jna.platform.win32.Ole32;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.W32APIOptions;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Звук для показа на Windows 10 (2004+) и 11: WASAPI «process loopback» пишет то, что играет
 * захваченное окно и его дочерние процессы (у браузера их много), и никогда — остальное
 * (игру, дискорд). Готовый формат просим сразу моно 48 кГц 16 бит: флаг AUTOCONVERTPCM
 * заставляет Windows смешать и сконвертировать сам. Через COM, поэтому интерфейсы дергаются
 * по номерам слотов; коды ошибок показываются в HUD, чтобы можно было чинить по логам.
 */
public final class WasapiLoopback {
	/** 40 мс моно 48 кГц 16 бит. */
	public static final int BLOCK_MS = 40, RATE = 48_000, BLOCK_SAMPLES = RATE / 1000 * BLOCK_MS, BLOCK_BYTES = BLOCK_SAMPLES * 2;

	private interface MmDevApi extends Library {
		MmDevApi INSTANCE = Native.load("mmdevapi", MmDevApi.class, W32APIOptions.DEFAULT_OPTIONS);
		int ActivateAudioInterfaceAsync(WString path, Guid.GUID.ByReference riid, Pointer params, Pointer handler, PointerByReference op);
	}

	private static final String IID_AUDIO_CLIENT = "{1CB9AD4C-DBFA-4C32-B178-C2F568A703B2}";
	private static final String IID_CAPTURE_CLIENT = "{C8ADBD64-E71E-48A0-A4DE-185C395CD317}";
	private static final String IID_UNKNOWN = "{00000000-0000-0000-C000-000000000046}";
	private static final String IID_AGILE = "{94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90}";
	private static final String IID_HANDLER = "{41D949AB-9862-444A-80F6-C261334DA5EB}";
	private static final int LOOPBACK = 0x00020000, AUTOCONVERT_PCM = 0x80000000, SRC_DEFAULT_QUALITY = 0x08000000;
	private static final int SILENT = 0x2;

	// слоты vtable: 0-2 — IUnknown
	private static final int SLOT_INIT = 3, SLOT_START = 10, SLOT_STOP = 11, SLOT_GETSERVICE = 14;
	private static final int SLOT_GET_BUFFER = 3, SLOT_RELEASE_BUFFER = 4, SLOT_NEXT_PACKET = 5;
	private static final int SLOT_GET_RESULTS = 3;

	private volatile String status = "";
	private volatile boolean running;
	private Thread thread;

	public String status() { return status; }

	/** Захватывает звук процесса pid (с потомками), blocks — PCM-блоки по {@link #BLOCK_BYTES}. */
	public synchronized void start(long pid, Consumer<byte[]> blocks) {
		stop();
		status = "";
		running = true;
		thread = new Thread(() -> run(pid, blocks), "overscreen-share-audio");
		thread.setDaemon(true);
		thread.start();
	}

	public synchronized void stop() {
		running = false;
		Thread t = thread;
		thread = null;
		if (t != null) try { t.join(300); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
	}

	// --- COM вручную -----------------------------------------------------------------------------

	private static Function slot(Pointer obj, int index) {
		Pointer vtable = obj.getPointer(0);
		return Function.getFunction(vtable.getPointer((long) index * Native.POINTER_SIZE), Function.ALT_CONVENTION);
	}

	private static int call(Pointer obj, int index, Object... args) {
		Object[] all = new Object[args.length + 1];
		all[0] = obj;
		System.arraycopy(args, 0, all, 1, args.length);
		return slot(obj, index).invokeInt(all);
	}

	private static void release(Pointer obj) { if (obj != null) call(obj, 2); }

	// JNA вызывает их из нативного кода
	public interface QueryInterface extends Callback { int invoke(Pointer self, Pointer riid, PointerByReference out); }
	public interface Counted extends Callback { int invoke(Pointer self); }
	public interface Completed extends Callback { int invoke(Pointer self, Pointer operation); }

	/** Активации, которые Windows ещё не закончила: их обработчик и его память живут. */
	private static final Set<Object[]> PENDING = ConcurrentHashMap.newKeySet();

	/** Обработчик завершения: крошечный COM-объект на 4 слота, agile, как требует Windows. */
	static final class Handler {
		final CountDownLatch done = new CountDownLatch(1);
		final Memory object = new Memory(Native.POINTER_SIZE), vtable = new Memory(4L * Native.POINTER_SIZE);
		final QueryInterface qi;
		final Counted addRef, release;
		final Completed completed;

		Handler() {
			String[] known = {IID_UNKNOWN, IID_AGILE, IID_HANDLER};
			qi = (self, riid, out) -> {
				String asked = new Guid.GUID(riid).toGuidString().toUpperCase();
				for (String k : known) if (k.equals(asked)) { out.setValue(self); return 0; }
				out.setValue(null);
				return 0x80004002;
			};
			addRef = self -> 1;
			release = self -> 1;
			completed = (self, op) -> { done.countDown(); return 0; };
			vtable.setPointer(0, CallbackReference.getFunctionPointer(qi));
			vtable.setPointer(Native.POINTER_SIZE, CallbackReference.getFunctionPointer(addRef));
			vtable.setPointer(2L * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(release));
			vtable.setPointer(3L * Native.POINTER_SIZE, CallbackReference.getFunctionPointer(completed));
			object.setPointer(0, vtable);
		}
	}

	private void run(long pid, Consumer<byte[]> blocks) {
		Pointer client = null, capture = null;
		try {
			Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_MULTITHREADED);
			// AUDIOCLIENT_ACTIVATION_PARAMS: process loopback, наш процесс + его дерево
			Memory params = new Memory(12);
			params.setInt(0, 1);
			params.setInt(4, (int) pid);
			params.setInt(8, 0);
			// PROPVARIANT с блобом: vt = VT_BLOB, размер, указатель
			Memory prop = new Memory(8 + 2L * Native.POINTER_SIZE);
			prop.clear();
			prop.setShort(0, (short) 0x41);
			prop.setInt(8, 12);
			prop.setPointer(8 + Native.POINTER_SIZE, params);
			Handler handler = new Handler();
			PointerByReference op = new PointerByReference();
			Guid.GUID.ByReference iid = new Guid.GUID.ByReference(new Guid.GUID(IID_AUDIO_CLIENT));
			Object[] keep = {handler, prop, params, iid};
			PENDING.add(keep);
			int hr = MmDevApi.INSTANCE.ActivateAudioInterfaceAsync(new WString("VAD\\Process_Loopback"), iid, prop, handler.object, op);
			if (hr < 0) PENDING.remove(keep);
			if (hr < 0 || !handler.done.await(5, TimeUnit.SECONDS)) throw fail("активация " + hex(hr));
			PENDING.remove(keep);
			IntByReference result = new IntByReference();
			PointerByReference unknown = new PointerByReference();
			call(op.getValue(), SLOT_GET_RESULTS, result, unknown);
			release(op.getValue());
			if (result.getValue() < 0 || unknown.getValue() == null) throw fail("активация " + hex(result.getValue()));
			client = unknown.getValue();
			// WAVEFORMATEX: PCM, моно, 48 кГц, 16 бит — Windows сам смешает и сконвертирует
			Memory format = new Memory(18);
			format.clear();
			format.setShort(0, (short) 1);
			format.setShort(2, (short) 1);
			format.setInt(4, RATE);
			format.setInt(8, RATE * 2);
			format.setShort(12, (short) 2);
			format.setShort(14, (short) 16);
			hr = call(client, SLOT_INIT, 0, LOOPBACK | AUTOCONVERT_PCM | SRC_DEFAULT_QUALITY, 10_000_000L, 0L, format, Pointer.NULL);
			if (hr < 0) throw fail("инициализация " + hex(hr));
			PointerByReference service = new PointerByReference();
			hr = call(client, SLOT_GETSERVICE, new Guid.GUID.ByReference(new Guid.GUID(IID_CAPTURE_CLIENT)), service);
			if (hr < 0 || service.getValue() == null) throw fail("capture " + hex(hr));
			capture = service.getValue();
			if (call(client, SLOT_START) < 0) throw fail("старт capture");

			byte[] block = new byte[BLOCK_BYTES];
			int filled = 0;
			IntByReference packet = new IntByReference(), frames = new IntByReference(), flags = new IntByReference();
			PointerByReference data = new PointerByReference();
			while (running) {
				Thread.sleep(10);
				if (call(capture, SLOT_NEXT_PACKET, packet) < 0) throw fail("capture отвалился");
				while (packet.getValue() > 0 && running) {
					if (call(capture, SLOT_GET_BUFFER, data, frames, flags, Pointer.NULL, Pointer.NULL) < 0) throw fail("capture отвалился");
					int n = frames.getValue();
					boolean silent = (flags.getValue() & SILENT) != 0 || data.getValue() == null;
					if (n > 0) {
						byte[] got = silent ? new byte[n * 2] : data.getValue().getByteArray(0, n * 2);
						for (int i = 0; i < n && filled < BLOCK_SAMPLES; i++) {
							block[filled * 2] = got[i * 2];
							block[filled * 2 + 1] = got[i * 2 + 1];
							filled++;
						}
					}
					call(capture, SLOT_RELEASE_BUFFER, n);
					if (filled >= BLOCK_SAMPLES) {
						blocks.accept(block.clone());
						filled = 0;
					}
					if (call(capture, SLOT_NEXT_PACKET, packet) < 0) throw fail("capture отвалился");
				}
			}
			call(client, SLOT_STOP);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Throwable e) {
			String msg = e.getMessage();
			status = msg == null || msg.isEmpty() ? "звук: ошибка" : msg;
		} finally {
			running = false;
			release(capture);
			release(client);
		}
	}

	private static String hex(int hr) { return "0x" + Integer.toHexString(hr).toUpperCase(); }

	private static RuntimeException fail(String s) { return new RuntimeException(s); }
}
