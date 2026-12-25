package com.paper.sudoku.domain.retention

enum class ReminderMode { GENERAL, MINI, HEX, DAILY, ACHIEVEMENT }
enum class EngagementCategory { DAILY, STREAK, UNFINISHED, COMEBACK, CHAMPIONSHIP }

data class ReminderMessage(
    val id: String,
    val title: String,
    val body: String,
    val mode: ReminderMode = ReminderMode.GENERAL,
    val category: EngagementCategory = EngagementCategory.COMEBACK,
    val destination: String? = null
)

object ReminderMessages {
    enum class ChampionshipKind { REGISTRATION, PREPARATION, OPENING, UNFINISHED, RESULTS }

    private val championshipVariations = mapOf(
        ChampionshipKind.REGISTRATION to listOf(
            "Your next challenge awaits! 🏆" to "Saturday Championship registration is open. Reserve your free seat before they're gone.",
            "A new championship is ready" to "Registration is open for this Saturday's free Sudoku Championship.",
            "Your seat could be waiting" to "Join the next Saturday Championship while places remain.",
            "The next title is up for grabs" to "Reserve a free seat in the upcoming Saturday Championship.",
            "Ready for the next challenge?" to "Saturday Championship registration is now available."
        ),
        ChampionshipKind.PREPARATION to listOf(
            "Ready to become a champion?" to "Your Saturday Championship begins tomorrow. Get ready for four exciting rounds!",
            "Tomorrow is championship day" to "Your reserved seat is ready for four rounds of Sudoku.",
            "Your championship is nearly here" to "A little preparation today will set you up for Saturday's rounds.",
            "Your seat is waiting" to "The Saturday Championship starts tomorrow. We hope you enjoy the challenge!",
            "A big Sudoku morning is ahead" to "Your championship entry is confirmed for tomorrow."
        ),
        ChampionshipKind.OPENING to listOf(
            "The championship has begun!" to "Your seat is reserved. It's time to put your Sudoku skills to the test.",
            "Round one is ready" to "The Saturday Championship is now open. Good luck with all four rounds!",
            "Your championship starts now" to "Open your question paper when you're ready to begin.",
            "The grid is waiting" to "Your reserved championship seat is active. Enjoy the competition!",
            "Today is championship day" to "The Saturday Championship is officially underway."
        ),
        ChampionshipKind.UNFINISHED to listOf(
            "Your championship journey isn't over!" to "There's still time to complete your remaining rounds.",
            "There are rounds left to play" to "Your Saturday Championship remains open until the global closing time.",
            "One more look at the question paper?" to "You still have eligible championship rounds available.",
            "Your seat is still active" to "Continue your remaining Saturday Championship rounds while the event is open.",
            "The final rounds are waiting" to "There is still time to finish the championship."
        ),
        ChampionshipKind.RESULTS to listOf(
            "The results are in!" to "Discover your official Saturday Championship ranking and rewards.",
            "Your official results are ready" to "See the published results from your Saturday Championship.",
            "The championship has been settled" to "Open the official results page to see your confirmed outcome.",
            "Your Saturday result is published" to "View the official ranking and any confirmed rewards.",
            "A new result awaits" to "Your Saturday Championship results have been officially published."
        )
    )

    fun championship(kind: ChampionshipKind, eventId: String): ReminderMessage {
        val variations = championshipVariations.getValue(kind)
        val index = (eventId.hashCode().and(Int.MAX_VALUE) + kind.ordinal) % variations.size
        val (title, body) = variations[index]
        return ReminderMessage(
            "championship_${kind.name.lowercase()}_$index",
            title, body, category = EngagementCategory.CHAMPIONSHIP,
            destination = com.paper.sudoku.presentation.navigation.Routes.WEEKLY_CONTEST
        )
    }

    val dailyChallenge = listOf(
        "Today's puzzle is waiting!" to "Take a peaceful break and solve today's Sudoku challenge.",
        "A fresh challenge awaits" to "Ready to put your logic skills to the test?",
        "Your daily brain workout" to "One puzzle. A few minutes. A sharper mind.",
        "A little Sudoku time?" to "Today's challenge is ready whenever you are.",
        "Today's grid is ready" to "Enjoy a calm, focused moment with today's puzzle.",
        "Make room for today's puzzle" to "Your Daily Challenge is waiting for you.",
        "A new logic break" to "Today's Sudoku is ready when you are.",
        "Your next small victory" to "See what today's challenge has in store.",
        "Time for today's challenge" to "A fresh grid is waiting for a thoughtful solve.",
        "Keep your daily ritual" to "Today's puzzle is ready for a few peaceful minutes.",
        "One fresh puzzle" to "Give today's Daily Challenge a try.",
        "Your daily moment" to "A little logic can make the evening brighter.",
        "Challenge yourself gently" to "Today's Sudoku is ready to play.",
        "The grid has arrived" to "Open today's challenge whenever it suits you.",
        "A quiet puzzle break" to "Today's Daily Challenge is waiting."
    ).mapIndexed { index, pair ->
        ReminderMessage("daily_$index", pair.first, pair.second, ReminderMode.DAILY,
            EngagementCategory.DAILY)
    }

    fun streak(streak: Int): ReminderMessage {
        val prefix = if (streak > 0) "🔥 Keep your $streak-day streak alive!" else "Your Sudoku routine is ready"
        val messages = listOf(
            "One Sudoku puzzle today will keep your progress going.",
            "Take a few calm minutes to continue your progress.",
            "Today's puzzle is a simple way to keep your rhythm.",
            "Small steps, great progress. Your next puzzle is ready.",
            "Enjoy today's challenge and keep your streak moving."
        )
        return ReminderMessage("streak_${streak.mod(5)}", prefix, messages[streak.mod(messages.size)],
            ReminderMode.DAILY, EngagementCategory.STREAK)
    }

    val unfinished = listOf(
        "You're almost there!" to "Your unfinished Sudoku puzzle is ready to continue.",
        "Pick up where you left off" to "Your saved puzzle is waiting for you.",
        "A few more numbers?" to "Complete your puzzle whenever you're ready.",
        "Your saved grid is ready" to "Return to the puzzle you started at your own pace.",
        "Continue your thoughtful solve" to "Your unfinished Sudoku is waiting."
    ).mapIndexed { index, pair ->
        ReminderMessage("unfinished_$index", pair.first, pair.second, category = EngagementCategory.UNFINISHED)
    }
    private val general = listOf(
        ReminderMessage("grid", "Your Sudoku board is waiting! 🧩", "A little puzzle can make your day more interesting. Fancy a quick round?"),
        ReminderMessage("brain", "Your brain called! 🧠", "It misses those satisfying Sudoku moments. Ready for a little challenge?"),
        ReminderMessage("peaceful", "One puzzle, one peaceful break ☕", "Take a few minutes for yourself. Your next Sudoku is waiting!"),
        ReminderMessage("fresh", "A fresh grid awaits! 🌻", "Give yourself a little thinking time today. Your next puzzle is ready."),
        ReminderMessage("quiet_grid", "A quiet grid awaits", "A few thoughtful moves can make a lovely break."),
        ReminderMessage("small_break", "A small break, a fresh start", "Come back to a Sudoku moment whenever you feel ready."),
        ReminderMessage("logic_time", "A little logic time?", "Your next satisfying solve is only a few moves away."),
        ReminderMessage("welcome_back", "Welcome back to the grid", "Pick a puzzle and enjoy a calm challenge."),
        ReminderMessage("next_move", "Your next move is waiting", "Return to Sudoku for a gentle, focused reset."),
        ReminderMessage("steady", "Keep your puzzle time going", "A fresh board is ready at your own pace."),
        ReminderMessage("mindful", "Make space for a mindful puzzle", "Enjoy a few unhurried minutes with Sudoku."),
        ReminderMessage("curious", "Curious what the grid holds?", "Open a puzzle and see where your logic takes you."),
        ReminderMessage("reset", "A satisfying reset", "A Sudoku puzzle can be a pleasant way to pause."),
        ReminderMessage("open_board", "Open a board, take your time", "There is no rush—your next puzzle is waiting."),
        ReminderMessage("return", "Return to your Sudoku rhythm", "A little consistency makes every solve feel rewarding."),
        ReminderMessage("number_break", "Time for a number break", "Give yourself a small, friendly challenge."),
        ReminderMessage("thoughtful", "A thoughtful challenge awaits", "Your next grid is ready for a relaxed solve."),
        ReminderMessage("tiny_victory", "Find a tiny victory today", "One good move is a lovely place to begin."),
        ReminderMessage("puzzle_pause", "Take a puzzle pause", "Step away from the busy day with a fresh grid."),
        ReminderMessage("gentle_nudge", "A gentle nudge toward Sudoku", "Your puzzles are ready whenever you are."),
        ReminderMessage("good_move", "Make a good move", "Settle in for a few satisfying numbers."),
        ReminderMessage("fresh_focus", "A fresh focus awaits", "Try a Sudoku board for a peaceful change of pace."),
        ReminderMessage("board_break", "Your board-break is ready", "A few minutes of logic can brighten the day."),
        ReminderMessage("solve_something", "Solve something small", "Choose a grid and enjoy the next step."),
        ReminderMessage("calm_challenge", "A calm challenge is waiting", "Your next Sudoku is ready to meet you halfway."),
        ReminderMessage("number_nook", "Visit your number nook", "Take a comfortable little break with Sudoku."),
        ReminderMessage("another_round", "Another round?", "There is always another satisfying grid to explore."),
        ReminderMessage("easy_return", "An easy return to Sudoku", "Open a board and pick up a peaceful habit.")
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
