package `in`.swatantra.focus.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.swatantra.focus.ui.theme.SwatantraColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@Composable
fun SanctuaryCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    alertBorder: Boolean = false,
    content: @Composable () -> Unit,
) {
    val borderColor = when {
        alertBorder -> SwatantraColors.AlertRed.copy(alpha = 0.7f)
        highlighted -> SwatantraColors.SafetyYellow.copy(alpha = 0.65f)
        else -> SwatantraColors.HairlineBorder
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SwatantraColors.GraphiteCard,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
fun StatusBadgePill(
    label: String,
    accentColor: Color = SwatantraColors.SafetyYellow,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(accentColor.copy(alpha = 0.14f))
            .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = accentColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
    }
}

/**
 * Tactile friction button inspired by Atomic Habits:
 * prevents impulsive clicks by requiring a 1.3-second deliberate hold.
 */
@Composable
fun HoldToCommitButton(
    label: String,
    modifier: Modifier = Modifier,
    sublabel: String = "HOLD TO ENGAGE",
    containerColor: Color = SwatantraColors.ElevatedTile,
    fillColor: Color = SwatantraColors.SafetyYellow,
    textColor: Color = SwatantraColors.SafetyYellow,
    holdDurationMs: Long = 1300L,
    onCommit: () -> Unit,
) {
    var progress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    var holdJob by remember { mutableStateOf<Job?>(null) }
    val currentOnCommit by rememberUpdatedState(onCommit)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(containerColor)
            .border(1.5.dp, fillColor, RoundedCornerShape(14.dp))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = "$label. $sublabel"
            }
            .pointerInput(label, holdDurationMs) {
                detectTapGestures(
                    onPress = {
                        holdJob?.cancel()
                        progress = 0f
                        val completed = java.util.concurrent.atomic.AtomicBoolean(false)
                        holdJob = scope.launch {
                            val startMs = android.os.SystemClock.elapsedRealtime()
                            while (true) {
                                val elapsed = android.os.SystemClock.elapsedRealtime() - startMs
                                progress = (elapsed.toFloat() / holdDurationMs.toFloat()).coerceIn(0f, 1f)
                                if (elapsed >= holdDurationMs) break
                                delay(16L)
                            }
                            completed.set(true)
                            progress = 1f
                            currentOnCommit()
                            delay(220)
                            progress = 0f
                        }
                        tryAwaitRelease()
                        if (!completed.get()) {
                            holdJob?.cancel()
                            progress = 0f
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (progress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .align(Alignment.CenterStart)
                    .background(fillColor),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val activeTextColor = if (progress > 0.45f) SwatantraColors.TrueBlack else textColor
            Text(
                text = label,
                color = activeTextColor,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
                letterSpacing = 0.8.sp,
            )
            Text(
                text = sublabel,
                color = if (progress > 0.45f) SwatantraColors.TrueBlack.copy(alpha = 0.78f) else SwatantraColors.AshGray,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
fun FocusCountdownRing(
    progress: Float,
    timeLabel: String,
    modeTag: String,
    subtitle: String,
    strictLocked: Boolean,
) {
    val ringColor = if (strictLocked) SwatantraColors.ElectricGold else SwatantraColors.SafetyYellow
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(216.dp)) {
            val strokePx = 13.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)

            // Obsidian-Gold ambient focus halo (unique Swatantra Focus OS look)
            val radius = size.minDimension / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = if (strictLocked) 0.14f else 0.08f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = radius * 1.05f,
                ),
                radius = radius * 1.05f,
                center = center,
            )
            // Subtle outer hairline bezel
            drawArc(
                color = ringColor.copy(alpha = 0.22f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(1f, 1f),
                size = Size(size.width - 2f, size.height - 2f),
                style = Stroke(width = 1.dp.toPx()),
            )

            // Subtle degree ticks around outer bezel
            for (deg in 0 until 360 step 15) {
                val rad = deg * PI / 180.0
                val inner = radius - strokePx - 8f
                val outer = radius - strokePx - 2f
                drawLine(
                    color = SwatantraColors.HairlineBorder,
                    start = Offset(
                        (center.x + inner * cos(rad)).toFloat(),
                        (center.y + inner * sin(rad)).toFloat(),
                    ),
                    end = Offset(
                        (center.x + outer * cos(rad)).toFloat(),
                        (center.y + outer * sin(rad)).toFloat(),
                    ),
                    strokeWidth = if (deg % 45 == 0) 2.5f else 1.2f,
                )
            }

            drawArc(
                color = SwatantraColors.ElevatedTile,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx),
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            StatusBadgePill(
                label = modeTag,
                accentColor = if (strictLocked) SwatantraColors.SafetyYellow else SwatantraColors.AshGray,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = timeLabel,
                color = SwatantraColors.CrispWhite,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Black,
                fontSize = 40.sp,
                letterSpacing = (-1).sp,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                color = SwatantraColors.AshGray,
                fontSize = 12.sp,
            )
        }
    }
}

/**
 * Dopamine Nation / Marlatt Urge Surfing Wave:
 * Visually represents cravings rising, cresting, and subsiding cleanly.
 */
@Composable
fun UrgeWaveCanvas(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "urge_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave_phase",
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(120.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SwatantraColors.CarbonSurface),
    ) {
        val midY = size.height * 0.56f
        val pathPrimary = Path()
        val pathEcho = Path()
        val step = 6f
        var x = 0f
        while (x <= size.width + step) {
            val norm = x / size.width
            val y1 = midY + sin(norm * 4.5f * PI + phase).toFloat() * 22f
            val y2 = midY + cos(norm * 3.2f * PI - phase * 0.8f).toFloat() * 14f
            if (x == 0f) {
                pathPrimary.moveTo(x, y1)
                pathEcho.moveTo(x, y2)
            } else {
                pathPrimary.lineTo(x, y1)
                pathEcho.lineTo(x, y2)
            }
            x += step
        }

        drawPath(
            path = pathEcho,
            color = SwatantraColors.WarmAmber.copy(alpha = 0.45f),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
        )
        drawPath(
            path = pathPrimary,
            brush = Brush.horizontalGradient(
                listOf(SwatantraColors.WarmAmber, SwatantraColors.SafetyYellow, SwatantraColors.ElectricGold),
            ),
            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
fun WeeklyFocusChart(
    days: List<Pair<String, Int>>,
    modifier: Modifier = Modifier,
) {
    val maxVal = max(60, days.maxOfOrNull { it.second } ?: 60)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            for ((day, mins) in days) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        text = if (mins > 0) "${mins}m" else "",
                        color = SwatantraColors.SafetyYellow,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val ratio = (mins.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f)
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .fillMaxHeight(ratio * 0.78f)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                            .background(
                                if (mins > 0) SwatantraColors.SafetyYellow else SwatantraColors.ElevatedTile,
                            ),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = day,
                        color = SwatantraColors.AshGray,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}

@Composable
fun GoalProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    heightDp: Int = 10,
    fillColor: Color = SwatantraColors.SafetyYellow,
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(SwatantraColors.ElevatedTile)
            .border(1.dp, SwatantraColors.HairlineBorder, RoundedCornerShape(999.dp)),
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped.coerceAtLeast(0.04f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(SwatantraColors.WarmAmber, fillColor, SwatantraColors.ElectricGold),
                        ),
                    ),
            )
        }
    }
}
