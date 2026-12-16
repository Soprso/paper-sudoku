package com.paper.sudoku.domain.retention

enum class ReminderMode { GENERAL, MINI, HEX, DAILY, ACHIEVEMENT }

data class ReminderMessage(
    val id: String,
    val title: String,
    val body: String,
    val mode: ReminderMode = ReminderMode.GENERAL
)

object ReminderMessages {
    private val general = listOf(
        ReminderMessage("grid", "Your Sudoku board is waiting! 🧩", "A little puzzle can make your day more interesting. Fancy a quick round?"),
        ReminderMessage("brain", "Your brain called! 🧠", "It misses those satisfying Sudoku moments. Ready for a little challenge?"),
        ReminderMessage("peaceful", "One puzzle, one peaceful break ☕", "Take a few minutes for yourself. Your next Sudoku is waiting!"),
        ReminderMessage("fresh", "A fresh grid awaits! 🌻", "Give yourself a little thinking time today. Your next puzzle is ready.")
    )
    private val stage = listOf(
        ReminderMessage("milestones", "More milestones await! 🏆", "Your Sudoku journey has more achievements to unlock. Fancy another round?", ReminderMode.ACHIEVEMENT),
        ReminderMessage("journey", "Keep your puzzle journey going! ✨", "Every completed board is another little victory. Ready for the next one?", ReminderMode.ACHIEVEMENT)
    )
    private val daily = ReminderMessage("daily", "Today's challenge is ready! 📅", "A fresh Sudoku challenge is waiting. See how today's puzzle treats you!", ReminderMode.DAILY)
    private val mini = ReminderMessage("mini", "Something smaller, something fun! 🎯", "Have a few minutes? A Mini Sudoku challenge might be just right.", ReminderMode.MINI)
    private val hex = ReminderMessage("hex", "Ready for a bigger challenge? 🔢", "Your 16×16 grid is waiting for another brain-teasing session!", ReminderMode.HEX)

    fun choose(stageIndex: Int, modes: Set<ReminderMode>, previousId: String?): ReminderMessage {
        val candidates = buildList {
            if (ReminderMode.DAILY in modes) add(daily)
            if (ReminderMode.MINI in modes) add(mini)
            if (ReminderMode.HEX in modes) add(hex)
            if (stageIndex > 0 && modes.contains(ReminderMode.ACHIEVEMENT)) addAll(stage)
            addAll(general)
        }
        val available = candidates.filter { it.id != previousId }.ifEmpty { candidates }
        return available[stageIndex.mod(available.size)]
    }
}
