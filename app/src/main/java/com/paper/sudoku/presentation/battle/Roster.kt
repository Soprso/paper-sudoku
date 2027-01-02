package com.paper.sudoku.presentation.battle

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.paper.sudoku.R
import com.paper.sudoku.domain.battle.*
import com.paper.sudoku.domain.model.PlayerProfile
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.profile.*
import com.paper.sudoku.presentation.theme.*

internal data class Portrait(val image: Int, val style: String, val greeting: String, val compliment: String,
                             val approach: String? = null)

internal val Rival.portrait get() = when (this) {
    Rival.Milo -> Portrait(R.drawable.battle_milo, "Relaxed & friendly", "Let’s find our rhythm.", "That was fun. One more?")
    Rival.Nora -> Portrait(R.drawable.battle_nora, "Careful & patient", "One square at a time.", "A little patience goes a long way.")
    Rival.Kai -> Portrait(R.drawable.battle_kai, "Steady & composed", "Breathe. Read the rows.", "Take that calm into the next one.")
    Rival.Ivy -> Portrait(R.drawable.battle_ivy, "Analytical & precise", "Where do the clues converge?", "Every match reveals another pattern.")
    Rival.Leo -> Portrait(R.drawable.battle_leo, "Confident finisher", "Save some speed for the finish!", "You’ve got my attention. Rematch?")
    Rival.Zara -> Portrait(R.drawable.battle_zara, "Quick & adaptable", "I like to switch directions.", "Fresh grid, fresh possibilities!")
    Rival.Theo -> Portrait(R.drawable.battle_theo, "Methodical strategist", "I’m starting with the boxes.", "The next move starts with a good plan.")
    Rival.Maya -> Portrait(R.drawable.battle_maya, "Accuracy above all", "I’ll check every digit twice.", "Precision takes practice. Let’s go again.")
    Rival.Ren -> Portrait(R.drawable.battle_ren, "Fast logical solver", "Spot the opening. Then fly.", "Good game. Let’s chase a faster time.")
    Rival.Nova -> Portrait(R.drawable.battle_nova, "Fearless competitor", "Ready for a flying start?", "What a rush! Same time tomorrow?")
    Rival.Aiko -> Portrait(R.drawable.battle_aiko, "Quiet & observant", "One clear step at a time.",
        "I liked solving alongside you.", "Starts with nearly full boxes and checks each candidate before moving on.")
    Rival.Rafi -> Portrait(R.drawable.battle_rafi, "Curious & resourceful", "Every pattern has a story.",
        "That grid had a few twists!", "Switches between rows and columns, chasing the next single as it opens up.")
    Rival.Sienna -> Portrait(R.drawable.battle_sienna, "Cheerful & persistent", "Little wins add up!",
        "Here’s to the next little win!", "Spots easy singles first and takes a second look at tricky squares.")
    Rival.Omar -> Portrait(R.drawable.battle_omar, "Methodical & composed", "Precision beats panic.",
        "Good match. Every square counts.", "Works steadily through tight boxes, double-checking the tougher calls.")
    Rival.Jun -> Portrait(R.drawable.battle_jun, "Focused & energetic", "Ready? Let's keep moving.",
        "That was a sprint! Another?", "Races through chains of singles, pausing to find the next opening.")
    Rival.Freya -> Portrait(R.drawable.battle_freya, "Cool-headed & clever", "A good solver stays curious.",
        "There’s always another angle.", "Rules out candidates, then shifts to a fresh region for a burst of moves.")
    Rival.Elias -> Portrait(R.drawable.battle_elias, "Patient & strategic", "Take your time. Make it count.",
        "A thoughtful game. Thank you.", "Looks for tight regions and patiently follows long chains of clues.")
    Rival.Tessa -> Portrait(R.drawable.battle_tessa, "Playful & bold", "Let's make this interesting!",
        "That was fun. Dare to go again?", "Grabs the easy openings at speed, then slows down to rethink the grid.")
    Rival.Amara -> Portrait(R.drawable.battle_amara, "Disciplined & confident", "Focus on the next move.",
        "A fine challenge. See you next round.", "Weighs rows, columns and boxes together, speeding up on forced moves.")
    Rival.Luca -> Portrait(R.drawable.battle_luca, "Friendly & adventurous", "Game on, my friend!",
        "What a ride, my friend!", "Explores promising boxes and switches paths when the clues run thin.")
}

internal val Rival.person get() = PlayerProfile(name, "battle_$id")
internal fun rivalForAvatar(avatar: String) = Rival.entries.firstOrNull { avatar == "battle_${it.id}" }

@Composable
internal fun BattleAvatar(id: String, modifier: Modifier, name: String = "") {
    val rival = rivalForAvatar(id)
    if (rival == null) CompetitiveAvatar(id, name, modifier)
    else Image(painterResource(rival.portrait.image), null, modifier.clip(CircleShape), contentScale = ContentScale.Crop)
}

internal fun Data.form() = "${countOf("WIN")} W  ·  ${countOf("LOSS")} L  ·  ${countOf("DRAW")} D"

@Composable
internal fun RivalRecords(data: Data) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Panel {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Computer rivals", Modifier.weight(1f), style = PaperTypography.titleMedium)
            Text("${Rival.entries.count { data.against(it).countOf("WIN") > 0 }}/${Rival.entries.size} beaten  ${if (expanded) "−" else "+"}")
        }
        Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (expanded) for (rival in Rival.entries) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BattleAvatar(rival.person.avatarId, Modifier.size(34.dp))
                    Text(rival.name, Modifier.weight(1f).padding(start = 8.dp), style = PaperTypography.titleSmall)
                    Text(data.against(rival).form(), style = PaperTypography.labelMedium)
                }
            }
        }
    }
}
