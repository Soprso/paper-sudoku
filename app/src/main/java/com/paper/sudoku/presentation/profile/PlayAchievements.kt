package com.paper.sudoku.presentation.profile

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paper.sudoku.MainActivity
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.play.PlaySession
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import kotlinx.coroutines.launch

@Composable
internal fun PlayAchievements(owner: String?) {
    val activity = LocalActivity.current as? MainActivity ?: return
    if (!(activity.application as SudokuApplication).playEnabled) return
    key(owner) {
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var pairing by remember { mutableStateOf<PlaySession.Pairing?>(null) }
        val session by activity.games.status.collectAsStateWithLifecycle()
        val status = session.takeIf { it.owner == owner } ?: PlaySession.Status()
        val message by activity.games.viewerError.collectAsStateWithLifecycle()
        fun open(confirm: PlaySession.Pairing? = null) {
            if (busy) return
            busy = true
            pairing = null
            scope.launch {
                try {
                    pairing = activity.games.open(owner, confirm)
                } finally {
                    busy = false
                }
            }
        }
        val colors = LocalSudokuColors.current
        Surface(shape = RoundedCornerShape(16.dp), color = colors.paperElevated,
            border = BorderStroke(1.dp, colors.border), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).background(colors.accentSoft, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.EmojiEvents, null, tint = colors.accent)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Google Play Games", color = colors.ink, style = MaterialTheme.typography.titleMedium)
                        status.name?.let { Text(it, color = colors.inkSecondary, style = MaterialTheme.typography.bodyMedium) }
                        Text(status.text, color = if (status.failed) colors.error else colors.inkSecondary,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (status.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent)
                message?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodySmall) }
                if (status.failed) TextButton(onClick = activity.games::retry) { Text("Retry sync") }
                Button(onClick = { open() }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)) {
                    Text(if (busy) "Opening…" else "Google Play achievements")
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Outlined.OpenInNew, null, Modifier.size(18.dp))
                }
            }
        }
        pairing?.let { pair ->
            AlertDialog(onDismissRequest = { pairing = null }, containerColor = colors.paperElevated,
                titleContentColor = colors.ink, textContentColor = colors.ink,
                title = { Text("Sync with Play Games?") },
                text = { Text("Link ${pair.account} to ${pair.label} on this device? Past and future achievements will sync automatically. Play unlocks are permanent.") },
                confirmButton = { TextButton({ open(pair) }) { Text("Link and sync") } },
                dismissButton = { TextButton({ pairing = null }) { Text("Cancel") } })
        }
    }
}
