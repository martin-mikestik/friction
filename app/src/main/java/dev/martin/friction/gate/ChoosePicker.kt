package dev.martin.friction.gate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.martin.friction.engine.Config
import dev.martin.friction.engine.TaskTypes
import dev.martin.friction.engine.TaskVariant
import dev.martin.friction.engine.describe
import dev.martin.friction.ui.Palette
import dev.martin.friction.ui.TaskIcon

/**
 * "Choose your task": the options as a row of round task-type icons. Tapping one enlarges it and
 * opens a panel with its settings; only the ✓ button in the panel chooses it. Tapping anywhere
 * else closes the panel again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChoosePicker(title: String, options: List<TaskVariant>, config: Config, onChoose: (TaskVariant) -> Unit) {
    var selected by remember { mutableStateOf<Int?>(null) }
    val noRipple = remember { MutableInteractionSource() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(22.dp),
        // A tap on the background deselects.
        modifier = Modifier.fillMaxWidth().heightIn(min = 420.dp)
            .clickable(interactionSource = noRipple, indication = null) { selected = null },
    ) {
        Text(title, color = Palette.Dust, fontSize = 15.sp, textAlign = TextAlign.Center)
        Text("Choose your task.", color = Palette.Cream, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            options.forEachIndexed { i, o ->
                OptionBubble(
                    variant = o,
                    selected = selected == i,
                    dimmed = selected != null && selected != i,
                    onClick = { selected = if (selected == i) null else i },
                )
            }
        }
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInVertically(tween(260)) { -it / 6 } + scaleIn(tween(260), initialScale = 0.96f)) togetherWith
                    fadeOut(tween(120))
            },
            label = "panel",
        ) { sel ->
            if (sel != null && sel in options.indices) {
                DetailPanel(options[sel], config, noRipple, onChoose = { onChoose(options[sel]) })
            } else {
                Text("Tap a task to see it.", color = Palette.Dust.copy(alpha = 0.7f), fontSize = 14.sp,
                    modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun OptionBubble(variant: TaskVariant, selected: Boolean, dimmed: Boolean, onClick: () -> Unit) {
    val size by animateDpAsState(if (selected) 80.dp else 64.dp, spring(dampingRatio = 0.55f, stiffness = 500f), label = "size")
    val alpha by animateFloatAsState(if (dimmed) 0.4f else 1f, tween(200), label = "alpha")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(84.dp).graphicsLayer { this.alpha = alpha },
    ) {
        Box(Modifier.height(80.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(size).clip(CircleShape)
                    .background(if (selected) Palette.CardHighest else Palette.CardHigh)
                    .border(if (selected) 2.dp else 1.dp, if (selected) Palette.Brass else Palette.Line, CircleShape)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                TaskIcon(variant.typeId, size * 0.44f, if (selected) Palette.Brass else Palette.Cream)
            }
        }
        Text(
            variant.name, color = if (selected) Palette.Cream else Palette.Dust, fontSize = 12.sp,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** What an option is: its settings, or for a Choose / Random option the tasks it can lead to. */
private fun detailLines(v: TaskVariant, config: Config): List<Pair<String, String>> {
    if (TaskTypes.hasOptions(v.typeId)) {
        val head = if (v.typeId == TaskTypes.RANDOM) "One at random of" else "You then choose from"
        return listOf(head to "") + v.options.mapNotNull { config.taskVariant(it) }.map { "·" to it.name }
    }
    val type = TaskTypes.byId(v.typeId) ?: return emptyList()
    return type.params.map { spec -> spec.label to (v.params[spec.key] ?: spec.default).describe(spec) }
}

@Composable
private fun DetailPanel(v: TaskVariant, config: Config, noRipple: MutableInteractionSource, onChoose: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Palette.Card)
            .border(1.dp, Palette.Line, RoundedCornerShape(22.dp))
            // Taps inside the panel must not deselect.
            .clickable(interactionSource = noRipple, indication = null) {}
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TaskIcon(v.typeId, 22.dp, Palette.Brass)
            Column {
                Text(v.name, color = Palette.Cream, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Text(TaskTypes.byId(v.typeId)?.name ?: v.typeId, color = Palette.Dust, fontSize = 13.sp)
            }
        }
        val lines = detailLines(v, config)
        if (lines.isNotEmpty()) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                lines.forEach { (k, value) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(k, color = Palette.Dust, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (value.isNotEmpty()) {
                            Spacer(Modifier.width(12.dp))
                            Text(value, color = Palette.Cream, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
        // The ✓ button: the only way to actually choose.
        Box(
            Modifier.size(60.dp).clip(CircleShape).background(Palette.Brass).clickable(onClick = onChoose),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(26.dp)) {
                val w = size.width
                val stroke = w * 0.13f
                drawLine(Palette.OnBrass, Offset(w * 0.12f, w * 0.52f), Offset(w * 0.40f, w * 0.80f), stroke, StrokeCap.Round)
                drawLine(Palette.OnBrass, Offset(w * 0.40f, w * 0.80f), Offset(w * 0.90f, w * 0.22f), stroke, StrokeCap.Round)
            }
        }
    }
}
