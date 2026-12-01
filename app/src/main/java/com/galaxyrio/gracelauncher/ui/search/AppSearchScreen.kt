package com.galaxyrio.gracelauncher.ui.search

import com.galaxyrio.gracelauncher.ui.theme.LocalFontShadowEnabled
import com.galaxyrio.gracelauncher.ui.theme.WithoutFontShadow

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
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
import androidx.compose.ui.unit.LayoutDirection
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
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay

private sealed interface SearchResult {
    val key: String
    data class App(val app: LauncherApp) : SearchResult { override val key = "app:" + app.key }
    data class Shortcut(val app: LauncherApp) : SearchResult { override val key = "shortcut:" + app.key }
    data class Custom(val shortcut: CustomShortcut) : SearchResult { override val key = "custom:" + shortcut.id }
    data class Contact(val contact: SearchContact) : SearchResult { override val key = "contact:" + contact.id }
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
    LaunchedEffect(transition) {
        // Give the hero a short head start, then let the IME enter alongside it.
        // Keep this true when the transition ends so focus is not requested twice.
        if (transition != null) delay(100)
        requestKeyboard = true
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
    val contacts by produceState(emptyList<SearchContact>(), settings.enabled, settings.contacts, hasContactsAccess) {
        value = emptyList()
        if (settings.enabled && settings.contacts && hasContactsAccess) contactsSource.observe().collect { value = it }
    }
    val apps = remember(uiState.allApps, uiState.effectiveHiddenAppKeys, settings.hiddenApps) {
        uiState.allApps.filter { it.folderId == null && (settings.hiddenApps || it.key !in uiState.effectiveHiddenAppKeys) }
    }
    val names = rememberAppSearchNames(apps)
    val allAppsByKey = remember(uiState.allApps) { uiState.allApps.associateBy { it.key } }
    // Keys of apps visible to search right now; hidden apps are absent here
    // exactly when the hidden-app filter is off.
    val appsByKeySet = remember(apps) { apps.map { it.key }.toSet() }
    // Shortcut owners are real apps, including apps inside folders: their
    // shortcuts stay searchable even though folder apps are not app results.
    // The index itself lives in the ViewModel, so it survives closing search
    // and is reused on the next open; owners whose repository cache was
    // invalidated (package or shortcut change) re-query then.
    val shortcutOwners = remember(uiState.allApps) { uiState.allApps.filter { it.shortcut == null } }
    var shortcutsRequested by remember { mutableStateOf(false) }
    LaunchedEffect(query) { if (query.isNotEmpty()) shortcutsRequested = true }
    LaunchedEffect(shortcutsRequested, shortcutOwners, settings.enabled, settings.shortcuts) {
        if (settings.enabled && settings.shortcuts && shortcutsRequested) actions.ensureSearchShortcuts(shortcutOwners)
    }
    // Nothing is scanned on an empty query: the index only starts loading
    // once a query has been typed, and results stream in as owners load.
    val shortcutApps by actions.searchShortcutApps.collectAsState()
    val flatShortcuts = remember(shortcutApps) { shortcutApps.values.flatten().distinctBy { it.key } }
    // Shortcut names are built once per shortcut, not once per keystroke or
    // per incremental load: only newly seen keys get a fresh SearchNames.
    val shortcutNamesCache = remember { mutableMapOf<String, SearchNames>() }
    val shortcutNames = remember(flatShortcuts) {
        flatShortcuts.associate { it.key to shortcutNamesCache.getOrPut(it.key) { it.searchNames() } }
    }
    // Owner badge by profile and package, not package alone: personal and
    // work profiles can share a package with different labels.
    val ownersByProfilePackage = remember(shortcutOwners) {
        shortcutOwners.associateBy { it.userSerial to it.packageName }
    }
    val results: List<SearchResult> = remember(apps, names, contacts, query, settings, hasContactsAccess, shortcutApps) {
        if (query.isEmpty()) {
            if (settings.suggestions) {
                val byKey = apps.associateBy { it.key }
                settings.recentAppKeys.mapNotNull(byKey::get).distinctBy { it.key }.take(5).map { SearchResult.App(it) }
            } else emptyList()
        } else {
            val term = SearchQuery(query, settings.fuzzy)
            val matchedApps = apps.mapNotNull { app ->
                val score = names?.get(app.key)?.score(term) ?: return@mapNotNull null
                score to app
            }.sortedWith(compareBy<Pair<Int, LauncherApp>> { it.first }
                .thenByDescending { settings.appUseCounts[it.second.key] ?: 0 }
                .thenComparator { a, b -> LauncherAppOrder.compare(a.second, b.second) })
            val matchedShortcuts = if (settings.shortcuts) {
                // Deduplicate by the shortcut's own key (profile, package, id):
                // the same shortcut can be reached through more than one owner
                // app, and a shortcut already shown as an app must not appear twice.
                val appKeys = matchedApps.map { it.second.key }.toSet()
                // No label comparison: a shortcut legitimately named after its
                // app is a real result, and labels can differ across profiles.
                flatShortcuts.filter { it.key !in appKeys }.mapNotNull { item ->
                    if (item.label.isBlank()) return@mapNotNull null
                    val score = shortcutNames[item.key]?.score(term) ?: return@mapNotNull null
                        // Launches are recorded under the full item key, so
                        // ranking must read the same key, not the package name.
                        Triple(score, settings.appUseCounts[item.key] ?: 0, item)
                    }.sortedWith(compareBy<Triple<Int, Int, LauncherApp>> { it.first }
                        .thenByDescending { it.second }
                        .thenComparator { a, b -> LauncherAppOrder.compare(a.third, b.third) })
                    .take(10).map { SearchResult.Shortcut(it.third) }
            } else emptyList()
            val matchedCustom = settings.customShortcuts.mapNotNull { shortcut ->
                // An app alias obeys the hidden-app filter exactly like a
                // regular app result: a hidden app stays hidden through its alias.
                if (shortcut.isApp) {
                    val targetKey = shortcut.appKey
                    if (targetKey == null || targetKey !in appsByKeySet) return@mapNotNull null
                }
                SearchNames(shortcut.name).score(term)?.let { it to shortcut }
            }.sortedBy { it.first }.map { SearchResult.Custom(it.second) }
            val matchedContacts = if (settings.contacts && hasContactsAccess) contacts.mapNotNull { contact ->
                contact.score(term)?.let { it to contact }
            }.sortedBy { it.first } else emptyList()
            buildList {
                matchedApps.forEach { add(SearchResult.App(it.second)) }
                matchedShortcuts.forEach { add(it) }
                matchedCustom.forEach { add(it) }
                matchedContacts.forEach { add(SearchResult.Contact(it.second)) }
                if (settings.internet) add(SearchResult.Internet)
            }
        }
    }
    fun open(result: SearchResult, bounds: Rect? = null) {
        keyboard?.hide()
        when (result) {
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
                    is SearchResult.Contact -> SearchLauncher.contact(context, result.contact)
                    SearchResult.Internet -> SearchLauncher.internet(context, query, settings)
                    else -> false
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
    LaunchedEffect(query) { list.requestScrollToItem(0) }
    val density = LocalDensity.current
    var searchBarHeight by remember { mutableStateOf(56.dp) }
    val listTop = 12.dp + searchBarHeight / 2
    // The IME resizes the viewport; navigation-bar space stays inside the list
    // so rows can draw behind the bar and still scroll fully above it.
    val bottomInset = WindowInsets.safeDrawing.exclude(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
    val backDistance = with(density) { 30.dp.toPx() } * if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    // Wallpaper tint and window blur are owned by LauncherScreen, exactly as for the app list.
    Box(modifier.fillMaxSize().testTag("app_search").graphicsLayer {
        alpha = (if (transition != null) 1f else enterAlpha) * (1f - backProgress)
        translationX = backDistance * backProgress
    }.then(if (transition != null) Modifier.clearAndSetSemantics {} else Modifier)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .padding(top = stableStatusBarInset())
        .imePadding().padding(horizontal = 16.dp)) {
        // Clip at the field's widest part, where the overlaid pill conceals the
        // entire edge. Content padding preserves the first result's resting gap.
        LazyColumn(Modifier.fillMaxSize().padding(top = listTop)
            .testTag("app_search_results")
            .observeListGestures(scrollConnection)
            .overscroll(overscroll)
            .nestedScroll(scrollConnection)
            .graphicsLayer { alpha = transition?.searchResultsAlpha ?: 1f }, state = list,
            // The shared connection feeds both edges even when all results fit.
            overscrollEffect = null,
            contentPadding = PaddingValues(top = searchBarHeight / 2 + 16.dp, bottom = 24.dp + bottomInset)) {
            if (query.isNotEmpty() && names != null && results.isEmpty()) item {
                Text(stringResource(R.string.search_no_results), Modifier.padding(20.dp), color = appearance.text)
            }
            itemsIndexed(results, key = { _, result -> result.key }) { index, result ->
                val label = when (result) {
                    is SearchResult.App -> result.app.label
                    is SearchResult.Shortcut -> result.app.label
                    is SearchResult.Custom -> result.shortcut.name
                    is SearchResult.Contact -> result.contact.name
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
                    is SearchResult.Shortcut -> ownersByProfilePackage[result.app.userSerial to result.app.packageName]?.label
                    else -> null
                }
                SearchResultRow(label, result.key, first = index == 0, badge = badge, onClick = { open(result, it) },
                    hideIcon = resultDisplay?.style == IconDisplayStyle.Hidden,
                    onLongClick = (result as? SearchResult.App)?.let { { keyboard?.hide(); onDetails(it.app) } }) { iconModifier ->
                    when (result) {
                        is SearchResult.App -> AppIcon(result.app, iconModifier, size = 40.dp, display = resultDisplay!!)
                        is SearchResult.Shortcut -> AppIcon(result.app, iconModifier, size = 40.dp, display = resultDisplay!!)
                        is SearchResult.Custom -> {
                            val targetApp = result.shortcut.appKey?.let { allAppsByKey[it] }
                            if (targetApp != null) AppIcon(targetApp, iconModifier, size = 40.dp, display = resultDisplay!!)
                            else Surface(modifier = iconModifier.size(40.dp), shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                                Box(contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ms_link), null, Modifier.size(24.dp)) }
                            }
                        }
                        is SearchResult.Contact -> ContactAvatar(result.contact, contactsSource, iconModifier)
                        SearchResult.Internet -> Surface(modifier = iconModifier.size(40.dp), shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                            Box(contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ms_travel_explore), null, Modifier.size(24.dp)) }
                        }
                    }
                }
            }
        }
        LauncherSearchBar(
            queryState, stringResource(R.string.settings_search), "app_search_query",
            modifier = Modifier.padding(top = 12.dp).onSizeChanged { searchBarHeight = with(density) { it.height.toDp() } }
                .onGloballyPositioned { transition?.searchBounds = it.boundsInRoot() }
                .graphicsLayer { alpha = transition?.searchBarAlpha ?: 1f },
            autoFocus = requestKeyboard,
            onSearch = { results.firstOrNull()?.let { open(it) } },
            trailingIcon = {
                IconButton(onClick = { keyboard?.hide(); onSettings() }, modifier = Modifier.testTag("app_search_settings")) {
                    Icon(painterResource(R.drawable.ms_more_vert), stringResource(R.string.search_open_settings))
                }
            },
        )
    }
}

@Composable
private fun SearchResultRow(label: String, key: String, first: Boolean, badge: String? = null, hideIcon: Boolean = false, onClick: (Rect) -> Unit,
    onLongClick: (() -> Unit)?, icon: @Composable (Modifier) -> Unit) {
    val appearance = LocalLauncherAppearance.current
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Row(Modifier.fillMaxWidth().heightIn(min = LauncherLayout.RowMinHeight).testTag(key)
        .clip(LauncherLayout.RowShape).combinedClickable(onClick = { onClick(bounds) }, onLongClick = onLongClick)
        .semantics { selected = first }.padding(LauncherLayout.ContentInset), verticalAlignment = Alignment.CenterVertically) {
        if (!hideIcon) {
            icon(Modifier.onGloballyPositioned { bounds = it.boundsInWindow() })
            Spacer(Modifier.width(LauncherLayout.IconLabelGap))
        }
        Row(Modifier.weight(1f).then(if (hideIcon) Modifier.onGloballyPositioned { bounds = it.boundsInWindow() } else Modifier),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f, fill = false).testTag(key + ":label"), color = appearance.text,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (first) FontWeight.Bold else FontWeight.Normal, shadow = appearance.textShadow),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (first) Box(Modifier.padding(start = 8.dp).size(5.dp).background(appearance.text, CircleShape).testTag("search_first_result_dot"))
            if (badge != null) Text(badge, Modifier.padding(start = 8.dp).testTag(key + ":badge"), color = appearance.text.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium.copy(shadow = appearance.textShadow), maxLines = 1)
        }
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
