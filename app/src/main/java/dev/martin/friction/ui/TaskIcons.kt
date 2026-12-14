package dev.martin.friction.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.martin.friction.R
import dev.martin.friction.engine.Config
import dev.martin.friction.engine.TaskTypes
import dev.martin.friction.engine.TaskVariant

/** Monochrome icon per task type (res/drawable/ic_task_*.xml). */
object TaskIcons {
    @DrawableRes
    fun of(typeId: String): Int = when (typeId) {
        TaskTypes.WAIT -> R.drawable.ic_task_wait
        TaskTypes.DICE -> R.drawable.ic_task_dice
        TaskTypes.SHAKE -> R.drawable.ic_task_shake
        TaskTypes.TILT -> R.drawable.ic_task_tilt
        TaskTypes.TYPING -> R.drawable.ic_task_typing
        TaskTypes.PAY -> R.drawable.ic_task_pay
        TaskTypes.SURRENDER -> R.drawable.ic_task_surrender
        TaskTypes.UNCERTAIN -> R.drawable.ic_task_uncertain
        TaskTypes.CHOOSE -> R.drawable.ic_task_choose
        TaskTypes.WORDS -> R.drawable.ic_task_words
        TaskTypes.STILL -> R.drawable.ic_task_still
        TaskTypes.MATH -> R.drawable.ic_task_math
        TaskTypes.REFLEX -> R.drawable.ic_task_reflex
        TaskTypes.MEMORY -> R.drawable.ic_task_memory
        TaskTypes.PRESS -> R.drawable.ic_task_press
        TaskTypes.JUSTIFY -> R.drawable.ic_task_justify
        TaskTypes.FACTOR -> R.drawable.ic_task_factor
        TaskTypes.RANDOM -> R.drawable.ic_task_random
        TaskTypes.CHOICE_REFLEX -> R.drawable.ic_task_choicereflex
        TaskTypes.ROTATION -> R.drawable.ic_task_rotation
        TaskTypes.LASERS -> R.drawable.ic_task_lasers
        TaskTypes.BALANCE -> R.drawable.ic_task_balance
        TaskTypes.SLINGSHOT -> R.drawable.ic_task_slingshot
        else -> R.drawable.ic_task_dice
    }
}

/** Task type icon, tinted with the theme's primary colour unless told otherwise. */
@Composable
fun TaskIcon(typeId: String, size: Dp = 24.dp, tint: Color = MaterialTheme.colorScheme.primary) {
    Icon(painterResource(TaskIcons.of(typeId)), contentDescription = null, tint = tint, modifier = Modifier.size(size))
}

/** One tappable row: optional task-type icon, label, optional detail, and a trailing chevron. */
@Composable
fun NavRow(label: String, typeId: String? = null, detail: String? = null, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (typeId != null) TaskIcon(typeId)
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                if (!detail.isNullOrBlank()) {
                    Text(detail, fontSize = 13.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Text("›", fontSize = 22.sp, color = Muted)
        }
    }
}

/**
 * Pick a task variant in two steps: first the task type (only types that have matching
 * variants), then one of that type's variants. [filter] limits which variants are offered.
 */
@Composable
fun TaskVariantPickerDialog(
    title: String,
    config: Config,
    filter: (TaskVariant) -> Boolean = { true },
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var typeId by remember { mutableStateOf<String?>(null) }
    val variants = config.taskVariants.filter(filter)
    val byType = variants.groupBy { it.typeId }
    val type = typeId?.let { TaskTypes.byId(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            if (type == null) Text(title)
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TaskIcon(type.id)
                Text(type.name)
            }
        },
        text = {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (type == null) {
                    if (byType.isEmpty()) Hint("No task variants to choose from yet.")
                    TaskTypes.all.filter { it.id in byType }.forEach { t ->
                        Row(
                            Modifier.fillMaxWidth().clickable { typeId = t.id }.padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            TaskIcon(t.id)
                            Text(t.name, modifier = Modifier.weight(1f), fontSize = 16.sp)
                            Text("${byType[t.id]?.size ?: 0}", color = Muted, fontSize = 14.sp)
                        }
                    }
                } else {
                    byType[type.id].orEmpty().forEach { v ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(v.id) }.padding(vertical = 10.dp)) {
                            Text(v.name, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(summarizeVariant(config, v), fontSize = 12.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            if (type != null) TextButton(onClick = { typeId = null }) { Text("‹ Types") }
            else TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
