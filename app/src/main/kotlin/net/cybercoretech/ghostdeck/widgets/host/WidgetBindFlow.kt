package net.cybercoretech.ghostdeck.widgets.host

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.UserHandle
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import java.util.UUID

/** The slice of [android.appwidget.AppWidgetHost] the bind flow needs, so the flow is testable with fakes. */
interface WidgetHostOps {
    fun allocate(): Int
    fun delete(id: Int)
    fun allocatedIds(): Set<Int>
}

/** The slice of [AppWidgetManager] the bind flow needs. */
interface WidgetManagerOps {
    fun bindIfAllowed(id: Int, user: UserHandle, provider: ComponentName): Boolean

    /** True when the provider has a configure activity that is not optional. */
    fun needsConfigure(id: Int): Boolean
    fun userSerial(user: UserHandle): Long
}

sealed interface BindStep {
    data class NeedBindPermission(val intent: Intent) : BindStep
    data class NeedConfigure(val id: Int) : BindStep
    data class Done(val item: AppWidgetItem) : BindStep
    data class Failed(val id: Int?) : BindStep
}

/**
 * Allocate, bind (asking the system for permission if needed), configure if needed. Every failure path deletes the
 * allocated id so nothing leaks into the host. One flow instance handles one widget.
 */
class WidgetBindFlow(private val host: WidgetHostOps, private val manager: WidgetManagerOps) {
    /** Read from the io thread by orphan cleanup. */
    @Volatile private var id: Int? = null
    private var provider: ComponentName? = null
    private var user: UserHandle? = null
    private var finished = false

    /**
     * The allocated id from [start] until it fails, is cancelled, or the caller acknowledges it with [placed].
     * It stays set after [BindStep.Done]. Pass it as `inFlight` to [deleteOrphans].
     */
    val inFlightId: Int? get() = id

    /** Call after the layout containing the bound item is committed; only then is the id no longer protected. */
    fun placed(id: Int) {
        if (this.id == id) {
            this.id = null
            finished = false
        }
    }

    /** Starting again cancels a still-pending previous id; a finished one is assumed handled by the caller. */
    fun start(provider: ComponentName, user: UserHandle): BindStep {
        if (!finished) cancel()
        finished = false
        val newId = runCatching { host.allocate() }.getOrNull() ?: return BindStep.Failed(null)
        id = newId
        this.provider = provider
        this.user = user
        val bound = runCatching { manager.bindIfAllowed(newId, user, provider) }.getOrElse { return fail(newId) }
        if (bound) return afterBound(newId)
        return BindStep.NeedBindPermission(
            Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, newId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, user),
        )
    }

    fun onBindResult(ok: Boolean): BindStep {
        val current = pending() ?: return BindStep.Failed(null)
        return if (ok) afterBound(current) else fail(current)
    }

    fun onConfigureResult(ok: Boolean): BindStep {
        val current = pending() ?: return BindStep.Failed(null)
        return if (ok) done(current) else fail(current)
    }

    private fun pending(): Int? = if (finished) null else id

    /** Gives back any in-flight id (also a finished but unplaced one): call when launching an activity throws or the user leaves mid-flow. */
    fun cancel(): BindStep {
        val current = id ?: return BindStep.Failed(null)
        return fail(current)
    }

    private fun afterBound(id: Int): BindStep {
        val configure = runCatching { manager.needsConfigure(id) }.getOrElse { return fail(id) }
        return if (configure) BindStep.NeedConfigure(id) else done(id)
    }

    private fun done(id: Int): BindStep {
        val p = provider ?: return fail(id)
        val u = user ?: return fail(id)
        val serial = runCatching { manager.userSerial(u) }.getOrElse { return fail(id) }
        finished = true
        return BindStep.Done(
            AppWidgetItem(
                id = UUID.randomUUID().toString(),
                appWidgetId = id,
                provider = p.flattenToString(),
                userSerial = serial,
            ),
        )
    }

    private fun fail(id: Int): BindStep {
        runCatching { host.delete(id) }
        this.id = null
        finished = false
        return BindStep.Failed(id)
    }
}

/**
 * Deletes host ids that nothing references. Contract: call only after the config has loaded, with
 * `liveIds = layout.allAppWidgetIds()` (stack members included, across all decks) and `inFlight` = the bind
 * flow's [WidgetBindFlow.inFlightId] (as a set). Ids in either set are kept. Returns the ids deleted, or with
 * [dryRun] the ids that would be, deleting nothing, so the caller can log first.
 */
fun deleteOrphans(
    host: WidgetHostOps,
    liveIds: Set<Int>,
    inFlight: Set<Int>,
    dryRun: Boolean = false,
): List<Int> {
    val orphans = host.allocatedIds().filter { it !in liveIds && it !in inFlight }
    if (!dryRun) orphans.forEach(host::delete)
    return orphans
}
