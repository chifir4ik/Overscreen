package dev.chifir4ik.overscreen.share;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import java.util.ArrayDeque;

/**
 * Проигрывание потока у зрителя: PCM 16 бит моно 48 кГц приходит блоками по 40 мс, копим маленький
 * джиттер-буфер (~160 мс) и пишем в {@link SourceDataLine} — так же, как Overtone играет музыку
 * ({@code javax.sound}), миксуется с игрой на уровне системы. Отстаёт/рвётся — старое выбрасываем,
 * задержка не растёт бесконечно.
 */
public final class AudioOut {
	private static final AudioFormat FMT = new AudioFormat(48_000f, 16, 1, true, false);
	/** Копим 160 мс перед стартом; больше 480 мс в очереди не держим — старое выбрасываем, задержка не растёт. */
	private static final int PRIME_BLOCKS = 4, MAX_BLOCKS = 12, STARVE_MS = 1200;

	private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
	private SourceDataLine line;
	private Thread worker;
	private long lastArrived;
	private boolean closed;

	/** Очередной блок от показывающего (любой поток). */
	public synchronized void play(byte[] block) {
		if (block == null || block.length == 0) return;
		closed = false;
		while (queue.size() >= MAX_BLOCKS) queue.poll();                    // burst/лаг сети: старое долой, не отстаём
		queue.add(block);
		lastArrived = System.currentTimeMillis();
		if (worker == null || !worker.isAlive()) {
			worker = new Thread(this::run, "overscreen-share-audio-out");
			worker.setDaemon(true);
			worker.start();
		}
		notifyAll();
	}

	/** Прекратить (вышел из просмотра, показ кончился, смена мира). */
	public synchronized void stop() {
		closed = true;
		queue.clear();
		notifyAll();
		SourceDataLine l = line;
		line = null;
		if (l != null) try { l.stop(); l.flush(); l.close(); } catch (Throwable ignored) { }
	}

	private void run() {
		try {
			while (true) {
				byte[][] batch;
				synchronized (this) {
					while (queue.size() < PRIME_BLOCKS && !closed && System.currentTimeMillis() - lastArrived < STARVE_MS) wait(200);
					if (closed) break;
					if (queue.size() < PRIME_BLOCKS) {                       // пусто после лага — линия в сброс, копим заново
						SourceDataLine l = line;
						if (l != null) { l.stop(); l.flush(); }
						line = null;
						continue;
					}
					batch = queue.toArray(new byte[0][]);
					queue.clear();
				}
				SourceDataLine l = line();
				if (l == null) break;
				for (byte[] b : batch) l.write(b, 0, b.length);
			}
		} catch (Throwable ignored) {
		} finally {
			synchronized (this) {
				SourceDataLine l = line;
				line = null;
				if (l != null) try { l.stop(); l.close(); } catch (Throwable ignored2) { }
			}
		}
	}

	private SourceDataLine line() {
		SourceDataLine l = line;
		if (l != null) {
			if (!l.isRunning()) l.start();
			return l;
		}
		try {
			l = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, FMT));
			l.open(FMT);
			l.start();
			line = l;
			return l;
		} catch (Throwable t) {
			return null;
		}
	}
}
