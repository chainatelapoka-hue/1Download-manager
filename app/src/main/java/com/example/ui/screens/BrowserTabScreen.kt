package com.example.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppSettings
import com.example.data.MatchedExternalApp
import com.example.data.db.BookmarkEntity
import com.example.data.db.HistoryEntity
import com.example.model.BrowserTab
import com.example.model.SniffedMedia
import com.example.ui.MainViewModel
import com.example.ui.components.BookmarksAndHistorySheet
import com.example.ui.components.MediaPlayerModal
import com.example.ui.components.MultiTabBrowserWebView
import com.example.ui.components.SearchEnginePickerSheet
import com.example.ui.components.SniffedMediaSheet
import com.example.ui.components.TabsManagerSheet

@Composable
fun BrowserTabScreen(
    viewModel: MainViewModel,
    activeTab: BrowserTab,
    tabs: List<BrowserTab>,
    addressInput: String,
    settings: AppSettings,
    matchedApp: MatchedExternalApp?,
    sniffedMedia: List<SniffedMedia>,
    blockedAdsCount: Int,
    bookmarks: List<BookmarkEntity>,
    history: List<HistoryEntity>,
    onShowMessage: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    var showEnginePicker by remember { mutableStateOf(false) }
    var showTabsSheet by remember { mutableStateOf(false) }
    var showSnifferSheet by remember { mutableStateOf(false) }
    var showLibrarySheet by remember { mutableStateOf(false) }
    var previewMedia by remember { mutableStateOf<SniffedMedia?>(null) }

    val isBookmarked = bookmarks.any { it.url == activeTab.url && activeTab.url.isNotBlank() }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Browser Omnibox + Action Strip
        Surface(
            color = if (activeTab.isIncognito) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            },
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        border = BorderStroke(
                            1.dp,
                            if (isFocused) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 42.dp, height = 34.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .clickable { showEnginePicker = true }
                                    .padding(5.dp)
                                    .testTag("engine_picker_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(settings.selectedEngine.drawableRes),
                                    contentDescription = stringResource(R.string.cd_search_engine_picker),
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            Icon(
                                imageVector = when {
                                    activeTab.isIncognito -> Icons.Rounded.VisibilityOff
                                    activeTab.isHome -> Icons.Rounded.Search
                                    activeTab.url.startsWith("https://") -> Icons.Rounded.Lock
                                    else -> Icons.Rounded.Public
                                },
                                contentDescription = null,
                                tint = when {
                                    activeTab.isIncognito -> MaterialTheme.colorScheme.tertiary
                                    !activeTab.isHome && activeTab.url.startsWith("https://") -> MaterialTheme.colorScheme.tertiary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(16.dp)
                            )

                            Spacer(modifier = Modifier.width(6.dp))

                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (addressInput.isEmpty()) {
                                    Text(
                                        text = if (activeTab.isIncognito) "Incognito search or URL"
                                        else stringResource(R.string.address_bar_placeholder),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = addressInput,
                                    onValueChange = viewModel::onAddressInputChanged,
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Go
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onGo = {
                                            focusManager.clearFocus()
                                            viewModel.submitAddressOrSearch(addressInput)
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onFocusChanged { isFocused = it.isFocused }
                                        .testTag("address_input")
                                )
                            }

                            if (isFocused && addressInput.isNotEmpty()) {
                                IconButton(
                                    onClick = { viewModel.onAddressInputChanged("") },
                                    modifier = Modifier.size(40.dp).testTag("clear_address_button")
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_clear_address), modifier = Modifier.size(18.dp))
                                }
                            } else {
                                IconButton(
                                    onClick = viewModel::reloadOrStop,
                                    modifier = Modifier.size(40.dp).testTag("reload_button")
                                ) {
                                    Icon(
                                        imageVector = if (activeTab.isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                        contentDescription = stringResource(if (activeTab.isLoading) R.string.cd_stop_loading else R.string.cd_reload_page),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Tab Switcher Badge Button
                    Surface(
                        onClick = { showTabsSheet = true },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant),
                        color = Color.Transparent,
                        modifier = Modifier.size(width = 36.dp, height = 34.dp).testTag("tab_switcher_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = tabs.size.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Compact Browser Action Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp)
                        .padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { viewModel.goBack() },
                            enabled = activeTab.canGoBack || !activeTab.isHome,
                            modifier = Modifier.size(40.dp).testTag("nav_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_nav_back), modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = viewModel::goForward,
                            enabled = activeTab.canGoForward,
                            modifier = Modifier.size(40.dp).testTag("nav_forward_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = stringResource(R.string.cd_nav_forward), modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = viewModel::goHome,
                            modifier = Modifier.size(40.dp).testTag("nav_home_button")
                        ) {
                            Icon(
                                Icons.Rounded.Home,
                                contentDescription = stringResource(R.string.cd_nav_home),
                                tint = if (activeTab.isHome) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = viewModel::toggleCurrentBookmark,
                            enabled = !activeTab.isHome,
                            modifier = Modifier.size(40.dp).testTag("toggle_bookmark_button")
                        ) {
                            Icon(
                                imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                contentDescription = "Bookmark page",
                                tint = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (settings.adblockEnabled) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Icon(Icons.Rounded.Shield, contentDescription = "Ads blocked", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = blockedAdsCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.setWebDarkMode(!settings.webDarkMode) },
                            modifier = Modifier.size(40.dp).testTag("web_dark_mode_button")
                        ) {
                            Icon(
                                Icons.Rounded.DarkMode,
                                contentDescription = "Toggle web page dark mode",
                                tint = if (settings.webDarkMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = { showLibrarySheet = true },
                            modifier = Modifier.size(40.dp).testTag("bookmarks_history_button")
                        ) {
                            Icon(Icons.Rounded.Bookmarks, contentDescription = "Bookmarks and history", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Contextual Open-in-App banner
                AnimatedVisibility(
                    visible = matchedApp != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    matchedApp?.let { match ->
                        Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.open_in_app_action, match.appLabel),
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = {
                                        if (!viewModel.openMatchedExternalApp()) {
                                            onShowMessage("No compatible app found")
                                        }
                                    }) { Text("Open") }
                                    IconButton(onClick = viewModel::dismissMatchedApp, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            }
        }

        // WebView Area with LinearProgressIndicator pinned at the very top + Floating Sniffer Button
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            MultiTabBrowserWebView(
                activeTab = activeTab,
                tabs = tabs,
                settings = settings,
                homepageRenderer = viewModel.homepageRenderer,
                commands = viewModel.webCommands,
                onPageStarted = viewModel::onWebPageStarted,
                onPageFinished = viewModel::onWebPageFinished,
                onProgressChanged = viewModel::onWebProgressChanged,
                onAutoSuggestionRequested = viewModel::onSearchAutoSuggestionRequested,
                onBannerTileClicked = viewModel::onBannerTileClicked,
                onMediaSniffed = viewModel::onMediaSniffed,
                onAdBlocked = viewModel::onAdBlocked,
                onDownloadRequested = { url, name, mime ->
                    viewModel.prepareDownloadDialog(url, name, mime)
                },
                onCacheClearedFeedback = { onShowMessage("Browser cache cleared") },
                modifier = Modifier.fillMaxSize()
            )

            // LinearProgressIndicator at the top of the WebView area updating with page load progress
            val animatedProgress by animateFloatAsState(
                targetValue = (activeTab.progress.coerceIn(0, 100) / 100f),
                label = "webview_progress"
            )
            if (activeTab.isLoading && activeTab.progress in 1..99) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.TopCenter)
                        .testTag("webview_linear_progress")
                )
            }

            // Floating Media Sniffer Download Button
            androidx.compose.animation.AnimatedVisibility(
                visible = sniffedMedia.isNotEmpty() && !activeTab.isHome,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                ExtendedFloatingActionButton(
                    onClick = { showSnifferSheet = true },
                    icon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                    text = { Text("Media (${sniffedMedia.size})") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("sniffer_fab")
                )
            }
        }
    }

    if (showEnginePicker) {
        SearchEnginePickerSheet(
            selectedEngine = settings.selectedEngine,
            onSelectEngine = { viewModel.setSearchEngine(it); showEnginePicker = false },
            onDismiss = { showEnginePicker = false }
        )
    }

    if (showTabsSheet) {
        TabsManagerSheet(
            tabs = tabs,
            activeTabId = activeTab.id,
            onSelectTab = viewModel::switchTab,
            onCloseTab = viewModel::closeTab,
            onNewTab = { incognito -> viewModel.openNewTab(incognito) },
            onDismiss = { showTabsSheet = false }
        )
    }

    if (showSnifferSheet) {
        SniffedMediaSheet(
            mediaList = sniffedMedia,
            onPlayMedia = { previewMedia = it },
            onDownloadMedia = { media ->
                viewModel.prepareDownloadDialog(media.url, media.fileName, media.mimeType)
            },
            onDismiss = { showSnifferSheet = false }
        )
    }

    if (showLibrarySheet) {
        BookmarksAndHistorySheet(
            bookmarks = bookmarks,
            history = history,
            onOpenUrl = viewModel::openUrlInActiveTab,
            onDeleteBookmark = viewModel::deleteBookmark,
            onDeleteHistory = viewModel::deleteHistoryItem,
            onClearHistory = viewModel::clearHistory,
            onDismiss = { showLibrarySheet = false }
        )
    }

    previewMedia?.let { media ->
        MediaPlayerModal(
            title = media.fileName,
            mediaUri = Uri.parse(media.url),
            onDismiss = { previewMedia = null }
        )
    }
}
