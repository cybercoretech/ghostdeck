package net.cybercoretech.ghostdeck

import net.cybercoretech.ghostdeck.home.DeckCallbacks
import android.Manifest
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Log
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.cybercoretech.ghostdeck.badges.BadgeListenerService
import net.cybercoretech.ghostdeck.edit.setHidden
import net.cybercoretech.ghostdeck.home.HomeScreen
import net.cybercoretech.ghostdeck.catalog.CatalogState
import net.cybercoretech.ghostdeck.commandbar.CommandBarDeps
import net.cybercoretech.ghostdeck.commandbar.typedChar
import net.cybercoretech.ghostdeck.search.SearchContext
import net.cybercoretech.ghostdeck.search.searchKnowledge
import net.cybercoretech.ghostdeck.model.signalKey
import androidx.lifecycle.lifecycleScope
import java.time.ZoneId
import androidx.compose.runtime.rememberUpdatedState
import net.cybercoretech.ghostdeck.model.ItemIds
import net.cybercoretech.ghostdeck.widgets.host.WidgetBindCoordinator
import net.cybercoretech.ghostdeck.widgets.host.WidgetProviders
import net.cybercoretech.ghostdeck.widgets.placeTile
import net.cybercoretech.ghostdeck.model.AppItem
import net.cybercoretech.ghostdeck.model.AppKey
import net.cybercoretech.ghostdeck.model.FolderItem
import net.cybercoretech.ghostdeck.model.Item
import net.cybercoretech.ghostdeck.model.Layout
import net.cybercoretech.ghostdeck.model.Purpose
import net.cybercoretech.ghostdeck.home.HomeViewModel
import net.cybercoretech.ghostdeck.onboarding.OnboardingScreen
import net.cybercoretech.ghostdeck.platform.HomeRole
import net.cybercoretech.ghostdeck.platform.barIconsDark
import net.cybercoretech.ghostdeck.platform.colorHintsOf
import net.cybercoretech.ghostdeck.platform.expandNotificationShade
import net.cybercoretech.ghostdeck.settings.HomeSettingsHost
import net.cybercoretech.ghostdeck.settings.LabsUnlock
import net.cybercoretech.ghostdeck.settings.SettingsScreen
import net.cybercoretech.ghostdeck.settings.WallpaperDialog
import net.cybercoretech.ghostdeck.settings.decodeWallpaperPreview
import net.cybercoretech.ghostdeck.settings.setWallpaper
import androidx.compose.ui.semantics.semantics
import net.cybercoretech.ghostdeck.settings.diagnosticsText
import net.cybercoretech.ghostdeck.ui.theme.GhostdeckTheme
import net.cybercoretech.ghostdeck.ui.theme.LocalMotionProbe
import net.cybercoretech.ghostdeck.ui.theme.LocalMotionPolicy
import net.cybercoretech.ghostdeck.ui.theme.rememberMotionPolicy
import net.cybercoretech.ghostdeck.ui.theme.rememberThemePack
import net.cybercoretech.ghostdeck.ui.theme.tokensFor
import net.cybercoretech.ghostdeck.search.AppGroup
import net.cybercoretech.ghostdeck.search.Grouper
import net.cybercoretech.ghostdeck.search.RuleApp

/** Per-app purpose overrides stored on home items, for Spectral tints. */
internal fun Layout.purposeOverrides(): Map<AppKey, Purpose> {
    val out = HashMap<AppKey, Purpose>()
    fun visit(item: Item?) {
        when (item) {
            is AppItem -> item.purposeOverride?.let { out[item.app] = it }
            is FolderItem -> item.children.forEach(::visit)
            else -> Unit
        }
    }
    pages.forEach { p -> p.placed.forEach { visit(it.item) } }
    dock.items.forEach(::visit)
    return out
}

/** Shown until the config has been read: the pack's ground colour, so nothing flashes. */
@androidx.compose.runtime.Composable
internal fun LoadingBox(ground: androidx.compose.ui.graphics.Color) {
    val probe = LocalMotionProbe.current
    Box(
        Modifier.fillMaxSize().background(ground).testTag("loading-box")
            .then(if (probe) Modifier.semantics { loadingGround = ground } else Modifier),
    )
}

internal val LoadingGroundKey = androidx.compose.ui.semantics.SemanticsPropertyKey<androidx.compose.ui.graphics.Color>("LoadingGround")
private var androidx.compose.ui.semantics.SemanticsPropertyReceiver.loadingGround by LoadingGroundKey

private const val REQUEST_CONFIGURE_WIDGET = 0x57AD
private const val STATE_BIND_ID = "widget_bind_id"
private const val STATE_BIND_SPAN = "widget_bind_span"

class MainActivity : ComponentActivity() {
    private val _homePresses = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits when Home is pressed while Ghostdeck is already the foreground home screen. */
    val homePresses: SharedFlow<Unit> = _homePresses

    /** Printable keys typed on home (a hardware keyboard); each opens the Command Bar with it. */
    private val typedKeys = MutableSharedFlow<Char>(extraBufferCapacity = 8)

    /** Read on a worker each time the bar opens: whether any app handles a web search. */
    @Volatile private var webSearchAvailable = false

    private val container get() = (application as GhostdeckApp).container

    internal val viewModel: HomeViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HomeViewModel(
                    container.store, container.catalog, container.defaults, container.io,
                    widgetHost = container.widgetHost,
                    inFlightWidgets = { setOfNotNull(container.bindFlow.inFlightId) },
                    capabilitiesOf = { apps -> container.capabilities.capabilities(apps) },
                    deckState = container.deckState,
                    logOrphans = if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                        { ids -> Log.d("Ghostdeck", "widget host orphans (deleting): $ids") }
                    } else null,
                ) as T
        }
    }

    private val homeRole by lazy { HomeRole(this) }
    private val labsUnlock = LabsUnlock(clock = SystemClock::elapsedRealtime).also { unlock ->
        val handler = Handler(Looper.getMainLooper())
        unlock.scheduler = { delay, action ->
            val r = Runnable(action)
            handler.postDelayed(r, delay)
            val cancel: () -> Unit = { handler.removeCallbacks(r) }
            cancel
        }
        unlock.onHoldUnlocked = { if (settingsOpen) unlockLabs() }
    }
    private var settingsOpen by mutableStateOf(false)

    /** Closing Settings also drops a pending Volume Down hold, so it cannot unlock Labs from the home screen. */
    private fun closeSettings() {
        settingsOpen = false
        labsUnlock.cancelHold()
    }
    private var notificationAccess by mutableStateOf(false)

    /** The system wallpaper's colour hints; decides the bar icon colour on home. */
    private var wallpaperHints by mutableStateOf<Int?>(null)
    private val wallpaperColorsListener = WallpaperManager.OnColorsChangedListener { colors, which ->
        if (which and WallpaperManager.FLAG_SYSTEM != 0) {
            wallpaperHints = colorHintsOf(colors)
            onSystemColorsChanged()
        }
    }

    /** Bumped whenever the system colours change, so the dynamic System pack is rebuilt from the new scheme. */
    private var systemColorsVersion by mutableIntStateOf(0)

    internal fun onSystemColorsChanged() {
        systemColorsVersion++
    }

    private fun wallpaperManager(): WallpaperManager? = runCatching { WallpaperManager.getInstance(this) }.getOrNull()

    private fun applyBarStyle(darkIcons: Boolean) {
        val style = if (darkIcons) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    private fun finishOnboarding() = viewModel.updatePrefs { it.copy(onboardingDone = true) }

    // Onboarding ends whether or not the user accepted the role: they were asked, and Settings is not the place to nag.
    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { finishOnboarding() }

    /**
     * READ_CALENDAR is asked for in exactly two places: right after the user adds a Next event tile, and when they tap
     * that tile's "Allow calendar" button. Never at startup. A refusal is final until they tap the button again.
     */
    private val calendarPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { calendarVersion++ }

    private fun calendarGranted() = checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Read again on every resume: either can be granted or taken back in Android's settings while we're away. */
    private var contactsGranted by mutableStateOf(false)
    private var usageAccessGranted by mutableStateOf(false)

    /**
     * READ_CONTACTS is asked for only from the bar's "Allow contacts search" row or the Search contacts setting
     * (design §5.4). A grant turns the setting on and loads contacts; a refusal changes nothing.
     */
    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        contactsGranted = granted
        if (granted) {
            viewModel.updatePrefs { it.copy(searchContacts = true) }
            lifecycleScope.launch(Dispatchers.Default) {
                container.searchEngine.indexContacts(container.contacts.contacts(force = true))
                // The bar that asked is still open on "call …": search its text again so the people appear.
                barRefreshes.tryEmit(Unit)
            }
        }
    }

    /** Re-runs the open bar's query (see CommandBarDeps.refreshes). */
    private val barRefreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private fun requestContacts() {
        runCatching { contactsPermission.launch(Manifest.permission.READ_CONTACTS) }
    }

    private fun openUsageAccess() {
        runCatching { startActivity(container.usageAccess.settingsIntent()) }
    }

    private fun requestCalendar() {
        if (calendarGranted()) return
        runCatching { calendarPermission.launch(Manifest.permission.READ_CALENDAR) }
    }

    /** Bumped when the calendar answer comes back, so the home tree (and the Next event tile) reads the grant again. */
    private var calendarVersion by mutableIntStateOf(0)

    private val widgetBindPermission: androidx.activity.result.ActivityResultLauncher<Intent> = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        bindCoordinator.onBindResult(result.resultCode == RESULT_OK)
    }

    /** One bind at a time. The flow lives in the container, so it survives this activity being recreated. */
    private val bindCoordinator: WidgetBindCoordinator by lazy {
        WidgetBindCoordinator(
            flow = container.bindFlow,
            launchBind = { widgetBindPermission.launch(it) },
            launchConfigure = { id -> container.widgetHost.host.startAppWidgetConfigureActivityForResult(this, id, 0, REQUEST_CONFIGURE_WIDGET, null) },
            addWidget = { item, sx, sy, done -> viewModel.addWidget(item, sx, sy, onPlaced = viewModel::goToPage, onCommitted = done) },
            onFailed = { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() },
        )
    }

    // A widget's configure screen can only be started by the host, with a request code, so its result comes here.
    @Deprecated("Needed for AppWidgetHost.startAppWidgetConfigureActivityForResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_CONFIGURE_WIDGET) bindCoordinator.onConfigureResult(resultCode == RESULT_OK)
        else @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // The in-flight id and its span ride along. After process death the flow is gone and the host id is deleted as an orphan.
        container.bindFlow.inFlightId?.let { outState.putInt(STATE_BIND_ID, it) }
        outState.putIntArray(STATE_BIND_SPAN, intArrayOf(bindCoordinator.pendingSpan.first, bindCoordinator.pendingSpan.second))
    }

    private val diagnosticsExport = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) writeDiagnostics(uri)
    }

    private fun writeDiagnostics(uri: Uri) {
        val state = viewModel.state.value
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        val text = diagnosticsText(
            version, Build.VERSION.RELEASE, Build.VERSION.SDK_INT, state.layout.grid, state.prefs.themePack, state.prefs.iconPack,
        )
        val saved = runCatching { contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) } }
        Toast.makeText(this, if (saved.isSuccess) "Diagnostics saved" else "Couldn't save diagnostics", Toast.LENGTH_SHORT).show()
    }

    private fun unlockLabs() {
        viewModel.updatePrefs { it.copy(labsUnlocked = true) }
        Toast.makeText(this, "Labs unlocked", Toast.LENGTH_SHORT).show()
    }

    /** Deep-links to Ghostdeck's own entry in the notification access list, or the plain list on older builds. */
    private fun openNotificationAccess() {
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, BadgeListenerService::class.java).flattenToString())
        try {
            startActivity(detail)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }

    private fun hasNotificationAccess(): Boolean =
        Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it)?.packageName == packageName }

    // AppWidgets get updates only while home is started (spec 9.0.2).
    override fun onStart() {
        super.onStart()
        runCatching { container.widgetHost.start() }
    }

    override fun onStop() {
        runCatching { container.widgetHost.stop() }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        notificationAccess = hasNotificationAccess()
        contactsGranted = container.contacts.granted()
        usageAccessGranted = container.usageAccess.granted()
        // Access taken back (or the setting switched off) drops the Usage Access data now, not at the next bar open.
        lifecycleScope.launch(container.io) { container.usageSync.onResume() }
        // A pin may have ended while home was away (design M4 §5.2: decks are resolved on resume).
        viewModel.onResume()
    }

    // Volume Down is consumed only while Settings is up: held for 2 s it opens Labs (spec 10a.7).
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (settingsOpen && keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            // A fresh press discards any hold left over from a missed key-up.
            if (event.repeatCount == 0) labsUnlock.onVolumeDown(false)
            if (labsUnlock.onVolumeDown(true)) unlockLabs()
            return true
        }
        // On home, a typed character opens the Command Bar with it (keys a focused field takes never get here).
        if (!settingsOpen) typedChar(event)?.let { if (typedKeys.tryEmit(it)) return true }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (settingsOpen && keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            labsUnlock.onVolumeDown(false)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Widget edits (quick notes, stack position, Remove on an unavailable widget) are transforms on the current layout.
        container.layoutSink = viewModel::updateLayout
        container.calendarRequest = ::requestCalendar
        savedInstanceState?.getIntArray(STATE_BIND_SPAN)?.takeIf { it.size == 2 }?.let { bindCoordinator.restore(it[0] to it[1]) }
        // An id that was in flight when the process died: the host still holds it and the orphan cleanup deletes it.
        savedInstanceState?.takeIf { it.containsKey(STATE_BIND_ID) && container.bindFlow.inFlightId == null }
            ?.let { Log.d("Ghostdeck", "widget bind lost to process death (id ${it.getInt(STATE_BIND_ID)}); left to orphan cleanup") }
        applyBarStyle(darkIcons = false)
        // Colour hints need no permission (unlike reading wallpaper pixels).
        wallpaperManager()?.let { wm ->
            wallpaperHints = runCatching { colorHintsOf(wm.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)) }.getOrNull()
            runCatching { wm.addOnColorsChangedListener(wallpaperColorsListener, Handler(Looper.getMainLooper())) }
        }
        // At the root of a launcher, Back does nothing, except to leave edit mode.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (viewModel.state.value.editing) viewModel.setEditing(false)
            }
        })
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val themes = container.themes
            val pack = rememberThemePack(themes, state.prefs.themePack, systemColorsVersion)
            val tokens = remember(pack) { tokensFor(pack) }
            val overrides = remember(state.layout) { state.layout.purposeOverrides() }
            SideEffect {
                container.iconPack = state.prefs.iconPack
                container.iconStyle = state.prefs.iconStyle
                container.themePack = pack
                container.purposeOverrides = overrides
                container.accentArgb = tokens.accent.toArgb()
                container.searchLearning = state.prefs.searchLearning
                container.searchKeepHistory = state.prefs.searchKeepHistory
                container.searchUsageAccess = state.prefs.searchUsageAccess
            }
            LaunchedEffect(state.prefs.labsUnlocked) { labsUnlock.syncUnlocked(state.prefs.labsUnlocked) }
            // The Command Bar's index follows the catalog and hidden apps, built off the main thread.
            val searchable = remember(state.apps, state.unavailableUsers, state.layout.hidden) {
                CatalogState(state.apps, state.unavailableUsers).visibleApps().filter { it.key !in state.layout.hidden }
            }
            val latestSearchable by rememberUpdatedState(searchable)
            // Probed once per catalog change; the index and the Smart Groups both read it.
            var capabilities by remember { mutableStateOf(emptyMap<AppKey, Set<String>>()) }
            val latestCapabilities by rememberUpdatedState(capabilities)
            LaunchedEffect(searchable) {
                withContext(Dispatchers.Default) {
                    val caps = container.capabilities.capabilities(searchable)
                    capabilities = caps
                    container.searchEngine.index(
                        searchable, container.shortcutIndex.shortcuts(searchable, force = true),
                        container.lexicon, caps,
                        handoffTargets = container.handoffProbe.targets(searchable),
                        selfPackage = packageName,
                    )
                }
            }
            // Contacts are in memory only while Search contacts is on and allowed; switched off, they are dropped.
            val contactsOn = state.prefs.searchContacts && contactsGranted
            LaunchedEffect(contactsOn) {
                withContext(Dispatchers.Default) {
                    container.searchEngine.indexContacts(if (contactsOn) container.contacts.contacts() else emptyList())
                }
            }
            val latestPrefs by rememberUpdatedState(state.prefs)
            // Smart Groups re-run only when the apps, their capabilities, the choices, the signals or Usage Access change.
            val barGroups = remember { MutableStateFlow(emptyList<AppGroup>()) }
            val groupSignals by container.signals.signals.collectAsStateWithLifecycle()
            val usageOn = state.prefs.searchUsageAccess && usageAccessGranted
            LaunchedEffect(searchable, capabilities, state.groups, groupSignals, usageOn) {
                barGroups.value = withContext(Dispatchers.Default) {
                    Grouper.group(searchable, capabilities, state.groups, groupSignals, usageOn, System.currentTimeMillis(), ZoneId.systemDefault())
                }
            }
            val barScope = rememberCoroutineScope()
            val commandBar = remember {
                CommandBarDeps(
                    engine = container.searchEngine,
                    context = {
                        SearchContext(
                            System.currentTimeMillis(), container.signals.signals.value,
                            learning = latestPrefs.searchLearning,
                            webSearchAvailable = webSearchAvailable,
                            contactsAccess = latestPrefs.searchContacts && container.contacts.granted(),
                            zone = ZoneId.systemDefault(),
                        )
                    },
                    run = container.actionRunner::run,
                    refreshShortcuts = {
                        barScope.launch(Dispatchers.Default) {
                            webSearchAvailable = container.actionRunner.webSearchAvailable()
                            val apps = latestSearchable
                            container.searchEngine.index(
                                apps, container.shortcutIndex.shortcuts(apps), container.lexicon, container.capabilities.capabilities(apps),
                                handoffTargets = container.handoffProbe.targets(apps),
                                selfPackage = packageName,
                            )
                            // Cached for 5 minutes inside AndroidContacts, so opening the bar often costs nothing.
                            if (latestPrefs.searchContacts && container.contacts.granted()) {
                                container.searchEngine.indexContacts(container.contacts.contacts())
                            }
                        }
                        barScope.launch(container.io) { container.usageSync.onBarOpened() }
                    },
                    onPicked = { q, i, r -> container.signals.recordPick(q, i, r) },
                    recentQueries = { container.signals.signals.value.queries.asReversed().take(3) },
                    allowContacts = ::requestContacts,
                    refreshes = barRefreshes,
                    groups = barGroups,
                    usageAccessOn = { latestPrefs.searchUsageAccess && usageAccessGranted },
                    ruleCount = { rule ->
                        val caps = latestCapabilities
                        latestSearchable.count { e ->
                            val c = caps[e.key].orEmpty()
                            rule.matches(RuleApp(e.label, e.key.packageName, Grouper.purposeOf(c), c))
                        }
                    },
                )
            }
            val homeShowing = state.loaded && state.prefs.onboardingDone && !settingsOpen
            val darkBarIcons = barIconsDark(wallpaperHints, homeShowing)
            LaunchedEffect(darkBarIcons) { applyBarStyle(darkBarIcons) }
            // One live motion policy for the whole tree: nested GhostdeckThemes reuse it instead of registering their own.
            CompositionLocalProvider(LocalMotionPolicy provides rememberMotionPolicy()) { when {
                !state.loaded -> LoadingBox(tokens.ground)
                !state.prefs.onboardingDone -> OnboardingScreen(
                    pack = pack,
                    onSetAsHome = { if (!homeRole.request(roleRequest)) finishOnboarding() },
                    onFinish = ::finishOnboarding,
                )
                else -> {
                    HomeSettingsHost(showSettings = settingsOpen, home = {
                    // Re-create the home tree when the icon source changes so every icon is re-requested.
                    // The theme pack too: Spectral tints follow it.
                    key(state.prefs.iconPack, state.prefs.iconStyle, state.prefs.themePack, calendarVersion) {
                        HomeScreen(
                            state = state,
                            pack = pack,
                            launcher = container.launcher,
                            icons = container.icons,
                            homePresses = homePresses,
                            onPageChanged = viewModel::goToPage,
                            onDismissIssue = viewModel::dismissLoadIssue,
                            onEmptyLongPress = { viewModel.setEditing(true) },
                            onDoneEditing = { viewModel.setEditing(false) },
                            onLayoutChange = viewModel::updateLayout,
                            onGroupsChange = viewModel::updateGroups,
                            onPutGroupOnHome = viewModel::putGroupOnHome,
                            newInstalls = viewModel.newInstalls,
                            onUndoInstall = viewModel::undoInstall,
                            onPutInstallOnHome = viewModel::putInstallOnHome,
                            decks = DeckCallbacks(
                                onSwitch = viewModel::switchDeck,
                                onPin = viewModel::pinDeck,
                                onUnpin = viewModel::unpin,
                                onCreate = viewModel::createDeck,
                                onEdit = viewModel::editDeck,
                                onMove = viewModel::moveDeck,
                                onDelete = viewModel::deleteDeck,
                                onToggleDim = viewModel::toggleDimmed,
                                onToggleBoost = viewModel::toggleBoost,
                                onAnnounced = viewModel::announced,
                            ),
                            onOpenSettings = { settingsOpen = true },
                            onSwipeUp = {},
                            commandBar = commandBar,
                            typedKeys = typedKeys,
                            onSwipeDown = { expandNotificationShade(this) },
                            widgets = container.widgets,
                            widgetProviders = { w, h -> WidgetProviders(this, w, h) },
                            onAddTile = { kind ->
                                placeTile(
                                    kind, state.layout.grid, newId = { ItemIds.new() },
                                    addWidget = { item, sx, sy, done -> viewModel.addWidget(item, sx, sy, onPlaced = viewModel::goToPage, onCommitted = done) },
                                    calendarGranted = ::calendarGranted, requestCalendar = ::requestCalendar,
                                )
                            },
                            onPickProvider = bindCoordinator::start,
                            widgetBusy = bindCoordinator.busy,
                        )
                    }
                    }, settings = {
                        val iconPacks = remember { container.iconPacks.installed() }
                        val signalsNow by container.signals.signals.collectAsStateWithLifecycle()
                        val knowledge = remember(signalsNow, state.apps) {
                            searchKnowledge(
                                signalsNow, state.apps.values.associate { signalKey(it.key) to it.label },
                                System.currentTimeMillis(), ZoneId.systemDefault(),
                            )
                        }
                        // The picked image stays local: the document picker hands over a URI and nothing is uploaded.
                        var wallpaperUri by remember { mutableStateOf<Uri?>(null) }
                        var wallpaperPreview by remember { mutableStateOf<ImageBitmap?>(null) }
                        var wallpaperDialog by remember { mutableStateOf(false) }
                        val scope = rememberCoroutineScope()
                        val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                            if (uri != null) {
                                wallpaperUri = uri
                                wallpaperPreview = null
                                wallpaperDialog = true
                                // Decoded off the main thread, sampled down: a huge photo never blocks or exhausts memory.
                                scope.launch {
                                    val decoded = withContext(Dispatchers.IO) { decodeWallpaperPreview(this@MainActivity, uri) }
                                    // A newer pick may have replaced this one while the decode ran: never show its preview.
                                    if (wallpaperUri == uri) wallpaperPreview = decoded
                                }
                            }
                        }
                        Box(Modifier.fillMaxSize()) {
                            SettingsScreen(
                                pack = pack,
                                themes = themes.available(),
                                iconPacks = iconPacks,
                                prefs = state.prefs,
                                layout = state.layout,
                                apps = state.apps,
                                versionName = remember { packageManager.getPackageInfo(packageName, 0).versionName.orEmpty() },
                                notificationAccessGranted = notificationAccess,
                                labsUnlock = labsUnlock,
                                onPrefs = viewModel::updatePrefs,
                                onGrid = { f -> viewModel.resizeGrid(f) },
                                onDockSlots = { f -> viewModel.resizeDock(f) },
                                onUnhide = { k -> viewModel.updateLayout { it.setHidden(k, false) } },
                                onOpenNotificationAccess = ::openNotificationAccess,
                                onWallpaper = { wallpaperPicker.launch(arrayOf("image/*")) },
                                onLabsUnlocked = ::unlockLabs,
                                onExportDiagnostics = { diagnosticsExport.launch("ghostdeck-diagnostics.txt") },
                                onClose = ::closeSettings,
                                contactsGranted = contactsGranted,
                                usageAccessGranted = usageAccessGranted,
                                searchKnowledge = knowledge,
                                onRequestContacts = ::requestContacts,
                                onOpenUsageAccess = ::openUsageAccess,
                                onClearSearchHistory = container.signals::clearQueries,
                                onRemoveCorrection = { c -> container.signals.removeCorrection(c.query, c.target) },
                                onForgetSearch = container.signals::forgetEverything,
                            )
                            // Its own theme: the dialog is a sibling of SettingsScreen, outside its theme scope.
                            if (wallpaperDialog) GhostdeckTheme(pack) {
                                WallpaperDialog(
                                    preview = wallpaperPreview,
                                    onSet = { flags ->
                                        wallpaperDialog = false
                                        wallpaperUri?.let { uri ->
                                            // Writing on IO; the toast reports success, a partial result, or the error.
                                            scope.launch {
                                                val result = withContext(Dispatchers.IO) { setWallpaper(this@MainActivity, uri, flags) }
                                                val message = result.fold(onSuccess = { "Wallpaper set" }, onFailure = { it.message ?: "Couldn't set wallpaper" })
                                                Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onDismiss = { wallpaperDialog = false },
                                )
                            }
                        }
                    })
                }
            } }
        }
    }

    override fun onDestroy() {
        wallpaperManager()?.let { runCatching { it.removeOnColorsChangedListener(wallpaperColorsListener) } }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val isHome = intent.action == Intent.ACTION_MAIN && Intent.CATEGORY_HOME in intent.categories.orEmpty()
        if (isHome && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            closeSettings()
            _homePresses.tryEmit(Unit)
        }
    }
}
