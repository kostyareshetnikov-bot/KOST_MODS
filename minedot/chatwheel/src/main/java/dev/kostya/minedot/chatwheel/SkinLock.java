package dev.kostya.minedot.chatwheel;

/**
 * Общий замок канала скина для модов MineDoT (типы и чат-колесо).
 * Скин у игрока один: если два мода начнут передачу одновременно, оба сообщения испортятся.
 * Моды не зависят друг от друга, поэтому договариваются через системное свойство JVM:
 * в нём лежит время (мс), до которого канал занят.
 */
final class SkinLock {
	private static final String KEY = "minedot.skin.busyUntil";
	private static final long PAUSE_MS = 250;

	private SkinLock() {
	}

	/** Занять канал на durationMs. false — канал занят другим модом, подожди. */
	static synchronized boolean tryAcquire(long durationMs) {
		long now = System.currentTimeMillis();
		long busyUntil = 0;
		try {
			busyUntil = Long.parseLong(System.getProperty(KEY, "0"));
		} catch (NumberFormatException ignored) {
			// испорченное значение считаем свободным каналом
		}
		if (busyUntil > now) {
			return false;
		}
		System.setProperty(KEY, String.valueOf(now + durationMs));
		return true;
	}

	/**
	 * Освободить канал. Ещё четверть секунды он «отдыхает»: иначе сервер может склеить
	 * последнее переключение этого кадра с первым переключением следующего в один тик.
	 */
	static synchronized void release() {
		System.setProperty(KEY, String.valueOf(System.currentTimeMillis() + PAUSE_MS));
	}
}
