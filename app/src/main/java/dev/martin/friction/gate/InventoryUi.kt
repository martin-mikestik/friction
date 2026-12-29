package dev.martin.friction.gate

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.martin.friction.R
import dev.martin.friction.data.WalletStore
import dev.martin.friction.engine.Inventory
import dev.martin.friction.ui.Palette

@DrawableRes
private fun iconOf(itemId: String): Int = when (itemId) {
    Inventory.TOKENS -> R.drawable.ic_token
    else -> R.drawable.ic_token
}

/** The small round satchel button that opens the inventory. */
@Composable
fun InventoryButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(44.dp).clip(CircleShape).background(Palette.CardHigh)
            .border(1.dp, Palette.Line, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_inventory), contentDescription = "Inventory", tint = Palette.Brass, modifier = Modifier.size(22.dp))
    }
}

/**
 * Inventory access for a whole screen: the satchel button in the top-left corner and, when
 * open, a panel dropping from it over a dimmed screen. Tapping outside the panel closes it.
 * Counts update live. Put it last in a full-screen Box; [enabled] = false hides everything.
 */
@Composable
fun InventoryLayer(enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    if (!enabled && open) open = false
    if (!enabled) return
    val wallet by WalletStore.wallet.collectAsState()
    val noRipple = remember { MutableInteractionSource() }
    AnimatedVisibility(open, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
                .clickable(interactionSource = noRipple, indication = null) { open = false },
        )
    }
    Box(Modifier.safeDrawingPadding().padding(14.dp)) {
        InventoryButton(onClick = { open = !open })
        AnimatedVisibility(
            open,
            enter = fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.85f, transformOrigin = TransformOrigin(0f, 0f)),
            exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.9f, transformOrigin = TransformOrigin(0f, 0f)),
        ) {
            Column(
                Modifier.padding(top = 54.dp).width(280.dp).clip(RoundedCornerShape(20.dp)).background(Palette.Card)
                    .border(1.dp, Palette.Line, RoundedCornerShape(20.dp))
                    .clickable(interactionSource = noRipple, indication = null) {} // taps inside stay open
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("Inventory", color = Palette.Cream, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Inventory.items(wallet).forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(painterResource(iconOf(item.id)), contentDescription = null, modifier = Modifier.size(34.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = Palette.Cream, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(item.description, color = Palette.Dust, fontSize = 12.sp, lineHeight = 15.sp)
                        }
                        Text("${item.count}", color = Palette.Brass, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
