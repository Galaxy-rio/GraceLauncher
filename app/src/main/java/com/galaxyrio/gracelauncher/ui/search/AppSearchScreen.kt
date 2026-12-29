package com.galaxyrio.gracelauncher.ui.search

import com.galaxyrio.gracelauncher.ui.theme.LocalFontShadowEnabled
import com.galaxyrio.gracelauncher.ui.theme.WithoutFontShadow

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.*
import com.galaxyrio.gracelauncher.ui.theme.FontShadowText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.galaxyrio.gracelauncher.R
import com.galaxyrio.gracelauncher.data.*
import com.galaxyrio.gracelauncher.platform.SearchLauncher
import com.galaxyrio.gracelauncher.ui.LauncherActions
import com.galaxyrio.gracelauncher.ui.LauncherUiState
import com.galaxyrio.gracelauncher.ui.components.AppIcon
import com.galaxyrio.gracelauncher.ui.components.LauncherLayout
import com.galaxyrio.gracelauncher.ui.components.stableStatusBarInset
import com.galaxyrio.gracelauncher.ui.components.LauncherSearchBar
import com.galaxyrio.gracelauncher.ui.components.GraceButtonTransition
import com.galaxyrio.gracelauncher.ui.components.observeListGestures
import com.galaxyrio.gracelauncher.ui.components.rememberLauncherListGestureConnection
import com.galaxyrio.gracelauncher.ui.theme.LocalLauncherAppearance
import com.galaxyrio.gracelauncher.ui.theme.effectiveDisplay
import com.galaxyrio.gracelauncher.ui.ScheduleStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal val SearchHorizontalInset = 16.dp

private sealed interface SearchResult {
    val key: String
    data class App(val app: LauncherApp) : SearchResult { override val key = "app:" + app.key }
    data class Shortcut(val indexed: IndexedSearchShortcut, val ownerLabel: String) : SearchResult {
        val app get() = indexed.app
        override val key = "shortcut:" + app.key
    }
    data class Custom(val shortcut: CustomShortcut) : SearchResult { override val key = "custom:" + shortcut.id }
    data class Contact(val contact: SearchContact) : SearchResult { override val key = "contact:" + contact.id }
    data class Calculation(val expression: String, val result: String) : SearchResult { override val key = "calc:" + expression }
    data class Tool(val tool: ToolResult, override val key: String) : SearchResult
    data class Event(val event: ScheduleEvent) : SearchResult { override val key = "event:${event.id}:${event.startsAt}" }
    data class File(val file: SearchFile) : SearchResult { override val key = "${file.source}:${file.id}" }
    data class Suggestion(val text: String) : SearchResult { override val key = "suggestion:$text" }
    data object Internet : SearchResult { override val key = "search_internet_result" }
}

@Composable
internal fun AppSearchScreen(
    uiState: LauncherUiState,
    actions: LauncherActions,
    onLaunch: (LauncherApp) -> Unit,
    onDetails: (LauncherApp) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    backProgress: Float = 0f,
    enterAlpha: Float = 1f,
    onSettings: () -> Unit = {},
    queryState: TextFieldState = rememberTextFieldState(),
    transition: GraceButtonTransition? = null,
) = CompositionLocalProvider(LocalFontShadowEnabled provides true) {
    val settings = uiState.settings.search
    val query = queryState.text.toString().trim()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var requestKeyboard by remember { mutableStateOf(transition == null) }
    LaunchedEffect(backProgress == 0f) {
        // Let the opening hero start first. A quick back can interrupt this pending focus request.
        if (!requestKeyboard && backProgress == 0f) {
            delay(100)
            requestKeyboard = true
        }
    }
    val appearance = LocalLauncherAppearance.current
    val contactsSource = remember(context) { SearchContacts(context) }
    var hasContactsAccess by remember { mutableStateOf(contactsSource.hasAccess()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, contactsSource) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasContactsAccess = contactsSource.hasAccess()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val extension = remember(context) { SearchExtension(context) }
    val access = rememberSearchAccess()
    val categories = settings.categories(access, hasContactsAccess, uiState.settings.calendarAgenda &&
        uiState.scheduleStatus != ScheduleStatus.PermissionRequired)
    var filter by remember { mutableStateOf(SearchCategory.All) }
    val category = filter.takeIf { settings.filters && it in categories } ?: SearchCategory.All
    fun includes(type: SearchCategory) = category == SearchCategory.All || category == type
    LaunchedEffect(category) {
        if (filter != category) filter = SearchCategory.All
    }
    LaunchedEffect(query.isEmpty()) { if (query.isEmpty()) filter = SearchCategory.All }
    val useContacts = settings.enabled && settings.contacts && hasContactsAccess && includes(SearchCategory.Contacts)
    val contacts = if (useContacts) {
        produceState<List<SearchContact>?>(null, contactsSource) {
            contactsSource.observe().collect { value = it }
        }.value
    } else emptyList()
    // Reuse the launcher's calendar snapshot. Typing never reads the calendar provider.
    val searchEvents = SearchCategory.Calendar in categories && includes(SearchCategory.Calendar)
    val events = if (searchEvents) uiState.events else emptyList()
    val eventIndex = key(events) {
        produceState<EventSearchIndex?>(null) {
            value = withContext(Dispatchers.Default) { EventSearchIndex(events) }
        }.value
    }
    val allApps = remember(
        uiState.apps, uiState.privateContentVisible, uiState.settings.privateSpace,
        uiState.privateApps, uiState.shortcutApps, uiState.shownShortcutKeys,
    ) { uiState.allApps }
    val shortcutsEnabled = settings.enabled && settings.shortcuts
    val hiddenKeys = uiState.effectiveHiddenAppKeys
    val apps = remember(allApps, hiddenKeys, settings.hiddenApps, shortcutsEnabled) {
        allApps.filter { app ->
            app.folderId == null && (shortcutsEnabled || app.shortcut == null) &&
                (settings.hiddenApps || app.key !in hiddenKeys)
        }
    }
    val names = rememberAppSearchNames(apps)
    val allAppsByKey = remember(allApps) { allApps.associateBy { it.key } }
    val appsByKeySet = remember(apps) { apps.map { it.key }.toSet() }
    val searchShortcuts = shortcutsEnabled && query.isNotEmpty() && includes(SearchCategory.Shortcuts)
    val systemShortcuts = if (searchShortcuts && uiState.hasShortcutAccess) {
        val includePrivate = uiState.settings.privateSpace.exposesApps && uiState.privateSpace.accessible &&
            !uiState.privateSpace.locked
        val catalog = if (includePrivate) allApps else uiState.apps
        indexedShortcuts(actions, catalog, allAppsByKey, includePrivate)
    } else emptyList()
    val customShortcuts = if (searchShortcuts) settings.customShortcuts else emptyList()
    val customNames = remember(customShortcuts) {
        customShortcuts.associate { it.id to SearchNames(it.name) }
    }
    val indexingShortcuts by actions.searchShortcutsLoading.collectAsState()
    val local: List<SearchResult> = remember(apps, allAppsByKey, hiddenKeys, names, contacts, query, settings,
        systemShortcuts, eventIndex, category) {
        if (query.isEmpty()) {
            if (settings.suggestions && includes(SearchCategory.Apps)) {
                // Hidden apps are discoverable only through an explicit query.
                settings.recentApps(allAppsByKey, appsByKeySet - hiddenKeys).map { SearchResult.App(it) }
            } else emptyList()
        } else {
            val term = SearchQuery(query, settings.fuzzy)
            val matchedApps = apps.mapNotNull { app ->
                if (app.shortcut == null && !includes(SearchCategory.Apps) ||
                    app.shortcut != null && !includes(SearchCategory.Shortcuts)) return@mapNotNull null
                val score = names?.get(app.key)?.score(term) ?: return@mapNotNull null
                score to app
            }.sortedWith(compareBy<Pair<Int, LauncherApp>> { it.first }
                .thenByDescending { settings.appUseCounts[it.second.key] ?: 0 }
                .thenComparator { a, b -> LauncherAppOrder.compare(a.second, b.second) })
            val matchedAppKeys = matchedApps.mapTo(hashSetOf()) { it.second.key }
            val matchedShortcuts = systemShortcuts.mapNotNull { shortcut ->
                if (shortcut.app.key in matchedAppKeys) return@mapNotNull null
                shortcut.indexed.names.score(term)?.let { it to shortcut }
            }.sortedWith(compareBy<Pair<Int, SearchResult.Shortcut>> { it.first }
                .thenByDescending { settings.appUseCounts[it.second.app.key] ?: 0 }
                .thenComparator { a, b -> LauncherAppOrder.compare(a.second.app, b.second.app) })
                .take(10).map { it.second }
            val matchedCustom = customShortcuts.mapNotNull { shortcut ->
                // An app alias obeys the hidden-app filter exactly like a
                // regular app result: a hidden app stays hidden through its alias.
                if (shortcut.isApp) {
                    val targetKey = shortcut.appKey
                    if (targetKey == null || targetKey !in appsByKeySet) return@mapNotNull null
                }
                customNames.getValue(shortcut.id).score(term)?.let { it to shortcut }
            }.sortedBy { it.first }.map { SearchResult.Custom(it.second) }
            val matchedContacts = contacts.orEmpty().mapNotNull { contact ->
                contact.score(term)?.let { it to contact }
            }.sortedBy { it.first }
            val tools = includes(SearchCategory.Tools)
            val calculation = if (tools && settings.calculator) Calculator.evaluate(query)?.let { SearchResult.Calculation(query.trim(), it) } else null
            buildList {
                if (tools && settings.quickActions) SearchTools.quickAction(query)?.let { add(SearchResult.Tool(it, "quick")) }
                calculation?.let { add(it) }
                if (tools && settings.units) SearchTools.convert(query)?.let { add(SearchResult.Tool(it, "units")) }
                matchedApps.forEach { add(SearchResult.App(it.second)) }
                matchedShortcuts.forEach { add(it) }
                matchedCustom.forEach { add(it) }
                matchedContacts.forEach { add(SearchResult.Contact(it.second)) }
                eventIndex?.matches(term)?.forEach { add(SearchResult.Event(it)) }
            }
        }
    }
    val fileTerm = query.takeIf { it.isNotEmpty() && it.length <= 256 }
    val files = searchBatch(fileTerm?.takeIf { access.files && settings.files && includes(SearchCategory.Files) }, 100) {
        extension.files(query, cloud = false)
    }
    val cloud = searchBatch(fileTerm?.takeIf {
        access.cloud && settings.cloud && (category == SearchCategory.Cloud ||
            category == SearchCategory.All && allowCloudLookup(it))
    }, 400) {
        extension.files(query, cloud = true)
    }
    val currencyQuery = access.network && settings.currency && includes(SearchCategory.Tools) &&
        remember(query) { SearchTools.isCurrencyQuery(query) }
    val rates = searchBatch(Unit.takeIf { currencyQuery }, 250) { extension.rates() }
    val currency = remember(query, rates) {
        if (rates.values.isEmpty()) null else SearchTools.currency(query, rates.values)
    }
    val localReady = names != null && !uiState.isLoadingApps && !uiState.appLoadFailed &&
        contacts != null && (!searchShortcuts || !indexingShortcuts) && !files.pending && !files.failed &&
        (!searchEvents || eventIndex != null && uiState.scheduleStatus == ScheduleStatus.Ready)
    val offerWeb = settings.internet && includes(SearchCategory.Web) && query.isNotBlank()
    val source = settings.suggestionSource.resolve(settings.engine)
    val suggest = offerWeb && settings.webSuggestions && access.network && source != null &&
        allowSuggestions(query, category, localReady,
            local.isNotEmpty() || files.values.isNotEmpty() || currencyQuery)
    val web = searchBatch((query to source).takeIf { suggest }, 350) {
        extension.suggestions(query, checkNotNull(source))
    }
    val results = remember(local, files, cloud, currency, web, offerWeb) {
        buildList {
            addAll(local)
            if (currency != null) add(indexOfFirst { it !is SearchResult.Tool && it !is SearchResult.Calculation }
                .takeIf { it >= 0 } ?: size, SearchResult.Tool(currency, "currency"))
            files.values.forEach { add(SearchResult.File(it)) }
            cloud.values.forEach { add(SearchResult.File(it)) }
            web.values.forEach { add(SearchResult.Suggestion(it)) }
            if (offerWeb) add(SearchResult.Internet)
        }
    }
    // Network completions never replace the typed query as the keyboard's submit target.
    val first = results.firstOrNull { it !is SearchResult.Suggestion }
    val pending = files.pending || cloud.pending || web.pending || rates.pending
    val problem = when {
        files.failed -> R.string.search_file_failed
        cloud.failed -> R.string.search_cloud_failed
        currencyQuery && !rates.pending && currency == null -> R.string.search_rate_failed
        else -> null
    }
    fun open(result: SearchResult, bounds: Rect? = null) {
        keyboard?.hide()
        when (result) {
            is SearchResult.Event -> { actions.openEvent(result.event); onDismiss() }
            is SearchResult.Calculation -> {
                // Tapping the result copies it, so it can be pasted into a
                // message or a note; there is nothing to launch. The toast
                // only fires when the clipboard actually took the value, and
                // only on Android 12L and earlier: Android 13 and later
                // show a system clipboard confirmation instead.
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText(result.expression, result.result))
                    // Android 13 and later show a system clipboard
                    // confirmation, so the toast is only needed on
                    // Android 12L and earlier.
                    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                        Toast.makeText(context, context.getString(R.string.search_calculator_copied, result.result), Toast.LENGTH_SHORT).show()
                    }
                }
                onDismiss()
            }
            is SearchResult.App, is SearchResult.Shortcut -> {
                // A shortcut result is a LauncherApp with its shortcut set, so the
                // normal app launch path opens the shortcut itself.
                val app = if (result is SearchResult.App) result.app else (result as SearchResult.Shortcut).app
                val launch = actions.launchSearchApp
                if (launch != null) { onDismiss(); launch(app, bounds) } else onLaunch(app)
            }
            is SearchResult.Custom -> {
                val shortcut = result.shortcut
                if (shortcut.isApp) {
                    val target = allAppsByKey[shortcut.appKey]
                    if (target == null) {
                        Toast.makeText(context, R.string.app_unavailable, Toast.LENGTH_SHORT).show()
                    } else {
                        val launch = actions.launchSearchApp
                        if (launch != null) { onDismiss(); launch(target, bounds) } else onLaunch(target)
                    }
                } else {
                    val url = shortcut.url
                    val opened = url != null && runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        true
                    }.getOrDefault(false)
                    if (opened) onDismiss() else Toast.makeText(context, R.string.app_unavailable, Toast.LENGTH_SHORT).show()
                }
            }
            else -> {
                val opened = when (result) {
                    is SearchResult.Tool -> context.openTool(result.tool)
                    is SearchResult.Suggestion -> SearchLauncher.internet(context, result.text, settings)
                    is SearchResult.File -> extension.open(context, result.file)
                    is SearchResult.Contact -> SearchLauncher.contact(context, result.contact)
                    SearchResult.Internet -> SearchLauncher.internet(context, query, settings)
                }
                if (opened) onDismiss() else Toast.makeText(context, R.string.app_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val list = rememberLazyListState()
    val overscroll = rememberOverscrollEffect()
    val scrollConnection = rememberLauncherListGestureConnection(
        overscroll, list, uiState.settings.homeGestures.swipeSensitivity,
        canTrigger = { it == GraceButtonGesture.SwipeDown && transition == null && backProgress == 0f },
        onGesture = { keyboard?.hide(); onDismiss() },
    )
    // When a batch arrives above the existing browser row, LazyColumn otherwise keeps
    // that row anchored and slides the new first result underneath the search field.
    LaunchedEffect(query, category, results.firstOrNull()?.key) { list.requestScrollToItem(0) }
    val density = LocalDensity.current
    var searchBarHeight by remember { mutableStateOf(56.dp) }
    val showFilters = settings.filters && categories.size > 1
    var filterHeight by remember { mutableStateOf(48.dp) }
    val listTop = 12.dp + searchBarHeight / 2
    // The results reserve keyboard space with imePadding. Any remaining navigation-bar
    // space belongs inside the scrollable list so the last row can scroll clear of it.
    val bottomInset = WindowInsets.safeDrawing.exclude(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
    // Before Android 13, Back reaches the focused editor as a key before the activity dispatcher.
    val legacyBack = if (Build.VERSION.SDK_INT < 33) LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher else null
    // Wallpaper tint and window blur are owned by LauncherScreen, exactly as for the app list.
    Box(modifier.fillMaxSize().testTag("app_search").graphicsLayer {
        alpha = (if (transition != null) 1f else enterAlpha) * (1f - backProgress)
        translationY = 30.dp.toPx() * backProgress
    }.then(if (transition != null) Modifier.clearAndSetSemantics {} else Modifier)
        .then(if (legacyBack != null) Modifier.onPreInterceptKeyBeforeSoftKeyboard { event ->
            if (event.key != Key.Back) return@onPreInterceptKeyBeforeSoftKeyboard false
            if (event.type == KeyEventType.KeyUp && !event.nativeKeyEvent.isCanceled) legacyBack.onBackPressed()
            true
        } else Modifier)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .padding(top = stableStatusBarInset())
        .imePadding()) {
        // Clip at the field's widest part, where the overlaid pill conceals the
        // entire edge. Content padding preserves the first result's resting gap.
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = SearchHorizontalInset)
            .padding(top = listTop, bottom = if (showFilters) filterHeight + bottomInset else 0.dp)
            .testTag("app_search_results")
            .observeListGestures(scrollConnection)
            .overscroll(overscroll)
            .nestedScroll(scrollConnection)
            .graphicsLayer { alpha = transition?.searchResultsAlpha ?: 1f }, state = list,
            // The shared connection feeds both edges even when all results fit.
            overscrollEffect = null,
            contentPadding = PaddingValues(top = searchBarHeight / 2 + 16.dp, bottom = if (showFilters) 6.dp else 24.dp + bottomInset)) {
            if (query.isNotEmpty() && names != null && results.isEmpty() && !pending && problem == null) item {
                Text(stringResource(R.string.search_no_results), Modifier.padding(20.dp), color = appearance.text)
            }
            itemsIndexed(results, key = { _, result -> result.key }) { _, result ->
                val selected = first == result
                if (result is SearchResult.Tool) {
                    ToolResultRow(result.tool, first = selected) { open(result) }
                    return@itemsIndexed
                }
                val number = (result as? SearchResult.Contact)?.contact?.displayNumber(query)
                val label = when (result) {
                    is SearchResult.Event -> result.event.title
                    is SearchResult.File -> result.file.name
                    is SearchResult.Suggestion -> result.text
                    is SearchResult.App -> result.app.label
                    is SearchResult.Shortcut -> result.app.label
                    is SearchResult.Custom -> result.shortcut.name
                    is SearchResult.Contact -> result.contact.name
                    // The answer on its own: the expression is already
                    // visible in the search field, and a long expression in
                    // a single line can cut the answer off.
                    is SearchResult.Calculation -> result.result
                    SearchResult.Internet -> stringResource(R.string.search_internet_result)
                }
                val resultDisplay = when (result) {
                    is SearchResult.App -> result.app.effectiveDisplay(appearance)
                    is SearchResult.Shortcut -> result.app.effectiveDisplay(appearance)
                    is SearchResult.Custom -> result.shortcut.appKey?.let { allAppsByKey[it]?.effectiveDisplay(appearance) }
                    else -> null
                }
                val badge = when (result) {
                    is SearchResult.App -> result.app.takeIf { it.isArchived }?.let { stringResource(R.string.app_archived_label) }
                    is SearchResult.Shortcut -> result.ownerLabel
                    else -> null
                }
                val subtitle = when (result) {
                    is SearchResult.Event -> eventSubtitle(result.event)
                    is SearchResult.File -> fileSubtitle(result.file)
                    is SearchResult.Contact -> number
                    else -> null
                }
                SearchResultRow(label, result.key, first = selected, badge = badge, onClick = { open(result, it) },
                    subtitle = subtitle, trailing = {
                        when {
                            result is SearchResult.File && result.file.canCopy -> CopyAddressButton(result.key) {
                                extension.address(result.file)
                            }
                            number != null && settings.quickActions -> ContactActions(number, result.key) {
                                keyboard?.hide()
                                onDismiss()
                            }
                            result is SearchResult.Suggestion -> IconButton(onClick = {
                                queryState.setTextAndPlaceCursorAtEnd(result.text)
                            }, modifier = Modifier.testTag("fill:${result.text}")) {
                                Icon(painterResource(R.drawable.search_fill), stringResource(R.string.search_fill), tint = appearance.text)
                            }
                        }
                    },
                    hideIcon = resultDisplay?.style == IconDisplayStyle.Hidden,
                    onLongClick = (result as? SearchResult.App)?.let { { keyboard?.hide(); onDetails(it.app) } }) { iconModifier ->
                    when (result) {
                        is SearchResult.App -> AppIcon(result.app, iconModifier, size = 40.dp, display = resultDisplay!!)
                        is SearchResult.Shortcut -> AppIcon(result.app, iconModifier, size = 40.dp, display = resultDisplay!!)
                        is SearchResult.Custom -> {
                            val targetApp = result.shortcut.appKey?.let { allAppsByKey[it] }
                            if (targetApp != null) AppIcon(targetApp, iconModifier, size = 40.dp, display = resultDisplay!!)
                            else SearchGlyph(iconModifier, R.drawable.ms_link)
                        }
                        is SearchResult.File -> SearchGlyph(iconModifier, when {
                            result.file.directory -> R.drawable.ms_folder
                            result.file.source == "cloud" -> R.drawable.ms_cloud
                            else -> R.drawable.feed_article
                        })
                        is SearchResult.Event -> SearchGlyph(iconModifier, R.drawable.ms_calendar_month)
                        is SearchResult.Suggestion -> SearchGlyph(iconModifier, R.drawable.ms_search)
                        is SearchResult.Contact -> ContactAvatar(result.contact, contactsSource, iconModifier)
                        is SearchResult.Calculation -> Surface(modifier = iconModifier.size(40.dp), shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("=", color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    style = MaterialTheme.typography.titleLarge)
                            }
                        }
                        SearchResult.Internet -> SearchGlyph(iconModifier, R.drawable.ms_travel_explore)
                    }
                }
            }
            if (pending) item {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = appearance.text)
                }
            }
            if (problem != null) item {
                Text(stringResource(problem), Modifier.padding(16.dp), color = appearance.text)
            }
        }
        if (showFilters) SearchFilters(categories, category, Modifier.align(Alignment.BottomCenter)
            .graphicsLayer { alpha = transition?.searchResultsAlpha ?: 1f }
            .padding(bottom = bottomInset).onSizeChanged { filterHeight = with(density) { it.height.toDp() } }) { filter = it }
        LauncherSearchBar(
            queryState, stringResource(R.string.settings_search), "app_search_query",
            modifier = Modifier.padding(horizontal = SearchHorizontalInset).padding(top = 12.dp)
                .onSizeChanged { searchBarHeight = with(density) { it.height.toDp() } }
                .onGloballyPositioned { transition?.searchBounds = it.boundsInRoot() }
                .graphicsLayer { alpha = transition?.searchBarAlpha ?: 1f },
            autoFocus = requestKeyboard,
            onSearch = { first?.let { open(it) } },
            trailingIcon = {
                IconButton(onClick = { keyboard?.hide(); onSettings() }, modifier = Modifier.testTag("app_search_settings")) {
                    Icon(painterResource(R.drawable.ms_more_vert), stringResource(R.string.search_open_settings))
                }
            },
        )
    }
}

@Composable
private fun indexedShortcuts(
    actions: LauncherActions,
    catalog: List<LauncherApp>,
    allAppsByKey: Map<String, LauncherApp>,
    includePrivate: Boolean,
): List<SearchResult.Shortcut> {
    // Hidden apps can own searchable shortcuts. The catalog still enforces profile visibility.
    DisposableEffect(actions.searchShortcutApps) { onDispose(actions.pauseSearchShortcuts) }
    LaunchedEffect(actions.searchShortcutApps, catalog) { actions.ensureSearchShortcuts(catalog) }
    val groups by actions.searchShortcutApps.collectAsState()
    return remember(groups, allAppsByKey, includePrivate) {
        val seen = hashSetOf<String>()
        buildList {
            for ((ownerKey, shortcuts) in groups) {
                val owner = allAppsByKey[ownerKey] ?: continue
                if (owner.isPrivateSpace && !includePrivate) continue
                for (shortcut in shortcuts) {
                    if (shortcut.app.label.isNotBlank() && seen.add(shortcut.app.key)) {
                        add(SearchResult.Shortcut(shortcut, owner.label))
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(label: String, key: String, first: Boolean, badge: String? = null, hideIcon: Boolean = false, onClick: (Rect) -> Unit,
    subtitle: String?, trailing: @Composable () -> Unit, onLongClick: (() -> Unit)?, icon: @Composable (Modifier) -> Unit) {
    val appearance = LocalLauncherAppearance.current
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Row(Modifier.fillMaxWidth().heightIn(min = LauncherLayout.RowMinHeight).testTag(key)
        .clip(LauncherLayout.RowShape).combinedClickable(onClick = { onClick(bounds) }, onLongClick = onLongClick)
        .semantics { selected = first }.padding(horizontal = LauncherLayout.ContentInset, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (!hideIcon) {
            icon(Modifier.onGloballyPositioned { bounds = it.boundsInWindow() })
            Spacer(Modifier.width(LauncherLayout.IconLabelGap))
        }
        Column(Modifier.weight(1f).then(if (hideIcon) Modifier.onGloballyPositioned { bounds = it.boundsInWindow() } else Modifier)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f, fill = false).testTag(key + ":label"), color = appearance.text,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (first) FontWeight.Bold else FontWeight.Normal, shadow = appearance.textShadow),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (first) Box(Modifier.padding(start = 8.dp).size(5.dp).background(appearance.text, CircleShape).testTag("search_first_result_dot"))
                if (badge != null) Text(badge, Modifier.padding(start = 8.dp).testTag(key + ":badge"), color = appearance.text.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelMedium.copy(shadow = appearance.textShadow), maxLines = 1)
            }
            if (!subtitle.isNullOrBlank()) Text(subtitle, Modifier.testTag("$key:subtitle"),
                color = appearance.text.copy(alpha = .82f), style = MaterialTheme.typography.bodySmall.copy(shadow = appearance.textShadow),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
private fun ContactAvatar(contact: SearchContact, source: SearchContacts, modifier: Modifier) {
    val photo by produceState<ImageBitmap?>(null, contact.id, contact.photo, source) { value = source.photo(contact) }
    if (photo != null) Image(photo!!, null, modifier.size(40.dp).clip(CircleShape), contentScale = ContentScale.Crop)
    else Surface(modifier = modifier.size(40.dp), shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Box(contentAlignment = Alignment.Center) {
            val name = contact.name.trim()
            WithoutFontShadow {
                Text(if (name.isEmpty()) "?" else String(Character.toChars(name.codePointAt(0))).uppercase(), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}
