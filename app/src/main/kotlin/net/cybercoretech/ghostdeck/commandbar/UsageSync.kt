package net.cybercoretech.ghostdeck.commandbar

/** Usage Access is read when the bar opens, at most this often (design §5.7). */
private const val READ_EVERY_MS = 15 * 60_000L

/**
 * Keeps the Usage Access days in step with the pref and the grant: reads them when the bar opens (throttled), and drops
 * them as soon as either is gone. Call from a background thread: the read is a binder call.
 */
class UsageSync(
    private val granted: () -> Boolean,
    private val read: (Long) -> Map<String, List<Long>>?,
    private val recorder: SignalsRecorder,
    private val enabled: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(access: UsageAccess, recorder: SignalsRecorder, enabled: () -> Boolean, clock: () -> Long = System::currentTimeMillis) :
        this(access::granted, access::read, recorder, enabled, clock)

    @Volatile private var lastRead = Long.MIN_VALUE

    @Synchronized
    fun onBarOpened() {
        if (!enabled() || !granted()) { drop(); return }
        val now = clock()
        if (lastRead != Long.MIN_VALUE && now - lastRead < READ_EVERY_MS) return
        val days = read(now) ?: run { drop(); return }
        lastRead = now
        recorder.mergeUsage(days)
    }

    @Synchronized
    fun onResume() {
        if (!enabled() || !granted()) drop()
    }

    private fun drop() {
        lastRead = Long.MIN_VALUE
        recorder.dropUsage()
    }
}
