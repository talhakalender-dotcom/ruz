package com.talha.ruz.ui.gantt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import com.talha.ruz.data.RuzList
import com.talha.ruz.data.RuzLink
import com.talha.ruz.data.RuzTask
import com.talha.ruz.data.ganttSpan
import com.talha.ruz.tasks.GanttSpan
import com.talha.ruz.tasks.futureOccurrences
import com.talha.ruz.tasks.ganttSpan
import com.talha.ruz.ui.isOverdue
import com.talha.ruz.data.progressOf
import com.talha.ruz.gantt.DragHandle
import com.talha.ruz.gantt.Span
import com.talha.ruz.gantt.TimeScale
import com.talha.ruz.gantt.applyDrag
import com.talha.ruz.gantt.hourLabelStepMinutes
import com.talha.ruz.gantt.localDayStart
import com.talha.ruz.gantt.snapStepMinutes
import com.talha.ruz.gantt.snapToStep
import com.talha.ruz.ui.TurkishMonthShort
import com.talha.ruz.ui.epochToLocal
import com.talha.ruz.ui.hhmm
import com.talha.ruz.ui.plan.TurkishDayShort
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toInstant
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val DAY_MS = 86_400_000L
/** Gantt'ta bir çubuk: görevin kendisi ya da (tekrar eden görevde) soluk gelecek tekrarı. */
private data class GanttBar(val task: RuzTask, val gs: GanttSpan, val ghost: Boolean = false) {
    val span: Span get() = gs.span
}

/** Gantt'taki bir satır: liste başlığı ya da görev. */
private sealed interface GanttRow {
    val top: Float
    val height: Float

    data class Group(
        val key: String,
        val title: String,
        val count: Int,
        val collapsed: Boolean,
        override val top: Float,
        override val height: Float,
    ) : GanttRow

    /** Görev satırı. [summary]: kendi tarihi olmayan üst görevde alt görevlerini kapsayan aralık. */
    data class Line(
        val task: RuzTask,
        val bars: List<GanttBar>,
        val summary: Span?,
        val depth: Int,
        val hasChildren: Boolean,
        val collapsed: Boolean,
        override val top: Float,
        override val height: Float,
    ) : GanttRow
}

private sealed interface Hit {
    data class Bar(val bar: GanttBar, val handle: DragHandle) : Hit
    /** Seçili çubuğun noktası: sol (başlangıç), orta (taşı), sağ (bitiş). Basılı tutmadan sürüklenir. */
    data class Dot(val bar: GanttBar, val handle: DragHandle) : Hit
    /** Tarihi olmayan görevin boş zaman alanı: basılı tutulan güne tarih verilir. */
    data class Empty(val task: RuzTask) : Hit
    data class Open(val task: RuzTask) : Hit
    data class Toggle(val key: String) : Hit
}

/** Hareket işleyicisinin her zaman güncel ölçüleri görmesi için. */
private data class Geo(val labelW: Float, val timelineW: Float, val maxScroll: Float, val minPpm: Float, val maxPpm: Float)

/** Sürüklenen çubuk: önizleme zamanı ve (başka çubuğun üstündeyse) bağlanacağı görev. */
private data class DragPreview(val taskId: String, val handle: DragHandle, val span: Span, val linkTarget: RuzTask? = null)

/**
 * Gantt şeması. Satırlar liste → üst görev → alt görev; liste başlığına ve üst görevin okuna dokununca kapanır.
 * Tarihi olmayan (açık) görevler de boş satır olarak görünür; satırında bir güne basılı tutunca o güne yerleşir.
 * - Tek parmak: kaydırma. İki parmak: yakınlaştırma (15 dk ↔ haftalar).
 * - Çubuğu basılı tut: seçilir, solunda/ortasında/sağında noktalar belirir. Parmağı kaldırmadan sürüklersen taşınır.
 * - Seçili çubuğun noktalarını sürükle: sol baş tarihini, sağ bitişi değiştirir, orta taşır.
 * - Çubuğu başka bir çubuğun üstüne bırak: onun arkasına bağlanır (o bitince başlar).
 * - Çubuğa ya da ada dokun: görev detayı. Boş yere dokunmak seçimi kaldırır.
 * - Fare: tekerlek dikey, Shift+tekerlek yatay kaydırır, Ctrl+tekerlek yakınlaştırır.
 */
@Composable
fun GanttChart(
    lists: List<RuzList>,
    tasks: List<RuzTask>,
    links: List<RuzLink>,
    now: LocalDateTime,
    onOpen: (RuzTask) -> Unit,
    onReschedule: (task: RuzTask, span: Span, handle: DragHandle) -> Unit,
    onLink: (task: RuzTask, after: RuzTask) -> Unit,
    onPlace: (task: RuzTask, startMs: Long, hasTime: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tz = remember { TimeZone.currentSystemDefault() }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    val colors = MaterialTheme.colorScheme

    val todayStart = remember(now.date) { now.date.atStartOfDayIn(tz).toEpochMilliseconds() }
    val nowMs = remember(now) { now.toInstant(tz).toEpochMilliseconds() }

    Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val px = { v: Float -> with(density) { v.dp.toPx() } }
        val labelW = px(if (maxWidth >= 520.dp) 150f else 104f)
        val headerH = px(44f)
        val rowH = px(40f)
        val groupH = px(30f)
        val barH = px(26f)
        val handleW = px(16f)
        val timelineW = max(1f, with(density) { maxWidth.toPx() } - labelW)
        val viewportH = with(density) { maxHeight.toPx() }

        // Açılış: bu hafta, gün gün (bugün solda).
        val weekPpm = timelineW / (7 * 1440f)
        val minPpm = timelineW / (35 * 1440f)
        val maxPpm = px(72f) / 15f
        var scale by remember { mutableStateOf(TimeScale(todayStart.toDouble(), weekPpm)) }
        var scrollY by remember { mutableFloatStateOf(0f) }
        var collapsed by remember { mutableStateOf(emptySet<String>()) }
        var drag by remember { mutableStateOf<DragPreview?>(null) }
        /** Noktaları gösterilen (seçili) görev. */
        var selectedId by remember { mutableStateOf<String?>(null) }

        // ---- satırlar ----
        val progressById = remember(tasks) {
            val kids = tasks.filter { it.parentId != null }.groupBy { it.parentId!! }
            tasks.associate { it.id to progressOf(it, kids[it.id].orEmpty()) }
        }
        val viewEndMs = scale.time(timelineW).toLong() + DAY_MS
        fun barsOf(t: RuzTask): List<GanttBar> {
            val gs = t.ganttSpan(tz) ?: return emptyList()
            val own = GanttBar(t, gs)
            val rule = t.repeat
            if (rule == null || t.done) return listOf(own)
            val ghosts = t.dates.futureOccurrences(rule, viewEndMs, tz, max = 40).mapNotNull { d ->
                d.ganttSpan(tz)?.let { GanttBar(t, it, ghost = true) }
            }
            return listOf(own) + ghosts
        }
        val rows = buildList {
            var y = 0f
            lists.forEach { list ->
                val inList = tasks.filter { it.listId == list.id }
                val ids = inList.map { it.id }.toSet()
                val kids = inList.filter { it.parentId != null && it.parentId in ids }.groupBy { it.parentId!! }
                val tops = inList.filter { it.parentId == null || it.parentId !in ids }
                    .sortedWith(compareBy({ it.order }, { it.createdAt }))
                // Tamamlanan görevler gösterilmez; tarihsiz açık görevler boş satırdır.
                // Tamamlanmış üst görevin açık alt görevi varsa üst görev yalnız başlık olarak kalır.
                val order = compareBy<RuzTask>({ it.order }, { it.createdAt })
                val units = tops.mapNotNull { top ->
                    val kidRows = kids[top.id].orEmpty().filter { !it.done }.sortedWith(order).map { k -> k to barsOf(k) }
                    if (top.done && kidRows.isEmpty()) return@mapNotNull null
                    Triple(top, if (top.done) emptyList() else barsOf(top), kidRows)
                }
                if (units.isEmpty()) return@forEach
                val groupCollapsed = list.id in collapsed
                val count = units.sumOf { (_, _, k) -> 1 + k.size }
                add(GanttRow.Group(list.id, list.name, count, groupCollapsed, y, groupH))
                y += groupH
                if (groupCollapsed) return@forEach
                units.forEach { (top, ownBars, kidRows) ->
                    val datedKids = kidRows.filter { it.second.isNotEmpty() }
                    val summary = if (ownBars.isEmpty() && datedKids.isNotEmpty()) {
                        val spans = datedKids.map { it.second.first().span }
                        val a = spans.minOf { it.startMs }
                        val b = spans.maxOf { it.endMs }
                        Span(a, ((b - a) / 60_000L).toInt())
                    } else {
                        null
                    }
                    val topCollapsed = top.id in collapsed
                    add(GanttRow.Line(top, ownBars, summary, 0, kidRows.isNotEmpty(), topCollapsed, y, rowH))
                    y += rowH
                    if (!topCollapsed) {
                        kidRows.forEach { (k, bars) ->
                            add(GanttRow.Line(k, bars, null, 1, false, false, y, rowH))
                            y += rowH
                        }
                    }
                }
            }
        }
        // Dokunma işleyicisi uzun yaşar; satırları her seferinde buradan güncel okur.
        val rowsNow = rememberUpdatedState(rows)
        val contentH = rows.lastOrNull()?.let { it.top + it.height } ?: 0f
        val maxScroll = max(0f, contentH - (viewportH - headerH) + px(72f))
        if (scrollY > maxScroll) scrollY = maxScroll

        fun barRect(bar: GanttBar, span: Span): Pair<Float, Float> {
            val x0 = labelW + scale.x(span.startMs)
            val x1 = labelW + scale.x(span.endMs)
            return if (bar.gs.milestone) {
                val cx = if (bar.gs.allDay) (x0 + x1) / 2f else x0
                (cx - barH / 2f) to (cx + barH / 2f)
            } else {
                x0 to max(x1, x0 + px(4f))
            }
        }

        /** Satırda bu x'teki (soluk tekrar olmayan) çubuk; önce tam içine düşen, yoksa en yakın. */
        fun barAt(row: GanttRow.Line, x: Float, tol: Float, exceptId: String? = null): Pair<GanttBar, Pair<Float, Float>>? {
            val candidates = row.bars.filter { !it.ghost && it.task.id != exceptId }.map { it to barRect(it, it.span) }
                .filter { (_, r) -> x >= r.first - tol && x <= r.second + tol + handleW }
            return candidates.firstOrNull { (_, r) -> x >= r.first && x <= r.second }
                ?: candidates.minByOrNull { (_, r) -> min(abs(x - r.first), abs(x - r.second)) }
        }

        val dotR = px(7f)
        val dotTouch = px(24f)

        /** Seçili çubuğun noktaları (çizim ve dokunma için). Kısa çubukta uçtaki noktalar dışa açılır. */
        fun dotsOf(span: (GanttBar) -> Span): Pair<GanttBar, List<Pair<DragHandle, Offset>>>? {
            val id = selectedId ?: return null
            val row = rowsNow.value.firstOrNull { it is GanttRow.Line && it.task.id == id } as? GanttRow.Line ?: return null
            val bar = row.bars.firstOrNull { !it.ghost } ?: return null
            if (bar.task.done) return null
            val (x0, x1) = barRect(bar, span(bar))
            val cy = headerH + row.top - scrollY + row.height / 2f
            val cx = (x0 + x1) / 2f
            val dots = if (bar.gs.milestone) {
                listOf(DragHandle.Start to Offset(min(x0 - px(6f), cx - dotTouch * 1.5f), cy), DragHandle.Move to Offset(cx, cy))
            } else {
                listOf(
                    DragHandle.Start to Offset(min(x0, cx - dotTouch * 1.5f), cy),
                    DragHandle.Move to Offset(cx, cy),
                    DragHandle.End to Offset(max(x1, cx + dotTouch * 1.5f), cy),
                )
            }
            return bar to dots
        }

        fun hitTest(p: Offset): Hit? {
            if (p.y < headerH) return null
            if (p.x >= labelW) {
                dotsOf { it.span }?.let { (bar, dots) ->
                    dots.filter { (_, o) -> (o - p).getDistance() <= dotTouch }
                        .minByOrNull { (_, o) -> (o - p).getDistance() }
                        ?.let { (h, _) -> return Hit.Dot(bar, h) }
                }
            }
            val y = p.y - headerH + scrollY
            val row = rowsNow.value.firstOrNull { y >= it.top && y < it.top + it.height } ?: return null
            return when (row) {
                is GanttRow.Group -> Hit.Toggle(row.key)
                is GanttRow.Line -> {
                    if (p.x < labelW) {
                        val arrowEnd = px(10f) + row.depth * px(14f) + px(22f)
                        return if (row.hasChildren && p.x < arrowEnd) Hit.Toggle(row.task.id) else Hit.Open(row.task)
                    }
                    val found = barAt(row, p.x, px(6f))
                    if (found == null) {
                        // Özet çubuğuna ya da soluk tekrara dokunmak görevi açar.
                        val sum = row.summary
                        if (sum != null && p.x >= labelW + scale.x(sum.startMs) && p.x <= labelW + scale.x(sum.endMs)) {
                            return Hit.Open(row.task)
                        }
                        val ghost = row.bars.firstOrNull { g -> g.ghost && barRect(g, g.span).let { r -> p.x >= r.first && p.x <= r.second } }
                        if (ghost != null) return Hit.Open(ghost.task)
                        // Kendi tarihi olmayan görev: basılı tutulan güne yerleşir.
                        return if (row.bars.isEmpty() && !row.task.done) Hit.Empty(row.task) else null
                    }
                    val (bar, rect) = found
                    if (p.x <= rect.second + handleW / 2f) Hit.Bar(bar, DragHandle.Move) else null
                }
            }
        }

        /** Bu noktadaki (sürüklenen dışındaki) çubuk: üstüne bırakılınca bağlanır. */
        fun targetAt(p: Offset, exceptId: String?): RuzTask? {
            if (p.y < headerH || p.x < labelW) return null
            val y = p.y - headerH + scrollY
            val row = rowsNow.value.firstOrNull { y >= it.top && y < it.top + it.height } as? GanttRow.Line ?: return null
            val (bar, rect) = barAt(row, p.x, px(8f), exceptId) ?: return null
            return if (p.x <= rect.second + px(8f)) bar.task else null
        }

        val minCell = px(14f)

        val geo by rememberUpdatedState(Geo(labelW, timelineW, maxScroll, minPpm, maxPpm))
        // Lambda (fonksiyon referansı değil): yerel fonksiyon referansları eşit sayılıp eski satırlarda kalıyordu.
        val latestHit by rememberUpdatedState<(Offset) -> Hit?>({ p -> hitTest(p) })
        val latestTarget by rememberUpdatedState<(Offset, String?) -> RuzTask?>({ p, except -> targetAt(p, except) })
        val latestOpen by rememberUpdatedState(onOpen)
        val latestReschedule by rememberUpdatedState(onReschedule)
        val latestLink by rememberUpdatedState(onLink)
        val latestPlace by rememberUpdatedState(onPlace)

        /** Tarihsiz görevi basılan yere koy: gün görünümünde o gün, saat görünümünde o saat (1 saatlik). */
        fun placeAt(task: RuzTask, x: Float) {
            val t = scale.time(x - geo.labelW).toLong()
            if (scale.pxPerMin * 1440 >= geo.timelineW * 0.6f) {
                latestPlace(task, snapToStep(t - 30 * 60_000L, 60, tz), true)
            } else {
                latestPlace(task, localDayStart(t, tz), false)
            }
        }

        fun onTap(hit: Hit?) {
            if (hit !is Hit.Dot && hit !is Hit.Toggle) selectedId = null
            when (hit) {
                is Hit.Toggle -> collapsed = if (hit.key in collapsed) collapsed - hit.key else collapsed + hit.key
                is Hit.Open -> latestOpen(hit.task)
                is Hit.Bar -> latestOpen(hit.bar.task)
                is Hit.Dot, is Hit.Empty, null -> Unit
            }
        }

        fun zoomBy(factor: Float, anchorX: Float) {
            scale = scale.zoomAround(anchorX, factor, geo.minPpm, geo.maxPpm)
        }

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val hit = latestHit(down.position)
                        val slop = viewConfiguration.touchSlop
                        var moved = Offset.Zero
                        // 0: karar yok, 1: kaydır/yakınlaştır, 2: çubuğu sürükle
                        var mode = 0
                        var dragBar: GanttBar? = null
                        var handle = DragHandle.Move
                        // Grafiğin içindeki hareketler sayfa (sekme) kaydırmasına gitmesin.
                        fun claim(e: PointerEvent) = e.changes.forEach { if (it.positionChanged()) it.consume() }
                        when (hit) {
                            is Hit.Dot -> {
                                mode = 2
                                dragBar = hit.bar
                                handle = hit.handle
                            }
                            is Hit.Bar, is Hit.Empty -> {
                                val r = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                    var outcome = 0
                                    while (outcome == 0) {
                                        val e = awaitPointerEvent()
                                        val c = e.changes.firstOrNull { it.id == down.id }
                                        outcome = when {
                                            e.changes.count { it.pressed } > 1 -> 1
                                            c == null || !c.pressed -> 3
                                            else -> {
                                                moved += c.positionChange()
                                                claim(e)
                                                if (moved.getDistance() > slop) 1 else 0
                                            }
                                        }
                                    }
                                    outcome
                                }
                                when (r) {
                                    null -> {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (hit is Hit.Bar) {
                                            // Seçilir (noktalar belirir); parmak kalkmadan sürüklenirse taşınır.
                                            selectedId = hit.bar.task.id
                                            mode = 2
                                            dragBar = hit.bar
                                        } else {
                                            selectedId = null
                                            placeAt((hit as Hit.Empty).task, down.position.x)
                                            while (true) {
                                                val e = awaitPointerEvent()
                                                e.changes.forEach { it.consume() }
                                                if (e.changes.none { it.pressed }) break
                                            }
                                            return@awaitEachGesture
                                        }
                                    }
                                    3 -> {
                                        onTap(hit)
                                        return@awaitEachGesture
                                    }
                                    else -> mode = 1
                                }
                            }
                            else -> Unit
                        }
                        while (mode == 0) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == down.id }
                            when {
                                e.changes.count { it.pressed } > 1 -> mode = 1
                                c == null || !c.pressed -> {
                                    onTap(hit)
                                    return@awaitEachGesture
                                }
                                else -> {
                                    moved += c.positionChange()
                                    claim(e)
                                    if (moved.getDistance() > slop) mode = 1
                                }
                            }
                        }
                        if (mode == 1) {
                            while (true) {
                                val e = awaitPointerEvent()
                                if (e.changes.none { it.pressed }) break
                                val zoom = e.calculateZoom()
                                val pan = e.calculatePan()
                                if (zoom != 1f) {
                                    val centroid = e.calculateCentroid(useCurrent = true)
                                    zoomBy(zoom, centroid.x - geo.labelW)
                                }
                                scale = scale.pan(pan.x)
                                scrollY = (scrollY - pan.y).coerceIn(0f, geo.maxScroll)
                                claim(e)
                            }
                        } else {
                            val bar = dragBar!!
                            val original = bar.span
                            var dx = 0f
                            drag = DragPreview(bar.task.id, handle, original)
                            while (true) {
                                val e = awaitPointerEvent()
                                val c = e.changes.firstOrNull { it.id == down.id }
                                if (c == null || !c.pressed) break
                                dx += c.positionChange().x
                                c.consume()
                                val target = if (handle == DragHandle.Move) latestTarget(c.position, bar.task.id) else null
                                drag = if (target != null) {
                                    DragPreview(bar.task.id, handle, original, target)
                                } else {
                                    val step = if (bar.gs.allDay) 1440 else snapStepMinutes(scale.pxPerMin, minCell)
                                    val deltaMs = dx / scale.pxPerMin * 60_000.0
                                    DragPreview(bar.task.id, handle, applyDrag(original, handle, deltaMs, step, tz))
                                }
                            }
                            val final = drag
                            drag = null
                            val linkTo = final?.linkTarget
                            when {
                                final == null -> Unit
                                linkTo != null -> latestLink(bar.task, linkTo)
                                final.span != original -> latestReschedule(bar.task, final.span, handle)
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent()
                            if (e.type != PointerEventType.Scroll) continue
                            val change = e.changes.firstOrNull() ?: continue
                            val d = change.scrollDelta
                            val step = px(48f)
                            when {
                                e.keyboardModifiers.isCtrlPressed ->
                                    zoomBy(if (d.y < 0) 1.2f else 1f / 1.2f, change.position.x - geo.labelW)
                                e.keyboardModifiers.isShiftPressed || abs(d.x) > abs(d.y) ->
                                    scale = scale.pan(-(if (abs(d.x) > abs(d.y)) d.x else d.y) * step)
                                else -> scrollY = (scrollY + d.y * step).coerceIn(0f, geo.maxScroll)
                            }
                            e.changes.forEach { it.consume() }
                        }
                    }
                },
        ) {
            val s = scale
            val ctx = DrawCtx(this, measurer, s, labelW, headerH, tz, todayStart, colors.onSurface, colors.onSurfaceVariant)
            val barColor = colors.primary
            val nowLine = colors.error

            // ---- zaman alanı: günler, ızgara ----
            clipRect(left = labelW, top = 0f) {
                drawDays(ctx, colors.primaryContainer.copy(alpha = 0.35f), colors.surfaceContainerHigh.copy(alpha = 0.6f), colors.outlineVariant)
            }

            val highlightId = drag?.linkTarget?.id
            fun spanFor(bar: GanttBar): Span =
                if (bar.ghost) bar.span else drag?.takeIf { it.taskId == bar.task.id && it.linkTarget == null }?.span ?: bar.span

            // ---- satırlar ----
            clipRect(left = 0f, top = headerH) {
                // Bağ okları: öncülün bitişinden ardılın başına.
                val lineRows = rows.filterIsInstance<GanttRow.Line>().mapNotNull { r ->
                    r.bars.firstOrNull { !it.ghost }?.let { r.task.id to (r to it) }
                }.toMap()
                clipRect(left = labelW) {
                    links.forEach { l ->
                        val (pr, pBar) = lineRows[l.predecessorId] ?: return@forEach
                        val (sr, sBar) = lineRows[l.successorId] ?: return@forEach
                        val px1 = barRect(pBar, spanFor(pBar)).second
                        val sx0 = barRect(sBar, spanFor(sBar)).first
                        val yP = headerH + pr.top - scrollY + pr.height / 2f
                        val yS = headerH + sr.top - scrollY + sr.height / 2f
                        drawLinkArrow(ctx, px1, yP, sx0, yS, barH, colors.onSurfaceVariant.copy(alpha = 0.8f))
                    }
                }
                rows.forEach { row ->
                    val top = headerH + row.top - scrollY
                    if (top > size.height || top + row.height < headerH) return@forEach
                    when (row) {
                        is GanttRow.Group -> drawRect(
                            colors.surfaceContainerHigh.copy(alpha = 0.7f),
                            topLeft = Offset(0f, top),
                            size = Size(size.width, row.height),
                        )
                        is GanttRow.Line -> {
                            drawLine(
                                colors.outlineVariant.copy(alpha = 0.5f),
                                Offset(0f, top + row.height),
                                Offset(size.width, top + row.height),
                                strokeWidth = 1f,
                            )
                            row.summary?.let { sum ->
                                clipRect(left = labelW) {
                                    drawSummary(ctx, labelW + s.x(sum.startMs), labelW + s.x(sum.endMs), top + row.height / 2f, barColor)
                                }
                            }
                            if (row.bars.isEmpty() && row.summary == null && !row.task.done) {
                                val hint = measurer.measure(
                                    "basılı tut → tarih ver",
                                    TextStyle(fontSize = 11.sp, color = colors.onSurfaceVariant.copy(alpha = 0.45f)),
                                )
                                drawText(hint, topLeft = Offset(labelW + px(10f), top + (row.height - hint.size.height) / 2f))
                            }
                            row.bars.forEachIndexed { index, bar ->
                                val preview = drag?.takeIf { !bar.ghost && it.taskId == bar.task.id }
                                val (x0, x1) = barRect(bar, spanFor(bar))
                                // Ad, bir sonraki tekrara kadar olan boşluğa sığdırılır.
                                val nextX0 = row.bars.getOrNull(index + 1)?.let { barRect(it, spanFor(it)).first } ?: Float.MAX_VALUE
                                val textRoom = min(px(220f), nextX0 - x1 - px(12f))
                                // Ekranın çok dışındaki çubuklar çizilmez.
                                if (x1 < labelW - px(240f) || x0 > size.width + px(40f)) return@forEachIndexed
                                clipRect(left = labelW) {
                                    if (!bar.ghost && bar.task.id == highlightId) {
                                        val pad = px(4f)
                                        drawRoundRect(
                                            colors.tertiary,
                                            topLeft = Offset(x0 - pad, top + (row.height - barH) / 2f - pad),
                                            size = Size(x1 - x0 + pad * 2, barH + pad * 2),
                                            cornerRadius = CornerRadius(px(8f)),
                                            style = Stroke(width = px(3f)),
                                        )
                                    }
                                    drawBar(
                                        ctx, row, bar, x0, x1, top, barH, preview != null, barColor, colors.onPrimary, colors.error,
                                        overdue = !bar.ghost && bar.task.isOverdue(nowMs),
                                        textRoom = if (bar.ghost) 0f else textRoom,
                                        progress = if (bar.ghost) 0 else progressById[bar.task.id] ?: 0,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ---- seçili çubuğun noktaları ----
            dotsOf(::spanFor)?.let { (bar, dots) ->
                clipRect(left = labelW, top = headerH) {
                    val row = rows.first { it is GanttRow.Line && it.task.id == bar.task.id }
                    val (x0, x1) = barRect(bar, spanFor(bar))
                    val top = headerH + row.top - scrollY + (row.height - barH) / 2f
                    val pad = px(3f)
                    drawRoundRect(
                        colors.primary,
                        topLeft = Offset(x0 - pad, top - pad),
                        size = Size(x1 - x0 + pad * 2, barH + pad * 2),
                        cornerRadius = CornerRadius(px(8f)),
                        style = Stroke(width = px(2f)),
                    )
                    dots.forEach { (_, o) ->
                        drawCircle(Color.White, radius = dotR, center = o)
                        drawCircle(colors.primary, radius = dotR, center = o, style = Stroke(width = px(2.5f)))
                    }
                }
            }

            // ---- şimdi çizgisi ----
            val nx = labelW + s.x(nowMs)
            if (nx >= labelW && nx <= size.width) {
                drawLine(nowLine, Offset(nx, headerH), Offset(nx, size.height), strokeWidth = px(2f))
                drawCircle(nowLine, radius = px(4f), center = Offset(nx, headerH))
            }

            // ---- başlık: günler ve saatler ----
            drawRect(colors.surfaceContainerLow, topLeft = Offset(labelW, 0f), size = Size(size.width - labelW, headerH))
            clipRect(left = labelW, top = 0f, bottom = headerH) {
                drawHeader(ctx, px(40f), colors.primary)
            }
            drawLine(colors.outlineVariant, Offset(0f, headerH), Offset(size.width, headerH), strokeWidth = 1f)

            // ---- sol sütun: adlar ----
            drawRect(colors.surfaceContainerLow, topLeft = Offset(0f, headerH), size = Size(labelW, size.height - headerH))
            clipRect(left = 0f, top = headerH, right = labelW) {
                rows.forEach { row ->
                    val top = headerH + row.top - scrollY
                    if (top > size.height || top + row.height < headerH) return@forEach
                    if (row is GanttRow.Group) {
                        drawRect(colors.surfaceContainerHigh.copy(alpha = 0.7f), topLeft = Offset(0f, top), size = Size(labelW, row.height))
                    }
                    drawLabel(ctx, row, top, px(10f))
                }
            }
            drawLine(colors.outlineVariant, Offset(labelW, 0f), Offset(labelW, size.height), strokeWidth = 1f)

            // ---- sürüklerken zaman balonu ----
            drag?.let { d ->
                val row = rows.firstOrNull { it is GanttRow.Line && it.task.id == d.taskId } as? GanttRow.Line
                val bar = row?.bars?.firstOrNull { !it.ghost }
                if (row != null && bar != null) {
                    drawDragTooltip(
                        ctx, bar, d.span, headerH + row.top - scrollY, colors.inverseSurface, colors.inverseOnSurface,
                        override = d.linkTarget?.let { "→ " + it.title + " bitince başlar" },
                    )
                }
            }

            if (rows.isEmpty()) {
                val msg = measurer.measure(
                    "Henüz görev yok. Listelere eklediğin görevler burada satır olarak görünür; satırında bir güne basılı tutarak tarih verebilirsin.",
                    TextStyle(fontSize = 14.sp, color = colors.onSurfaceVariant),
                    constraints = Constraints(maxWidth = max(1, (size.width - labelW - px(48f)).toInt())),
                )
                drawText(msg, topLeft = Offset(labelW + px(24f), headerH + px(32f)))
            }
        }

        // ---- yakınlaştırma ve "Bugün" düğmeleri ----
        Row(
            Modifier.align(Alignment.BottomStart).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallFloatingActionButton(onClick = { zoomBy(1f / 1.5f, timelineW / 2f) }) { Text("−", fontSize = 20.sp) }
            SmallFloatingActionButton(onClick = { zoomBy(1.5f, timelineW / 2f) }) { Text("+", fontSize = 20.sp) }
            SmallFloatingActionButton(onClick = {
                // Günlük ve daha geniş görünümde bugün solda; saatlik görünümde şimdi ortada.
                val start = if (scale.pxPerMin * 1440 < timelineW / 2f) todayStart.toDouble()
                else nowMs - (timelineW / 2f) / scale.pxPerMin * 60_000.0
                scale = scale.copy(viewStartMs = start)
            }) { Text("Bugün", modifier = Modifier.padding(horizontal = 12.dp)) }
        }
    }
    }
}

/** Çizim için ortak değerler. */
private class DrawCtx(
    val scope: DrawScope,
    val measurer: TextMeasurer,
    val scale: TimeScale,
    val labelW: Float,
    val headerH: Float,
    val tz: TimeZone,
    val todayStart: Long,
    val text: Color,
    val muted: Color,
) {
    fun px(v: Float) = with(scope) { v.dp.toPx() }

    /** Görünen günlerin gece yarıları (biraz taşmalı). */
    fun visibleDays(): List<Long> {
        val viewEnd = scale.time(scope.size.width - labelW)
        var d = localDayStart(scale.viewStartMs.toLong(), tz) - DAY_MS
        val out = ArrayList<Long>()
        while (d < viewEnd + DAY_MS && out.size < 400) {
            out += d
            d = localDayStart(d + DAY_MS + 3_600_000L, tz)
        }
        return out
    }

    fun measure(text: String, style: TextStyle, maxWidth: Float): TextLayoutResult =
        measurer.measure(
            text,
            style,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            constraints = Constraints(maxWidth = max(1, maxWidth.toInt())),
        )
}

private fun DrawScope.drawDays(ctx: DrawCtx, todayTint: Color, weekendTint: Color, line: Color) {
    val s = ctx.scale
    ctx.visibleDays().forEach { d ->
        val x0 = ctx.labelW + s.x(d)
        val x1 = ctx.labelW + s.x(d + DAY_MS)
        val local = epochToLocal(d)
        val iso = local.date.dayOfWeek.isoDayNumber
        when {
            d == ctx.todayStart -> drawRect(todayTint, Offset(x0, 0f), Size(x1 - x0, size.height))
            iso >= 6 -> drawRect(weekendTint, Offset(x0, 0f), Size(x1 - x0, size.height))
        }
        drawLine(line, Offset(x0, 0f), Offset(x0, size.height), strokeWidth = if (iso == 1) 2f else 1f)
        // Saat çizgileri (yakınken)
        val step = hourLabelStepMinutes(s.pxPerMin, ctx.px(40f))
        if (step != null && step < 1440) {
            var m = step
            while (m < 1440) {
                val x = ctx.labelW + s.x(d + m * 60_000L)
                drawLine(line.copy(alpha = 0.45f), Offset(x, ctx.headerH), Offset(x, size.height), strokeWidth = 1f)
                m += step
            }
        }
    }
}

private fun DrawScope.drawHeader(ctx: DrawCtx, minLabelPx: Float, accent: Color) {
    val s = ctx.scale
    val dayW = s.pxPerMin * 1440
    val small = TextStyle(fontSize = 11.sp, color = ctx.muted)
    val dayStyle = TextStyle(fontSize = 12.sp, color = ctx.text, fontWeight = FontWeight.Medium)
    val hourStep = hourLabelStepMinutes(s.pxPerMin, minLabelPx)
    val dayRowH = if (hourStep != null) ctx.headerH * 0.5f else ctx.headerH

    ctx.visibleDays().forEach { d ->
        val date = epochToLocal(d).date
        val x0 = ctx.labelW + s.x(d)
        val isToday = d == ctx.todayStart
        val label = when {
            dayW >= ctx.px(96f) -> "${TurkishDayShort[date.dayOfWeek.isoDayNumber - 1]} ${date.day} ${TurkishMonthShort[date.month.ordinal]}"
            dayW >= ctx.px(56f) -> "${TurkishDayShort[date.dayOfWeek.isoDayNumber - 1]} ${date.day}"
            dayW >= ctx.px(22f) -> "${date.day}"
            date.dayOfWeek.isoDayNumber == 1 -> "${date.day} ${TurkishMonthShort[date.month.ordinal]}"
            else -> null
        } ?: return@forEach
        val style = if (isToday) dayStyle.copy(color = accent, fontWeight = FontWeight.Bold) else dayStyle
        val layout = ctx.measure(label, style, max(dayW, ctx.px(60f)))
        // Gün geniş ve kısmen ekran dışındaysa etiket görünür kısma yapışır.
        val visibleStart = max(x0, ctx.labelW)
        val x = if (dayW >= ctx.px(56f)) {
            min(visibleStart + ctx.px(6f), x0 + dayW - layout.size.width - ctx.px(6f)).coerceAtLeast(x0 + ctx.px(4f))
        } else {
            x0 + ctx.px(3f)
        }
        // Günün görünen kısmına sığmayan etiket yarım görünmesin.
        if (x >= ctx.labelW) drawText(layout, topLeft = Offset(x, (dayRowH - layout.size.height) / 2f))

        if (hourStep != null) {
            var m = hourStep
            while (m < 1440) {
                val hx = ctx.labelW + s.x(d + m * 60_000L)
                val h = m / 60
                val mm = m % 60
                val t = if (mm == 0) h.toString().padStart(2, '0') else "${h.toString().padStart(2, '0')}:${mm.toString().padStart(2, '0')}"
                val tl = ctx.measure(t, small, ctx.px(48f))
                drawText(tl, topLeft = Offset(hx - tl.size.width / 2f, dayRowH + (ctx.headerH - dayRowH - tl.size.height) / 2f))
                m += hourStep
            }
        }
    }
}

private fun DrawScope.drawBar(
    ctx: DrawCtx,
    row: GanttRow.Line,
    bar: GanttBar,
    x0: Float,
    x1: Float,
    rowTop: Float,
    barH: Float,
    dragging: Boolean,
    base: Color,
    onBase: Color,
    errorColor: Color,
    overdue: Boolean,
    textRoom: Float = Float.MAX_VALUE,
    progress: Int = 0,
) {
    val t = bar.task
    val color = when {
        bar.ghost -> base.copy(alpha = 0.22f)
        t.done -> base.copy(alpha = 0.35f)
        else -> base
    }
    val top = rowTop + (row.height - barH) / 2f
    val textStyle = TextStyle(
        fontSize = 12.sp,
        color = onBase,
        textDecoration = if (t.done) TextDecoration.LineThrough else null,
    )

    if (bar.gs.milestone) {
        val cx = (x0 + x1) / 2f
        val cy = top + barH / 2f
        val r = barH / 2f
        val path = Path().apply {
            moveTo(cx, cy - r)
            lineTo(cx + r, cy)
            lineTo(cx, cy + r)
            lineTo(cx - r, cy)
            close()
        }
        drawPath(path, if (overdue) errorColor else color)
        if (dragging) drawPath(path, ctx.text, style = Stroke(width = ctx.px(2f)))
        if (cx + r > ctx.labelW && textRoom >= ctx.px(24f)) {
            val l = ctx.measure(t.title, textStyle.copy(color = ctx.text), min(ctx.px(220f), textRoom))
            drawText(l, topLeft = Offset(max(cx + r, ctx.labelW) + ctx.px(6f), cy - l.size.height / 2f))
        }
        return
    }

    val w = x1 - x0
    val radius = CornerRadius(ctx.px(6f))
    if (progress in 1..99) {
        // İlerleme: çubuğun yapılan kısmı dolu, kalanı soluk.
        drawRoundRect(color.copy(alpha = color.alpha * 0.45f), topLeft = Offset(x0, top), size = Size(w, barH), cornerRadius = radius)
        clipRect(left = x0, top = top, right = x0 + w * progress / 100f, bottom = top + barH) {
            drawRoundRect(color, topLeft = Offset(x0, top), size = Size(w, barH), cornerRadius = radius)
        }
    } else {
        drawRoundRect(color, topLeft = Offset(x0, top), size = Size(w, barH), cornerRadius = radius)
    }
    // Son tarihi geçmiş görev: sağ ucu kırmızı.
    if (overdue && w > ctx.px(8f)) {
        val capW = min(ctx.px(6f), w / 2f)
        clipRect(left = x1 - capW, top = top, right = x1, bottom = top + barH) {
            drawRoundRect(errorColor, topLeft = Offset(x0, top), size = Size(w, barH), cornerRadius = radius)
        }
    }
    if (dragging) {
        drawRoundRect(ctx.text, topLeft = Offset(x0, top), size = Size(w, barH), cornerRadius = radius, style = Stroke(width = ctx.px(2f)))
    }
    if (bar.ghost) return
    val inside = w - ctx.px(16f)
    val label = if (progress in 1..99) "${t.title} · %$progress" else t.title
    if (inside >= ctx.px(36f)) {
        // Çubuk ekranın solundan taşıyorsa metin görünür kısımda başlar.
        val start = max(x0, ctx.labelW) + ctx.px(8f)
        val l = ctx.measure(label, textStyle, x1 - start - ctx.px(8f))
        if (x1 - start > ctx.px(30f)) drawText(l, topLeft = Offset(start, top + (barH - l.size.height) / 2f))
    } else if (x1 > ctx.labelW && textRoom >= ctx.px(24f)) {
        // Tamamen ekranın solunda kalan çubuğun adı yazılmaz (sol sütunda zaten var).
        val l = ctx.measure(label, textStyle.copy(color = if (t.done) ctx.muted else ctx.text), min(ctx.px(220f), textRoom))
        drawText(l, topLeft = Offset(max(x1, ctx.labelW) + ctx.px(6f), top + (barH - l.size.height) / 2f))
    }
}

/** Kendi tarihi olmayan üst görevin özet çubuğu: alt görevlerini kapsayan ince köşeli çizgi. */
private fun DrawScope.drawSummary(ctx: DrawCtx, x0: Float, x1: Float, cy: Float, color: Color) {
    val h = ctx.px(6f)
    val c = color.copy(alpha = 0.7f)
    drawRect(c, topLeft = Offset(x0, cy - h / 2f), size = Size(max(x1 - x0, ctx.px(2f)), h))
    val tip = ctx.px(5f)
    val left = Path().apply {
        moveTo(x0, cy - h / 2f)
        lineTo(x0 + tip, cy + h / 2f)
        lineTo(x0, cy + h / 2f + tip)
        close()
    }
    val right = Path().apply {
        moveTo(x1, cy - h / 2f)
        lineTo(x1 - tip, cy + h / 2f)
        lineTo(x1, cy + h / 2f + tip)
        close()
    }
    drawPath(left, c)
    drawPath(right, c)
}

private fun DrawScope.drawLabel(ctx: DrawCtx, row: GanttRow, top: Float, pad: Float) {
    fun arrow(ax: Float, ay: Float, collapsed: Boolean) {
        val a = ctx.px(4f)
        val p = Path().apply {
            if (collapsed) {
                moveTo(ax, ay - a)
                lineTo(ax + a, ay)
                lineTo(ax, ay + a)
            } else {
                moveTo(ax - a / 2f, ay - a / 2f)
                lineTo(ax + a * 1.5f, ay - a / 2f)
                lineTo(ax + a / 2f, ay + a / 2f)
            }
            close()
        }
        drawPath(p, ctx.muted)
    }
    when (row) {
        is GanttRow.Group -> {
            val style = TextStyle(fontSize = 12.sp, color = ctx.text, fontWeight = FontWeight.Bold)
            arrow(pad + ctx.px(1f), top + row.height / 2f, row.collapsed)
            val title = if (row.collapsed) "${row.title.uppercase()} (${row.count})" else row.title.uppercase()
            val l = ctx.measure(title, style, ctx.labelW - pad - ctx.px(16f))
            drawText(l, topLeft = Offset(pad + ctx.px(14f), top + (row.height - l.size.height) / 2f))
        }
        is GanttRow.Line -> {
            val indent = pad + row.depth * ctx.px(14f)
            if (row.hasChildren) arrow(indent + ctx.px(1f), top + row.height / 2f, row.collapsed)
            val style = TextStyle(
                fontSize = 13.sp,
                color = if (row.task.done) ctx.muted else ctx.text,
                fontWeight = if (row.depth == 0 && row.hasChildren) FontWeight.Medium else null,
                textDecoration = if (row.task.done) TextDecoration.LineThrough else null,
            )
            val x = indent + ctx.px(14f)
            val l = ctx.measure(row.task.title, style, ctx.labelW - x - pad)
            drawText(l, topLeft = Offset(x, top + (row.height - l.size.height) / 2f))
        }
    }
}

private fun DrawScope.drawDragTooltip(
    ctx: DrawCtx,
    bar: GanttBar,
    span: Span,
    rowTop: Float,
    bg: Color,
    fg: Color,
    override: String? = null,
) {
    val start = epochToLocal(span.startMs)
    val end = epochToLocal(span.endMs)
    fun day(d: kotlinx.datetime.LocalDate) = "${TurkishDayShort[d.dayOfWeek.isoDayNumber - 1]} ${d.day} ${TurkishMonthShort[d.month.ordinal]}"
    val label = when {
        override != null -> override
        bar.gs.milestone -> "◆ " + day(start.date) + if (bar.gs.allDay) "" else " " + hhmm(start.time)
        bar.gs.allDay -> {
            val lastDay = epochToLocal(span.endMs - 1).date
            if (lastDay == start.date) day(start.date) else day(start.date) + " – " + day(lastDay)
        }
        start.date == end.date -> day(start.date) + " " + hhmm(start.time) + "–" + hhmm(end.time)
        else -> day(start.date) + " " + hhmm(start.time) + " – " + day(end.date) + " " + hhmm(end.time)
    }
    val l = ctx.measure(label, TextStyle(fontSize = 12.sp, color = fg, fontWeight = FontWeight.Medium), ctx.px(280f))
    val padH = ctx.px(8f)
    val padV = ctx.px(4f)
    val w = l.size.width + padH * 2
    val h = l.size.height + padV * 2
    val x = (ctx.labelW + ctx.scale.x(span.startMs)).coerceIn(ctx.labelW + ctx.px(4f), max(ctx.labelW + ctx.px(4f), size.width - w - ctx.px(4f)))
    val y = max(ctx.headerH + ctx.px(2f), rowTop - h - ctx.px(2f))
    drawRoundRect(bg, topLeft = Offset(x, y), size = Size(w, h), cornerRadius = CornerRadius(ctx.px(6f)))
    drawText(l, topLeft = Offset(x + padH, y + padV))
}

/** Öncülün bitişinden ardılın başına dirsekli ok. */
private fun DrawScope.drawLinkArrow(ctx: DrawCtx, x1: Float, yP: Float, x0: Float, yS: Float, barH: Float, color: Color) {
    val gap = ctx.px(8f)
    val path = Path()
    if (x0 >= x1 + gap * 2) {
        val mid = x1 + gap
        path.moveTo(x1, yP)
        path.lineTo(mid, yP)
        path.lineTo(mid, yS)
        path.lineTo(x0, yS)
    } else {
        // Ardıl hemen bitişte başlıyor: öncülün ucundan aşağı in, sonra ardılın başına gir.
        val down = if (yS > yP) barH / 2f else -barH / 2f
        path.moveTo(x1, yP + down)
        path.lineTo(x1, yS)
        if (x1 > x0 - gap) {
            path.moveTo(x0 - gap, yS)
        }
        path.lineTo(x0, yS)
    }
    drawPath(path, color, style = Stroke(width = ctx.px(1.5f)))
    val a = ctx.px(5f)
    val head = Path().apply {
        moveTo(x0, yS)
        lineTo(x0 - a * 1.4f, yS - a)
        lineTo(x0 - a * 1.4f, yS + a)
        close()
    }
    drawPath(head, color)
}
