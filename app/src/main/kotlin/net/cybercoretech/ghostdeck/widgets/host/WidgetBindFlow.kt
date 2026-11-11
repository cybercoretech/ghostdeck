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
    private var id: Int? = null
    private var provider: ComponentName? = null
    private var user: UserHandle? = null

    fun start(provider: ComponentName, user: UserHandle): BindStep {
        val newId = host.allocate()
        id = newId
        this.provider = provider
        this.user = user
        if (manager.bindIfAllowed(newId, user, provider)) return afterBound(newId)
        return BindStep.NeedBindPermission(
            Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, newId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, user),
        )
    }

    fun onBindResult(ok: Boolean): BindStep {
        val current = id ?: return BindStep.Failed(null)
        return if (ok) afterBound(current) else fail(current)
    }

    fun onConfigureResult(ok: Boolean): BindStep {
        val current = id ?: return BindStep.Failed(null)
        return if (ok) done(current) else fail(current)
    }

    private fun afterBound(id: Int): BindStep =
        if (manager.needsConfigure(id)) BindStep.NeedConfigure(id) else done(id)

    private fun done(id: Int): BindStep {
        val p = provider ?: return fail(id)
        val u = user ?: return fail(id)
        return BindStep.Done(
            AppWidgetItem(
                id = UUID.randomUUID().toString(),
                appWidgetId = id,
                provider = p.flattenToString(),
                userSerial = manager.userSerial(u),
            ),
        )
    }

    private fun fail(id: Int): BindStep {
        host.delete(id)
        this.id = null
        return BindStep.Failed(id)
    }
}

/** Deletes every id the host holds that no layout item references (crash or cancelled drag leftovers). */
fun deleteOrphans(host: WidgetHostOps, liveIds: Set<Int>) {
    host.allocatedIds().filter { it !in liveIds }.forEach(host::delete)
}
