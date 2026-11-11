package net.cybercoretech.ghostdeck.widgets.host

import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import net.cybercoretech.ghostdeck.model.AppWidgetItem
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.widgets.WidgetContext
import net.cybercoretech.ghostdeck.widgets.WidgetRenderer

/**
 * Hosts a real AppWidget. Off-screen pages hide the view so the provider gets no updates; a removed or unknown
 * provider shows a "Widget unavailable" frame with a Remove button ([onRemove] gets the item id).
 */
class AppWidgetRenderer(
    private val source: WidgetViewSource,
    private val onRemove: (itemId: String) -> Unit,
) : WidgetRenderer {
    @Composable
    override fun Render(item: Item, ctx: WidgetContext, modifier: Modifier) {
        if (item !is AppWidgetItem || !source.hasProvider(item.appWidgetId)) {
            Unavailable(item.id, modifier)
            return
        }
        val context = LocalContext.current
        AndroidView(
            modifier = modifier,
            factory = { source.createView(context, item.appWidgetId) },
            update = { it.visibility = if (ctx.pageVisible) View.VISIBLE else View.INVISIBLE },
        )
    }

    @Composable
    private fun Unavailable(itemId: String, modifier: Modifier) {
        Column(
            modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Widget unavailable", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { onRemove(itemId) }) { Text("Remove") }
        }
    }
}
