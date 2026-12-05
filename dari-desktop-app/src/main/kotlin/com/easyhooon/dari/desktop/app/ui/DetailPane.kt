package com.easyhooon.dari.desktop.app.ui

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.easyhooon.dari.desktop.app.DetailLoad
import com.easyhooon.dari.desktop.app.ExportFormat
import com.easyhooon.dari.desktop.app.MessageExport
import com.easyhooon.dari.desktop.app.isMacOs
import com.easyhooon.dari.desktop.app.ui.json.JsonPayload
import com.easyhooon.dari.desktop.app.ui.theme.Dari
import com.easyhooon.dari.desktop.app.ui.theme.DariMetrics
import com.easyhooon.dari.inspector.protocol.WireMessageDetail
import com.easyhooon.dari.inspector.protocol.WireMessageSummary
import com.easyhooon.dari.inspector.protocol.WirePayloadMetadata
import com.easyhooon.dari.inspector.protocol.deliveryLabel
import com.easyhooon.dari.inspector.protocol.deliveryLabelRefreshIn
import com.easyhooon.dari.inspector.protocol.deliverySentAt
import com.easyhooon.dari.inspector.protocol.webHostLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Everything for one message on a single screen: a one-line summary, then the request and
 * response bodies side by side (stacked when the pane is narrow), each scrolling on its own.
 */
@Composable
fun DetailPane(
    detail: WireMessageDetail?,
    detailLoad: DetailLoad?,
    jsonFoldingEnabled: Boolean,
    onCopy: (onCopied: () -> Unit) -> Unit,
    onCopyPayload: (text: String, what: String) -> Unit,
    onSave: (ExportFormat) -> Unit,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    newerCount: Int = 0,
    onShowLatest: () -> Unit = {},
    searchQuery: String = "",
) {
    Column(modifier.background(Dari.colors.surface)) {
        if (detail == null) {
            val emptyModifier = Modifier.fillMaxWidth().weight(1f)
            when (detailLoad) {
                DetailLoad.Loading -> EmptyState("Loading details…", null, emptyModifier)
                DetailLoad.Slow -> EmptyState(
                    "Waiting for the app…",
                    "The app may be in the background, where the system pauses it. Bring it to the foreground.",
                    emptyModifier,
                )
                // A backgrounded app is frozen by Android and stops answering until it is brought back.
                DetailLoad.Failed -> EmptyState(
                    "Couldn't load details",
                    "The app may be in the background. Bring it to the foreground and retry.",
                    emptyModifier,
                ) { QuietButton("Retry", onClick = onRetry) }
                null -> EmptyState("Select a message", "Its request and response appear here.", emptyModifier)
            }
            return@Column
        }
        val summary = detail.summary
        SelectionContainer {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusMark(summary.status)
                    Text(directionLabel(summary.direction), style = Dari.type.codeCaption, color = Dari.colors.textSecondary)
                    Text(
                        summary.displayName ?: summary.handlerName,
                        style = Dari.type.title,
                        color = Dari.colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    // The detail stays on the message being read (as in Charles or Chrome DevTools);
                    // newer arrivals are counted here instead of replacing it.
                    if (newerCount > 0) NewerHint(newerCount, onShowLatest)
                    ExportMenu(onCopy, onSave)
                    QuietButton("✕", onClick = onClose, contentDescription = "Close details")
                }
                Text(
                    summaryLine(detail, rememberDeliveryNow(detail.summary)),
                    style = Dari.type.codeCaption,
                    color = Dari.colors.textTertiary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Dari.colors.border))
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val request: @Composable (Modifier) -> Unit = {
                PayloadColumn(
                    "Request",
                    detail.requestData,
                    summary.requestSizeBytes,
                    detail.requestDataTruncated,
                    detail.requestPayloadMetadata,
                    jsonFoldingEnabled,
                    searchQuery,
                    onCopyPayload,
                    it,
                )
            }
            val response: @Composable (Modifier) -> Unit = {
                PayloadColumn(
                    "Response",
                    detail.responseData,
                    summary.responseSizeBytes,
                    detail.responseDataTruncated,
                    detail.responsePayloadMetadata,
                    jsonFoldingEnabled,
                    searchQuery,
                    onCopyPayload,
                    it,
                )
            }
            if (maxWidth >= SIDE_BY_SIDE_MIN_WIDTH) {
                Row(Modifier.fillMaxSize()) {
                    request(Modifier.weight(1f).fillMaxHeight())
                    Box(Modifier.width(1.dp).fillMaxHeight().background(Dari.colors.border))
                    response(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    request(Modifier.weight(1f).fillMaxWidth())
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Dari.colors.border))
                    response(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun NewerHint(count: Int, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Text(
        "$count new · Show latest",
        style = Dari.type.label,
        color = Dari.colors.accent,
        maxLines = 1,
        modifier = Modifier
            .background(Dari.colors.accent.copy(alpha = if (hovered) 0.18f else 0.1f), RoundedCornerShape(DariMetrics.radius))
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** The in-app detail screen's share and save actions, desktop style. */
@Composable
private fun ExportMenu(onCopy: (onCopied: () -> Unit) -> Unit, onSave: (ExportFormat) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // The menu closes on click, so the button confirms the copy instead, once it has succeeded.
    var copied by remember { mutableStateOf(false) }
    // Keyed on a count, not on `copied`, so each copy restarts the timer.
    var copies by remember { mutableIntStateOf(0) }
    LaunchedEffect(copies) {
        if (copies == 0) return@LaunchedEffect
        copied = true
        delay(COPIED_FEEDBACK_MILLIS)
        copied = false
    }
    Box {
        QuietButton(if (copied) "✓ Copied" else "Export", onClick = { open = true }, dropdown = !copied)
        DariMenu(expanded = open, onDismiss = { open = false }) {
            DariMenuItem("Copy as Text", onClick = {
                open = false
                onCopy { copies++ }
            })
            DariMenuItem("Save as Text…", onClick = {
                open = false
                onSave(ExportFormat.TEXT)
            })
            DariMenuItem("Save as JSON…", onClick = {
                open = false
                onSave(ExportFormat.JSON)
            })
        }
    }
}

/** Shown instead of the payload when a protobuf body couldn't be decoded, mirroring the app's Raw tab notes. */
@Composable
private fun ProtobufNotice(status: String, originalSizeBytes: Int) {
    val (title, hint) = when (status) {
        "DECODER_UNAVAILABLE" ->
            "No protobuf decoder" to
                "Register a ProtobufPayloadDecoder in the app to see its fields."
        else -> "Protobuf decoding failed" to "The decoder threw for this payload."
    }
    Column(
        Modifier.fillMaxWidth()
            .background(Dari.colors.codeBackground, RoundedCornerShape(DariMetrics.radius))
            .border(1.dp, Dari.colors.border, RoundedCornerShape(DariMetrics.radius))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = Dari.type.label, color = Dari.colors.warning)
        Text(hint, style = Dari.type.caption, color = Dari.colors.textSecondary)
        Text(
            "Raw bytes (${formatBytes(originalSizeBytes)}) stay on the device: open the in-app viewer's Raw tab for hex and Base64.",
            style = Dari.type.caption,
            color = Dari.colors.textTertiary,
        )
    }
}

private const val DECODED = "DECODED"

// Recomposes once the grace period ends, so a pending message turns into not confirmed without another update.
@Composable
private fun rememberDeliveryNow(summary: WireMessageSummary): Long {
    val sentAt = deliverySentAt(summary.direction, summary.requestTimestamp, summary.responseTimestamp)
    val now by produceState(System.currentTimeMillis(), summary.delivery, sentAt) {
        // produceState keeps its value across key changes, so start from a fresh clock.
        value = System.currentTimeMillis()
        deliveryLabelRefreshIn(summary.delivery, sentAt, value)?.let { wait ->
            delay(wait)
            value = System.currentTimeMillis()
        }
    }
    return now
}

private fun summaryLine(detail: WireMessageDetail, now: Long): String {
    val s = detail.summary
    return listOfNotNull(
        s.handlerName.takeIf { s.displayName != null },
        s.tag,
        s.pageUrl,
        webHostLabel(s.webHost),
        deliveryLabel(s.delivery, deliverySentAt(s.direction, s.requestTimestamp, s.responseTimestamp), now),
        s.requestId,
        formatTime(s.requestTimestamp),
        durationLabel(s),
    ).joinToString("  ·  ")
}

@OptIn(ExperimentalComposeUiApi::class) // onPointerEvent
@Composable
private fun PayloadColumn(
    title: String,
    data: String?,
    sizeBytes: Int,
    truncated: Boolean,
    metadata: WirePayloadMetadata?,
    jsonFoldingEnabled: Boolean,
    query: String,
    onCopy: (text: String, what: String) -> Unit,
    modifier: Modifier,
) {
    // Compose Desktop's verticalScroll takes mouse drags as scroll gestures, which blocked drag-selecting
    // payload text. Drag is left to selection; the wheel, trackpad and scrollbar scroll instead.
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val wheelStep = with(density) { (if (isMacOs) 10.dp else 48.dp).toPx() }
    // Scrolls to the first match once per payload and query, not on every later layout.
    var content by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var scrolledToMatch by remember(data, query) { mutableStateOf(false) }
    val scrollToMatch: (LayoutCoordinates) -> Unit = { match ->
        if (!scrolledToMatch) {
            scrolledToMatch = true
            scope.launch {
                val parent = content?.takeIf { it.isAttached && match.isAttached } ?: return@launch
                val top = parent.localPositionOf(match, Offset.Zero).y - with(density) { MATCH_TOP_MARGIN.toPx() }
                scroll.scrollTo(top.toInt().coerceAtLeast(0))
            }
        }
    }
    Box(modifier) {
        Column(
            Modifier.fillMaxSize()
                .onPointerEvent(PointerEventType.Scroll) { event ->
                    val delta = event.changes.first().scrollDelta.y * wheelStep
                    scope.launch { scroll.scrollBy(delta) }
                }
                .verticalScroll(scroll, enabled = false)
                .onPlaced { content = it }
                .padding(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = Dari.type.label, color = Dari.colors.text)
                metadata?.let { Badge(it.contentType) }
                val meta = listOfNotNull(
                    formatBytes(metadata?.originalSizeBytes ?: sizeBytes),
                    metadata?.decodeStatus?.takeIf { it == DECODED }?.lowercase(),
                    "truncated".takeIf { truncated },
                )
                Text(meta.joinToString(" · "), style = Dari.type.caption, color = Dari.colors.textTertiary)
            }
            val undecoded = metadata?.decodeStatus?.takeIf { it != DECODED }
            if (undecoded != null) {
                // The decoder's placeholder text says less than this; raw bytes never leave the device.
                ProtobufNotice(undecoded, metadata.originalSizeBytes)
            } else if (data == null) {
                Text("No payload", style = Dari.type.caption, color = Dari.colors.textTertiary)
            } else {
                SelectionContainer {
                    JsonPayload(
                        data,
                        jsonFoldingEnabled,
                        onCopy = { onCopy(MessageExport.payload(data), title.lowercase()) },
                        query = query,
                        onFirstMatchPlaced = scrollToMatch,
                    )
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

private val SIDE_BY_SIDE_MIN_WIDTH = 640.dp
private val MATCH_TOP_MARGIN = 48.dp
