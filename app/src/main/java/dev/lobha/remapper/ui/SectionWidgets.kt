package dev.lobha.remapper.ui

import androidx.compose.runtime.getValue

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ripple
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.AppFormatters
import dev.lobha.remapper.ActionType
import dev.lobha.remapper.Trigger

@Composable
internal fun OutlineAction(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary,
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 16.dp,
            vertical = 10.dp,
        ),
    ) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp)
    }
}

/** Dot-matrix digits for instrument-style numeric readouts (hero scan code). */
@Composable
internal fun SectionCard(
    index: String,
    title: String,
    subtitle: String?,
    meta: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                index,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(width = 3.dp, height = 14.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
            )
            Spacer(Modifier.width(9.dp))
            Text(
                title.uppercase(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.8.sp,
            )
            if (meta != null) {
                Spacer(Modifier.weight(1f))
                Text(
                    meta,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                    color = if (meta == "PAUSED") {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 32.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, hairlineBorder()),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp), content = content)
        }
    }
}

/**
 * Whether the large-scaling squeeze protection (weighted, ellipsizing
 * value/action elements) should engage. It must NOT engage at stock
 * scaling: weighted fill=false elements shift the value pill and card
 * action text even when space is plentiful (verified pixel-diff vs the
 * pre-protection layout). Stock Phone (3) is density 3.0 / font 0.85;
 * the Samsung large-zoom regime this guards against is ~4.0 / 1.3.
 * Pure so the thresholds are unit-tested.
 */
internal fun scalingProtectionActive(density: Float, fontScale: Float): Boolean =
    density > 3.4f || fontScale > 1.2f

@Composable
internal fun Divider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(vertical = 6.dp),
    )
}

@Composable
internal fun ServiceRow(
    title: String,
    subtitle: String,
    value: String,
    valueColor: Color,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val protectScaling = scalingProtectionActive(density.density, density.fontScale)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Box(
            (if (protectScaling) Modifier.weight(1f, fill = false) else Modifier)
                .clip(RoundedCornerShape(100))
                .background(valueColor.copy(alpha = 0.10f))
                .border(1.dp, valueColor.copy(alpha = 0.28f), RoundedCornerShape(100))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                value,
                color = valueColor,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.sp,
            )
        }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onChecked(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(
                checkedThumbColor = switchCheckedThumb(),
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedBorderColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = switchUncheckedThumb(),
                uncheckedTrackColor = switchUncheckedTrack(),
                uncheckedBorderColor = switchUncheckedBorder(),
            ),
        )
    }
}

@Composable
internal fun SettingSlider(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onChangeFinished: (() -> Unit)? = null,
    /** Numeric percent readout rendered as dot digits; null shows [valueText] plain. */
    readoutValue: Int? = null,
) {
    Column(Modifier.padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(100))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                if (readoutValue != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DotDigits(
                            readoutValue,
                            MaterialTheme.colorScheme.primary,
                            label = valueText,
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            "%",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    Text(
                        valueText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = { onChangeFinished?.invoke() },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            repeat(9) { tick ->
                val tickValue = range.start + (tick / 8f) * (range.endInclusive - range.start)
                Box(
                    Modifier
                        .size(width = 2.dp, height = 5.dp)
                        .clip(RoundedCornerShape(100))
                        .background(
                            if (value >= tickValue) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                            },
                        ),
                )
            }
        }
    }
}

@Composable
internal fun TriggerGlyph(trigger: Trigger, color: Color) {
    Canvas(
        Modifier
            .size(22.dp)
            .semantics { contentDescription = trigger.label },
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val sw = 1.7.dp.toPx()
        fun dot(x: Float, y: Float, r: Float) = drawCircle(color, r, Offset(x, y))

        when (trigger) {
            Trigger.KEY_SINGLE -> dot(cx, cy, 4.dp.toPx())

            Trigger.KEY_DOUBLE -> {
                dot(cx - 6.dp.toPx(), cy, 3.2.dp.toPx())
                dot(cx + 6.dp.toPx(), cy, 3.2.dp.toPx())
            }

            Trigger.KEY_TRIPLE -> {
                dot(cx - 7.5.dp.toPx(), cy, 2.8.dp.toPx())
                dot(cx, cy, 2.8.dp.toPx())
                dot(cx + 7.5.dp.toPx(), cy, 2.8.dp.toPx())
            }

            Trigger.KEY_LONG -> {
                dot(cx - 4.dp.toPx(), cy, 3.4.dp.toPx())
                drawLine(
                    color,
                    Offset(cx, cy),
                    Offset(cx + 8.dp.toPx(), cy),
                    sw,
                    StrokeCap.Round,
                )
            }

            Trigger.GESTURE_CHOP -> {
                for (dx in listOf(-5.dp.toPx(), 5.dp.toPx())) {
                    drawLine(
                        color,
                        Offset(cx + dx, 6.dp.toPx()),
                        Offset(cx + dx, 16.dp.toPx()),
                        2.dp.toPx(),
                        StrokeCap.Round,
                    )
                    dot(cx + dx, 3.5.dp.toPx(), 1.6.dp.toPx())
                }
            }

            Trigger.GESTURE_TWIST -> {
                drawArc(
                    color = color,
                    startAngle = -70f,
                    sweepAngle = 220f,
                    useCenter = false,
                    topLeft = Offset(4.dp.toPx(), 4.dp.toPx()),
                    size = Size(14.dp.toPx(), 14.dp.toPx()),
                    style = Stroke(sw, cap = StrokeCap.Round),
                )
                dot(cx + 2.4.dp.toPx(), cy - 6.6.dp.toPx(), 2.dp.toPx())
                dot(cx - 6.1.dp.toPx(), cy + 3.5.dp.toPx(), 2.dp.toPx())
            }

            Trigger.GESTURE_FLIP -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(cx - 7.dp.toPx(), 9.dp.toPx()),
                    size = Size(14.dp.toPx(), 7.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = Stroke(sw),
                )
                drawLine(
                    color,
                    Offset(cx, 2.dp.toPx()),
                    Offset(cx, 6.dp.toPx()),
                    sw,
                    StrokeCap.Round,
                )
                dot(cx, 18.5.dp.toPx(), 1.8.dp.toPx())
            }
        }
    }
}

@Composable
internal fun TriggerCard(
    trigger: Trigger,
    action: ActionSpec,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val settle by animateFloatAsState(
        if (pressed) 0.97f else 1f,
        tween(120),
        label = "keycap",
    )
    Surface(
        color = hairlineFill(),
        shape = shape,
        border = BorderStroke(1.dp, hairlineBorder()),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .graphicsLayer {
                scaleX = settle
                scaleY = settle
                translationY = if (pressed) 1.5.dp.toPx() else 0f
            }
            .clickable(interactionSource = interaction, indication = ripple()) { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        RoundedCornerShape(12.dp),
                    )
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                        RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                TriggerGlyph(trigger, MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(trigger.label, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(1.dp))
                Text(
                    trigger.hint,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            // Weighted (fill=false) ONLY under large scaling: there the
            // action label shares the row instead of starving the trigger
            // label column to one character per line (seen on Samsung with
            // large display scaling), ellipsizing when space runs out. At
            // stock scaling the unweighted intrinsic layout is preserved
            // exactly (weighting shifts the text even with room to spare).
            val density = LocalDensity.current
            Text(
                action.display,
                modifier = if (scalingProtectionActive(density.density, density.fontScale)) {
                    Modifier.weight(1f, fill = false)
                } else {
                    Modifier
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                color = if (action.type == ActionType.NONE) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(hairlineFill(), CircleShape)
                    .border(1.dp, hairlineBorder(), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    AppFormatters.disclosureChevron(
                        LocalLayoutDirection.current == LayoutDirection.Rtl,
                    ),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * The trigger→action card list shared by the Essential Key and motion
 * gesture sections (was hand-wired identically in both): one card per
 * trigger with its mapped action, 8dp apart.
 */
@Composable
internal fun TriggerCardList(
    triggers: List<Trigger>,
    actions: Map<Trigger, ActionSpec>,
    onTriggerClick: (Trigger) -> Unit,
) {
    triggers.forEach { trigger ->
        TriggerCard(
            trigger = trigger,
            action = actions[trigger] ?: ActionSpec(),
            onClick = { onTriggerClick(trigger) },
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun PackageRow(label: String, packageName: String, state: PackageState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Lit green only when the handler is actually disabled.
        StatusDot(state == PackageState.DISABLED)
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(
            when (state) {
                PackageState.ENABLED -> "ENABLED"
                PackageState.DISABLED -> "DISABLED"
                PackageState.NOT_INSTALLED -> "NOT INSTALLED"
            },
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = if (state == PackageState.DISABLED) goodColor()
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun StatusDot(on: Boolean) {
    val color = if (on) goodColor() else statusOffColor()
    // Only pay for the infinite transition when the dot is actually lit.
    val pulse: Float = if (on) {
        val transition = rememberInfiniteTransition(label = "statusPulse")
        transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 0.7f,
            animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
            label = "statusPulseAlpha",
        ).value
    } else {
        0.7f
    }
    Box(Modifier.size(10.dp), contentAlignment = Alignment.Center) {
        if (on) {
            Box(Modifier.size(10.dp).background(color.copy(alpha = pulse * 0.35f), CircleShape))
        }
        Box(Modifier.size(6.dp).background(color, CircleShape))
    }
}

/**
 * A monospace ADB command in a black box with its copy button. The clipboard
 * read lives here so sections only supply text and their visibility condition.
 */
@Composable
internal fun CommandBlock(command: String, copyLabel: String = "Copy command") {
    val clipboard = LocalClipboardManager.current
    Column {
        Text(
            command,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            lineHeight = 16.sp,
            color = CommandBoxForeground,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CommandBoxBackground)
                .padding(12.dp),
        )
        TextButton(onClick = { clipboard.setText(AnnotatedString(command)) }) {
            Text(copyLabel, fontSize = 12.sp)
        }
    }
}

