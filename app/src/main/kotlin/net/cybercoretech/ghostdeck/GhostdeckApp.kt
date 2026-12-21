package net.cybercoretech.ghostdeck

import net.cybercoretech.ghostdeck.data.DeckStateStore
import android.app.Application
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import net.cybercoretech.ghostdeck.catalog.AppCatalog
import net.cybercoretech.ghostdeck.catalog.CatalogEvent
import net.cybercoretech.ghostdeck.data.ConfigStore
import net.cybercoretech.ghostdeck.icons.AndroidIconProvider
import net.cybercoretech.ghostdeck.icons.IconPackIconProvider
import net.cybercoretech.ghostdeck.icons.IconPackRepository
import net.cybercoretech.ghostdeck.icons.IconProvider
import net.cybercoretech.ghostdeck.icons.SpectralIconProvider
import net.cybercoretech.ghostdeck.icons.SpectralTint
import net.cybercoretech.ghostdeck.icons.StyledIconProvider
import net.cybercoretech.ghostdeck.icons.invalidateFor
import net.cybercoretech.ghostdeck.icons.monochromeLayer
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Purpose
import net.cybercoretech.ghostdeck.platform.AndroidAppPurposes
import net.cybercoretech.ghostdeck.theme.ThemePack
import net.cybercoretech.ghostdeck.tiles.AndroidTileSources
import net.cybercoretech.ghostdeck.void.AndroidSignalInputs
import net.cybercoretech.ghostdeck.widgets.WidgetRegistry
import net.cybercoretech.ghostdeck.widgets.buildWidgetRegistry
import net.cybercoretech.ghostdeck.widgets.host.GhostdeckWidgetHost
import net.cybercoretech.ghostdeck.widgets.host.WidgetBindFlow
import net.cybercoretech.ghostdeck.platform.AndroidAppCatalog
import net.cybercoretech.ghostdeck.platform.AndroidAppLauncher
import net.cybercoretech.ghostdeck.commandbar.ActionRunner
import net.cybercoretech.ghostdeck.commandbar.RecordingAppLauncher
import net.cybercoretech.ghostdeck.commandbar.ShortcutIndex
import net.cybercoretech.ghostdeck.commandbar.SignalsRecorder
import net.cybercoretech.ghostdeck.data.SignalsStore
import net.cybercoretech.ghostdeck.commandbar.AndroidContacts
import net.cybercoretech.ghostdeck.commandbar.CapabilityProbe
import net.cybercoretech.ghostdeck.commandbar.HandoffProbe
import net.cybercoretech.ghostdeck.commandbar.LexiconLoader
import net.cybercoretech.ghostdeck.commandbar.UsageAccess
import net.cybercoretech.ghostdeck.commandbar.UsageSync
import net.cybercoretech.ghostdeck.model.Lexicon
import net.cybercoretech.ghostdeck.search.CorrectionScorer
import net.cybercoretech.ghostdeck.search.FrecencyScorer
import net.cybercoretech.ghostdeck.search.TimeOfDayScorer
import net.cybercoretech.ghostdeck.search.UsageAccessScorer
import net.cybercoretech.ghostdeck.search.DeckBoostScorer
import net.cybercoretech.ghostdeck.search.SearchEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import net.cybercoretech.ghostdeck.platform.AndroidDefaultApps
import net.cybercoretech.ghostdeck.platform.AppLauncher
import net.cybercoretech.ghostdeck.platform.DefaultAppsResolver
import net.cybercoretech.ghostdeck.ui.theme.ThemeRepository

/** Manual DI: one of each, created lazily. All config access goes through the single-thread [io]. */
class AppContainer(app: Application) {
    val io = Executors.newSingleThreadExecutor { Thread(it, "ghostdeck-io") }.asCoroutineDispatcher()
    val store = ConfigStore(File(app.filesDir, "config"))
    private val appScope = CoroutineScope(SupervisorJob() + io)
    /** `Prefs.searchLearning` / `searchKeepHistory` / `searchUsageAccess`, pushed in from the UI state (see MainActivity). */
    @Volatile var searchLearning: Boolean = true
    @Volatile var searchKeepHistory: Boolean = false
    @Volatile var searchUsageAccess: Boolean = false
    /** The Command Bar's signals (design §5.7): their own file, never in the config export. */
    /** Deck pin and switch history (M4a); app-private, never in a backup export. */
    val deckState = DeckStateStore(File(app.filesDir, "decks"))

    val signals = SignalsRecorder(
        SignalsStore(File(app.filesDir, "signals")), io, appScope,
        learning = { searchLearning }, keepHistory = { searchKeepHistory },
    )
    /** Every launch through Ghostdeck is recorded for frecency before it reaches Android. */
    val launcher: AppLauncher = RecordingAppLauncher(AndroidAppLauncher(app)) { signals.record(it) }
    val shortcutIndex = ShortcutIndex(launcher)
    val actionRunner = ActionRunner(app, launcher)
    val searchEngine = SearchEngine(listOf(FrecencyScorer(), TimeOfDayScorer(), CorrectionScorer(), UsageAccessScorer(), DeckBoostScorer()))
    val contacts = AndroidContacts(app)
    val capabilities = CapabilityProbe(app)
    /** Apps that take shared text, for AI Handoff; forgotten on every package change (see the catalog below). */
    val handoffProbe = HandoffProbe(app)
    val usageAccess = UsageAccess(app)
    val usageSync = UsageSync(usageAccess, signals, enabled = { searchUsageAccess })
    /** The bundled synonym lexicon; read once, off the main thread (callers are on Default or io). */
    val lexicon: Lexicon by lazy { LexiconLoader.load(app) }
    /** Selected icon pack and accent colour, pushed in from the UI state (see MainActivity). */
    @Volatile var iconPack: String? = null
    @Volatile var accentArgb: Int = 0xFFA78BFA.toInt()
    /** Replaceable so tests can feed the System pack a different dynamic colour scheme. */
    @Volatile var themes: ThemeRepository = ThemeRepository(app)
    /** `Prefs.iconStyle`, the theme pack (for Spectral tints) and per-app purpose overrides, pushed in from the UI state. */
    @Volatile var iconStyle: String = "system"
    @Volatile var themePack: ThemePack? = null
    @Volatile var purposeOverrides: Map<AppKey, Purpose> = emptyMap()
    val purposes = AndroidAppPurposes(app)
    private val baseIcons = AndroidIconProvider(app)
    val iconPacks = IconPackRepository(app)
    private val spectralIcons = SpectralIconProvider(
        base = baseIcons,
        monochrome = { baseIcons.drawable(it).monochromeLayer() },
        purpose = { key -> purposeOverrides[key] ?: purposes.of(key.packageName) },
        tints = { SpectralTint.colors(themePack) },
    )
    /** Apps the pack doesn't cover get Spectral tiles (spec 2b.7), replacing M1's accent-tinted monochrome fallback. */
    private val packIcons = IconPackIconProvider(
        base = spectralIcons, repo = iconPacks, context = app,
        packProvider = { iconPack }, accent = { accentArgb }, fallbackDrawable = { null },
    )
    val icons: IconProvider = StyledIconProvider(
        system = baseIcons, pack = packIcons, spectral = spectralIcons, style = { iconStyle }, iconPack = { iconPack },
    )

    /** Owns the AppWidgetHost; MainActivity starts and stops it with onStart/onStop. */
    val widgetHost: GhostdeckWidgetHost by lazy { GhostdeckWidgetHost(app) }

    /** One bind at a time (Task 8 drives it); its in-flight id is never deleted as an orphan. */
    val bindFlow: WidgetBindFlow by lazy { WidgetBindFlow(widgetHost, widgetHost.managerOps()) }

    /** Where renderers send layout edits; MainActivity points it at the view model. Transforms, never snapshots. */
    @Volatile var layoutSink: ((Layout) -> Layout) -> Unit = {}

    /** The Next event tile's "Allow calendar" button; MainActivity points it at its permission request. */
    @Volatile var calendarRequest: () -> Unit = {}

    /** Every widget renderer and local Void relevance (spec 9.0, 2b.1). */
    val widgets: WidgetRegistry by lazy {
        buildWidgetRegistry(
            source = widgetHost,
            tiles = AndroidTileSources(app),
            signals = AndroidSignalInputs(app),
            purposeOf = { provider -> purposes.of(ComponentName.unflattenFromString(provider)?.packageName.orEmpty()) },
            clock = System::currentTimeMillis,
            onLayoutChange = { layoutSink(it) },
            onRequestCalendar = { calendarRequest() },
        )
    }
    /** Every catalog event first evicts the icons it makes stale, before the view model sees it. */
    val catalog: AppCatalog = IconInvalidatingCatalog(
        AndroidAppCatalog(app).let {
            if (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) LoggingCatalog(it) else it
        },
        icons,
        purposes,
        onPackageChange = handoffProbe::forget,
    )
    val defaults: DefaultAppsResolver = AndroidDefaultApps(app)
}

class GhostdeckApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}

private class IconInvalidatingCatalog(
    private val inner: AppCatalog,
    private val icons: IconProvider,
    private val purposes: AndroidAppPurposes,
    private val onPackageChange: (String) -> Unit = {},
) : AppCatalog by inner {
    override val events: Flow<CatalogEvent> = inner.events.onEach { e ->
        // An updated package may have changed category, so its purpose (and Spectral tint) is read again.
        if (e is CatalogEvent.PackageUpserted) purposes.forget(e.packageName)
        if (e is CatalogEvent.PackageUpserted) onPackageChange(e.packageName)
        if (e is CatalogEvent.PackageRemoved) onPackageChange(e.packageName)
        icons.invalidateFor(e)
    }
}

/** Debug builds only: one log line per catalog event under tag Ghostdeck. */
private class LoggingCatalog(private val inner: AppCatalog) : AppCatalog by inner {
    override val events: Flow<CatalogEvent> = inner.events.onEach { e ->
        Log.d("Ghostdeck", when (e) {
            is CatalogEvent.Snapshot -> "catalog Snapshot user=${e.userSerial} profile=${e.profile} apps=${e.entries.size}"
            else -> "catalog $e"
        })
    }
}
