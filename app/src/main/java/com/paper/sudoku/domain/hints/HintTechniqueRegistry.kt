package com.paper.sudoku.domain.hints

/**
 * Registry of hint technique detectors, ordered by priority.
 *
 * This replaces the hardcoded chain in [SudokuHintEngine] with an extensible
 * list. New techniques are added by registering a [HintTechniqueDetector] at
 * the appropriate priority.
 */
class HintTechniqueRegistry private constructor(
    private val detectors: List<HintTechniqueDetector>
) {

    /** Returns detectors sorted by priority (ascending), then by id for stability. */
    val orderedDetectors: List<HintTechniqueDetector>
        get() = detectors.sortedWith(compareBy({ it.priority }, { it.id }))

    /** Finds the first valid deduction across all registered detectors. */
    fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): Deduction? {
        for (detector in orderedDetectors) {
            val deduction = detector.findHint(board, analyzer, preferredCell)
            if (deduction != null) return deduction
        }
        return null
    }

    companion object {

        /** Creates a registry with the standard Paper Sudoku technique set. */
        fun standard(): HintTechniqueRegistry {
            return Builder().apply {
                // Stage 1: Placement techniques
                register(LastRemainingCellDetector())
                register(NakedSingleDetector())
                register(HiddenSingleDetector())

                // Stage 2: Elimination techniques
                register(PointingPairDetector())
                register(NakedPairDetector())
                register(HiddenPairDetector())

                // Stage 3: Box/line and triple techniques. These run after the
                // pair techniques so existing pair hints keep their priority.
                register(PointingTripleDetector())
                register(BoxLineReductionDetector())
                register(NakedTripleDetector())
                register(HiddenTripleDetector())
            }.build()
        }

        /** Builder for custom registries (useful for testing). */
        class Builder {
            private val detectors = mutableListOf<HintTechniqueDetector>()

            fun register(detector: HintTechniqueDetector): Builder {
                detectors.add(detector)
                return this
            }

            fun build(): HintTechniqueRegistry = HintTechniqueRegistry(detectors)
        }
    }
}