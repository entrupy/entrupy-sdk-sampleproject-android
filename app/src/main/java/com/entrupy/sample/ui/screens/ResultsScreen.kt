package com.entrupy.sample.ui.screens

import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.entrupy.sample.history.AuthenticationHistory
import com.entrupy.sample.ui.theme.AccentGold
import com.entrupy.sample.ui.theme.Background
import com.entrupy.sample.ui.theme.Border
import com.entrupy.sample.ui.theme.TextSecondary
import com.entrupy.sdk.app.EntrupyApp
import com.entrupy.sdk.features.marketedge.model.MarketEdgeViewConfiguration
import com.entrupy.sdk.listeners.DetailViewCallback
import com.entrupy.sdk.listeners.FlagViewCallback
import com.entrupy.sdk.listeners.MarketEdgeViewCallback
import com.entrupy.sdk.listeners.SetFlagCallback
import com.entrupy.sdk.model.EntrupyCaptureResult
import com.entrupy.sdk.model.EntrupyDetailViewConfiguration
import com.entrupy.sdk.model.EntrupyFlagId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

private const val TAG = "EntrupySampleApp"

/**
 * The user's past authentications, like the Results tab of the iOS sample.
 *
 * Tap a row to open its result in the SDK. A row also offers Retake when the item has an open
 * retake request, Market Edge when the item supports it, and Flag Result or Clear Flag when the
 * result can be flagged. As in the iOS sample, Flag Result opens the SDK's flag view with
 * `displayFlagViewForItem`, and Clear Flag calls `setFlag`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultsScreen(modifier: Modifier = Modifier) {
    val entrupyApp = remember { EntrupyApp.sharedInstance() }
    val history = remember { AuthenticationHistory(entrupyApp) }
    val isAuthorized = remember { entrupyApp.isAuthorizationValid() }

    // Reload each time the tab opens, so a capture or a retake done meanwhile shows up.
    LaunchedEffect(isAuthorized) { if (isAuthorized) history.reload() }

    Column(modifier = modifier.fillMaxSize().background(Background)) {
        Text(
            text = "Results",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
        )

        if (!isAuthorized) {
            Message("Log in on the Home tab to see your results.")
            return
        }

        history.totalCount?.let { total ->
            Text(
                text = "$total authentications in the last 30 days",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        PullToRefreshBox(
            isRefreshing = history.isRefreshing,
            onRefresh = history::reload,
            modifier = Modifier.fillMaxSize(),
        ) {
            val errorMessage = history.errorMessage
            when {
                history.items.isEmpty() && history.isLastPage ->
                    PullableMessage { Message("No authentications found.") }
                history.items.isEmpty() && errorMessage != null ->
                    PullableMessage { ErrorMessage(errorMessage, onRetry = history::reload) }
                else -> HistoryList(entrupyApp, history)
            }
        }
    }
}

@Composable
private fun HistoryList(entrupyApp: EntrupyApp, history: AuthenticationHistory) {
    val listState = rememberLazyListState()
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(listState) {
        listState.nextPageWanted(history).collect { history.loadNextPage() }
    }
    LaunchedEffect(FlagRequests.changes) { if (FlagRequests.changes > 0) history.reload() }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        itemsIndexed(history.items, key = { _, item -> item.entrupyId }) { index, item ->
            AuthenticationRow(
                item = item,
                onOpen = { entrupyApp.openDetailView(appContext, item.entrupyId) },
                onRetake = { entrupyApp.openSafely("retake") { startRetakeCapture(item.entrupyId) } },
                onMarketEdge = { entrupyApp.openMarketEdgeView(appContext, item.entrupyId) },
                isFlagLoading = FlagRequests.loadingId == item.entrupyId,
                onFlag = {
                    FlagRequests.loadingId = item.entrupyId
                    if (item.status?.flag?.isFlagged == true) {
                        entrupyApp.clearFlag(appContext, item.entrupyId)
                    } else {
                        entrupyApp.openFlagView(appContext, item.entrupyId)
                    }
                },
            )
            if (index < history.items.lastIndex) HorizontalDivider(color = Border)
        }
        // While refreshing, the pull indicator is the only spinner.
        if (!history.isLastPage && !history.isRefreshing) {
            item {
                val errorMessage = history.errorMessage
                if (errorMessage != null) {
                    ErrorMessage(errorMessage, onRetry = history::loadNextPage)
                } else {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentGold, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthenticationRow(
    item: EntrupyCaptureResult,
    onOpen: () -> Unit,
    onRetake: () -> Unit,
    onMarketEdge: () -> Unit,
    isFlagLoading: Boolean,
    onFlag: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.entrupyId,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = item.statusLine(),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            item.properties?.brand?.displayName?.let {
                Text(text = it, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
        // The SDK documentation lists other ways to know if an item has an open retake request.
        if (item.batchRequest?.customerState == "batch_open") {
            TextButton(onClick = onRetake) { Text("Retake", color = AccentGold) }
        }
        if (item.moreDetails?.catalogInsights?.supported == true) {
            TextButton(onClick = onMarketEdge) { Text("Market Edge", color = AccentGold) }
        }
        item.status?.flag?.takeIf { it.isFlaggable }?.let { flag ->
            if (isFlagLoading) {
                CircularProgressIndicator(color = AccentGold, modifier = Modifier.padding(12.dp).size(20.dp))
            } else {
                TextButton(onClick = onFlag) {
                    Text(if (flag.isFlagged) "Clear Flag" else "Flag Result", color = AccentGold)
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = TextSecondary,
        )
    }
}

/** The result header, plus the flag when the result is flagged or resolved, like iOS. */
private fun EntrupyCaptureResult.statusLine(): String {
    val header = status?.result?.display?.header ?: status?.result?.rawId.orEmpty()
    val flag = status?.flag?.id ?: EntrupyFlagId.NONE
    return if (flag == EntrupyFlagId.NONE) header else "$header (${flag.name.lowercase()})"
}

/** Scrolls, so a pull to refresh still reaches an empty or failed list. */
@Composable
private fun PullableMessage(content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { content() }
}

@Composable
private fun Message(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = TextSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
    )
}

@Composable
private fun ErrorMessage(text: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onRetry) { Text("Retry", color = AccentGold) }
    }
}

/** The SDK throws if it was not initialized, so a tap never crashes the sample. */
private fun EntrupyApp.openSafely(screen: String, open: EntrupyApp.() -> Unit) {
    runCatching { open() }.onFailure { Log.e(TAG, "Could not open $screen", it) }
}

/**
 * Opens the item's result in the SDK, like the iOS sample. Every part of the screen is on here;
 * turn one off in [EntrupyDetailViewConfiguration] to leave it out. Takes the application context,
 * as the callback can outlive the screen that opened the view.
 */
private fun EntrupyApp.openDetailView(appContext: Context, entrupyId: String) {
    val configuration =
        EntrupyDetailViewConfiguration(
            displayTimeline = true,
            displayUploadedImages = true,
            enableFlagging = true,
            enableItemDetailEdit = true,
        )
    openSafely("detail") {
        displayDetailViewForItem(
            entrupyId = entrupyId,
            configuration = configuration,
            callback =
                object : DetailViewCallback {
                    override fun onDetailViewDisplayed(entrupyId: String) {
                        Log.d(TAG, "Detail view displayed for $entrupyId")
                    }

                    override fun onDetailViewDismissed(entrupyId: String) {
                        Log.d(TAG, "Detail view dismissed for $entrupyId")
                    }

                    override fun onDetailViewError(
                        entrupyId: String,
                        errorCode: Int,
                        description: String,
                        localizedDescription: String,
                    ) {
                        Log.w(TAG, "Detail view error for $entrupyId ($errorCode): $description")
                        Toast.makeText(appContext, localizedDescription, Toast.LENGTH_LONG).show()
                    }
                },
        )
    }
}

/** Opens the item's Market Edge in the SDK with every section, like the iOS sample. */
private fun EntrupyApp.openMarketEdgeView(appContext: Context, entrupyId: String) {
    openSafely("Market Edge") {
        displayMarketEdgeView(
            entrupyId = entrupyId,
            configuration = MarketEdgeViewConfiguration(),
            callback =
                object : MarketEdgeViewCallback {
                    override fun onMarketEdgeViewDisplayed(entrupyId: String) {
                        Log.d(TAG, "Market Edge view displayed for $entrupyId")
                    }

                    override fun onMarketEdgeViewDismissed(entrupyId: String) {
                        Log.d(TAG, "Market Edge view dismissed for $entrupyId")
                    }

                    override fun onMarketEdgeViewError(
                        entrupyId: String,
                        errorCode: Int,
                        description: String,
                        localizedDescription: String,
                    ) {
                        Log.w(TAG, "Market Edge view error for $entrupyId ($errorCode): $description")
                        Toast.makeText(appContext, localizedDescription, Toast.LENGTH_LONG).show()
                    }
                },
        )
    }
}

/**
 * The flag request in flight. The SDK holds a callback until the request ends, which can be after
 * a rotation recreated this screen, so callbacks report here rather than to one screen's state.
 */
private object FlagRequests {
    /** The row whose flag view is loading or whose flag is clearing, like the iOS sample's loader. */
    var loadingId by mutableStateOf<String?>(null)

    /** Counts the flags set or cleared, so the list on screen reloads after each. */
    var changes by mutableIntStateOf(0)

    fun done() {
        loadingId = null
    }

    fun changed() {
        done()
        changes++
    }
}

/**
 * Opens the SDK's flag view, like the iOS sample. The SDK loads the item, shows its reasons and
 * sends the flag; an item with no reasons is flagged without the dialog. Takes the application
 * context, as the callback can outlive the screen that opened the view.
 */
private fun EntrupyApp.openFlagView(appContext: Context, entrupyId: String) {
    runCatching {
            displayFlagViewForItem(
                entrupyId = entrupyId,
                callback =
                    object : FlagViewCallback {
                        private var isDisplayed = false

                        override fun onFlagViewDisplayed(entrupyId: String) {
                            isDisplayed = true
                            FlagRequests.done()
                        }

                        override fun onFlagSubmitted(entrupyId: String) = FlagRequests.changed()

                        override fun onFlagViewCancelled(entrupyId: String) = FlagRequests.done()

                        override fun onFlagViewError(
                            entrupyId: String,
                            errorCode: Int,
                            description: String,
                            localizedDescription: String,
                        ) {
                            Log.w(TAG, "Flag view error for $entrupyId ($errorCode): $description")
                            // Once displayed, a failed flag is shown in the dialog, which stays open.
                            if (isDisplayed) return
                            FlagRequests.done()
                            Toast.makeText(appContext, localizedDescription, Toast.LENGTH_LONG).show()
                        }
                    },
            )
        }
        .onFailure {
            FlagRequests.done()
            Log.e(TAG, "Could not open the flag view", it)
        }
}

/** Clears the flag right away, like the iOS sample. Clearing needs no reason. */
private fun EntrupyApp.clearFlag(appContext: Context, entrupyId: String) {
    setFlag(
        flag = false,
        entrupyId = entrupyId,
        callback =
            object : SetFlagCallback {
                override fun onFlagSet(entrupyId: String, flag: Boolean) = FlagRequests.changed()

                override fun onSetFlagError(
                    entrupyId: String,
                    flag: Boolean,
                    errorCode: Int,
                    description: String,
                ) {
                    FlagRequests.done()
                    Toast.makeText(appContext, "$description ($errorCode)", Toast.LENGTH_LONG).show()
                }
            },
    )
}

/**
 * Each time the footer is on screen while a next page can be asked for. That turns true again once
 * a load ends, so a refresh that brings back as many items as before still pages on. Only a layout
 * that already holds the current items counts, so one drawn before a page arrived cannot ask for
 * one more. The footer is the last item and has no key: with one, the list would hold it on screen
 * while the first page lands above it.
 */
private fun LazyListState.nextPageWanted(history: AuthenticationHistory): Flow<Unit> =
    snapshotFlow {
            val layout = layoutInfo
            layout.totalItemsCount == history.items.size + 1 &&
                layout.visibleItemsInfo.lastOrNull()?.index == history.items.size &&
                !history.isLoading &&
                !history.isLastPage &&
                history.errorMessage == null
        }
        .distinctUntilChanged()
        .filter { it }
        .map {}
