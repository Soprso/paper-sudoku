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
    val orderedDetectors = detectors.sortedWith(compareBy({ it.priority }, { it.id }))

    /** Finds the first valid deduction across all registered detectors. */
    fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): Deduction? {
        for (detector in orderedDetectors) {
            val deduction = detector.findHint(board, analyzer, preferredCell) ?: continue
            // In a six-space unit the complementary triple can prove the exact
            // same removals. Preserve the familiar hidden-triple explanation
            // when the naked pattern repeats a three-candidate set.
            if (deduction is EliminationDeduction && deduction.technique == HintTechnique.NAKED_TRIPLE &&
                deduction.patternIndices.count { analyzer.candidates(it).size == 3 } >= 2
            ) {
                val hidden = orderedDetectors.filterIsInstance<HiddenTripleDetector>().firstOrNull()
                    ?.findInUnit(board, analyzer, deduction.unit)
                if (hidden != null && hidden.eliminations.toSet() == deduction.eliminations.toSet()) {
                    return hidden
                }
            }
            return deduction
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
                register(NakedPairDetector())
                register(HiddenPairDetector())

                // Stage 3: Box/line and triple techniques. These run after the
                // pair techniques so existing pair hints keep their priority.
                register(PointingPairDetector())
                register(PointingTripleDetector())
                register(BoxLineReductionDetector())
                register(NakedTripleDetector())
                register(HiddenTripleDetector())
                register(FishDetector(2))
                register(FishDetector(3))
                register(XYWingDetector())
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
