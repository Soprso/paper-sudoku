package com.paper.sudoku.presentation.shop

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.repository.PencilPack
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors

@Composable
internal fun PencilItems(app: SudokuApplication, fromGame: Boolean, login: () -> Unit, back: () -> Unit = {}) {
    val activity = LocalActivity.current
    val account by app.pencils.owner.collectAsStateWithLifecycle()
    val balance by app.pencils.balance.collectAsStateWithLifecycle()
    val wallet = balance?.takeIf { it.uid == account }
    val prices by app.billing.prices.collectAsStateWithLifecycle()
    val message by app.billing.message.collectAsStateWithLifecycle()
    val colors = LocalSudokuColors.current
    fun refresh() {
        app.pencils.refresh()
        app.billing.refresh()
    }
    LaunchedEffect(Unit) { refresh() }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (fromGame) TextButton(onClick = back) { Text("← Return to game") }
                Text("Fast Pencil" + (wallet?.let {
                    if (it.busy) " · ${it.total - it.reserved} available · 1 reserved"
                    else " · ${it.total} available"
                } ?: ""),
                    fontFamily = HandwrittenFamily, fontSize = 26.sp, color = colors.ink)
                Text(when {
                    account == null -> "Sign in for 5 free Fast Pencils and a shared balance."
                    wallet == null -> "Inventory unavailable. Check your connection and retry."
                    fromGame && wallet.total == 0L -> "You're out of Fast Pencils. Choose a pack to refill."
                    else -> "Fill missing notes across the board in one tap. Your own notes stay."
                }, color = colors.inkSecondary)
                if (wallet != null && !wallet.shop) Text("Purchases unavailable.", color = colors.inkSecondary)
                if (account == null) Button(onClick = login) { Text("Sign In") }
                else {
                    message?.let { Text(it, color = colors.ink) }
                    if (message != null || wallet == null || prices.size < PencilPack.entries.size)
                        TextButton(onClick = ::refresh) { Text("Retry") }
                }
            }
        }
        items(PencilPack.entries, key = { it.product }) { pack ->
            val price = prices[pack.product]
            val ink = when (pack) {
                PencilPack.SMALL -> Color(0xFF345977)
                PencilPack.MEDIUM -> Color(0xFF37624D)
                PencilPack.LARGE -> Color(0xFF89451D)
            }
            Surface(
                shape = RoundedCornerShape(20.dp), shadowElevation = 3.dp,
                color = Color(0xFFFFFBED),
                border = androidx.compose.foundation.BorderStroke(1.dp, ink.copy(alpha = .34f))
            ) {
                Column(
                    Modifier.background(Brush.verticalGradient(listOf(ink.copy(alpha = .14f), Color.Transparent)))
                        .padding(horizontal = 9.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PencilBundle(pack.ordinal + 1, ink)
                    Text(pack.title, fontFamily = HandwrittenFamily, fontSize = 23.sp,
                        color = ink, textAlign = TextAlign.Center)
                    Text("${pack.count} Fast Pencils", color = Color(0xFF392F24),
                        fontSize = 16.sp, textAlign = TextAlign.Center)
                    Button(
                        onClick = { activity?.let { app.billing.buy(it, pack) } },
                        enabled = price != null && wallet?.shop == true && activity != null,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics {
                            contentDescription = "Buy ${pack.count} Fast Pencils"
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = Color.White,
                            disabledContainerColor = ink.copy(alpha = .1f), disabledContentColor = ink),
                        contentPadding = PaddingValues(6.dp)
                    ) { Text(price ?: "Unavailable", textAlign = TextAlign.Center, fontSize = 17.sp) }
                }
            }
        }
    }
}

@Composable
private fun PencilBundle(count: Int, ink: Color) {
    Canvas(Modifier.size(82.dp, 64.dp)) {
        val unit = size.height / 64
        repeat(count) { i ->
            val position = i - (count - 1) / 2f
            translate(center.x + position * 15 * unit, center.y) {
                rotate(13f + position * 15, Offset.Zero) {
                    fun band(color: Color, x: Int, y: Int, width: Int, height: Int) =
                        drawRect(color, Offset(x * unit, y * unit), Size(width * unit, height * unit))
                    fun point(color: Color, radius: Float, top: Float) = drawPath(Path().apply {
                        moveTo(-radius * unit, top * unit)
                        lineTo(radius * unit, top * unit)
                        lineTo(0f, 30 * unit)
                        close()
                    }, color)
                    band(Color(0xFFDB846B), -5, -28, 10, 7)
                    band(Color(0xFFB59A66), -5, -22, 10, 4)
                    band(ink, -5, -18, 10, 36)
                    band(Color.White.copy(alpha = .27f), -3, -18, 3, 36)
                    point(Color(0xFFD3A56F), 5f, 18f)
                    point(Color(0xFF312B27), 1.8f, 26f)
                }
            }
        }
    }
}
