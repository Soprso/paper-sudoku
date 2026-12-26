package com.paper.sudoku.presentation.shop

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.R
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.repository.PencilBalance
import com.paper.sudoku.data.repository.PencilPack
import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.components.paperEntrance
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography

@Composable
internal fun PencilItems(app: SudokuApplication, fromGame: Boolean, login: () -> Unit, back: () -> Unit = {}) {
    val activity = LocalActivity.current
    val account by app.pencils.owner.collectAsStateWithLifecycle()
    val balance by app.pencils.balance.collectAsStateWithLifecycle()
    val wallet = balance?.takeIf { it.uid == account }
    val prices by app.billing.prices.collectAsStateWithLifecycle()
    val message by app.billing.message.collectAsStateWithLifecycle()
    val catalogMessage by app.billing.catalogMessage.collectAsStateWithLifecycle()
    fun refresh() {
        app.pencils.refresh()
        app.billing.refresh(showCatalog = true)
    }
    LaunchedEffect(Unit) { refresh() }
    PencilShelf(wallet, account != null, fromGame, prices, catalogMessage, message, activity != null,
        login, back, ::refresh) { pack -> activity?.let { app.billing.buy(it, pack) } }
}

@Composable
internal fun PencilShelf(wallet: PencilBalance?, signedIn: Boolean, fromGame: Boolean,
                         prices: Map<String, String>, catalogMessage: String?, message: String?,
                         hasActivity: Boolean, login: () -> Unit, back: () -> Unit,
                         refresh: () -> Unit, buy: (PencilPack) -> Unit) {
    val c = LocalSudokuColors.current
    val configured = BuildConfig.PENCIL_ORIGIN.isNotEmpty()
    val retry = catalogMessage != null || (signedIn && configured &&
        (message != null || wallet?.shop != true || prices.size < PencilPack.entries.size))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (fromGame) TextButton(onClick = back, shape = SmallActionShape) {
            Icon(Icons.Outlined.ArrowBack, null)
            Text("Return to game")
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("Fast Pencil", style = PaperTypography.titleLarge, color = c.ink)
            Text("Fill in missing notes across the board in one tap. Your own notes stay in place.",
                style = PaperTypography.bodyMedium, color = c.inkSecondary)
            wallet?.let {
                Text("${it.total - it.reserved} available" + if (it.busy) "  ·  ${it.reserved} reserved" else "",
                    style = PaperTypography.titleSmall, color = c.accent)
            }
        }
        when {
            !signedIn -> {
                ShopNotice("Sign in for 5 free Fast Pencils and a shared balance.")
                Button(login, shape = SmallActionShape, modifier = Modifier.heightIn(min = 48.dp)) { Text("Sign in") }
            }
            !configured -> ShopNotice("Fast Pencil purchases aren’t available in this build.",
                "This build has no Fast Pencil service configured.")
            wallet == null -> ShopNotice("Balance unavailable. Check your connection and retry.")
            !wallet.shop -> ShopNotice("Fast Pencil purchases are currently disabled.",
                "The Fast Pencil service has disabled purchases for this environment.")
            fromGame && wallet.total == 0L -> ShopNotice("You’re out of Fast Pencils. Choose a pack to refill.")
        }
        catalogMessage?.let { ShopNotice(it) }
        if (signedIn) message?.let { ShopNotice(it) }
        if (retry) TextButton(refresh, shape = SmallActionShape) {
            Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Retry")
        }
        PencilPack.entries.forEach { pack ->
            val price = prices[pack.product]
            PackRow(pack, price, price != null && wallet?.shop == true && hasActivity) { buy(pack) }
        }
    }
}

@Composable
internal fun ShopNotice(text: String, diagnostic: String? = null) {
    val c = LocalSudokuColors.current
    var expanded by remember(text) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(c.paperSecondary, SmallActionShape).animateContentSize()
        .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), tint = c.inkSecondary)
            Text(text, Modifier.weight(1f).padding(vertical = 5.dp), style = PaperTypography.bodySmall, color = c.ink)
            if (diagnostic != null) IconButton({ expanded = !expanded }) {
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    if (expanded) "Hide details" else "Show details", tint = c.inkSecondary)
            }
        }
        if (expanded && diagnostic != null) Text(diagnostic, style = PaperTypography.bodySmall, color = c.inkSecondary)
    }
}

@Composable
private fun PackRow(pack: PencilPack, price: String?, enabled: Boolean, buy: () -> Unit) {
    val c = LocalSudokuColors.current
    val accent = when (pack) {
        PencilPack.SMALL -> if (c.isDark) c.accent else Color(0xFF285B95)
        PencilPack.MEDIUM -> if (c.isDark) Color(0xFF92D6BE) else Color(0xFF28614E)
        PencilPack.LARGE -> if (c.isDark) Color(0xFFEACA82) else Color(0xFF805713)
    }
    val artwork = when (pack) {
        PencilPack.SMALL -> R.drawable.fast_pencil_5
        PencilPack.MEDIUM -> R.drawable.fast_pencil_10
        PencilPack.LARGE -> R.drawable.fast_pencil_20
    }
    Surface(Modifier.fillMaxWidth().paperEntrance(pack.ordinal * 36), shape = RoundedCornerShape(10.dp),
        color = c.paperElevated, border = BorderStroke(1.dp, accent.copy(alpha = .28f))) {
        BoxWithConstraints(Modifier.background(Brush.horizontalGradient(listOf(accent.copy(alpha = .13f),
            Color.Transparent))).padding(12.dp)) {
            val scale = LocalDensity.current.fontScale
            val stack = maxWidth < 300.dp * scale || (price?.length ?: 0) > 10
            val compact = maxWidth < 328.dp * scale
            val action: @Composable (Modifier) -> Unit = { modifier ->
                Button(buy, enabled = enabled, modifier = modifier.heightIn(min = 48.dp).semantics {
                    contentDescription = if (enabled) "Buy ${pack.count} Fast Pencils" else "${pack.title} unavailable"
                }, shape = SmallActionShape, contentPadding = PaddingValues(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent,
                        contentColor = if (c.isDark) c.onAccent else Color.White,
                        disabledContainerColor = accent.copy(alpha = .10f), disabledContentColor = accent)) {
                    Text(price ?: "Unavailable", style = PaperTypography.labelLarge, textAlign = TextAlign.Center)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(artwork), null, Modifier.size(if (compact) 64.dp else 80.dp)
                        .clip(RoundedCornerShape(26)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(pack.title, style = PaperTypography.titleMedium, color = c.ink)
                        Text("${pack.count} Fast Pencils", style = PaperTypography.bodyMedium, color = accent)
                    }
                    if (!stack) action(Modifier.width(110.dp * scale))
                }
                if (stack) action(Modifier.fillMaxWidth())
            }
        }
    }
}
