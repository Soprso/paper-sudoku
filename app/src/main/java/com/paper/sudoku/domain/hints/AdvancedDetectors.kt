package com.paper.sudoku.domain.hints

/** A basic (not finned) fish: N parallel lines must occupy N perpendicular lines. */
class FishDetector(private val size: Int) : HintTechniqueDetector {
    init { require(size in 2..3) }
    private val technique = if (size == 2) HintTechnique.X_WING else HintTechnique.SWORDFISH
    override val id = technique.name.lowercase()
    override val displayName = technique.displayName
    override val priority = if (size == 2) 110 else 120

    override fun findHint(
        board: HintBoard, analyzer: SudokuCandidateAnalyzer, preferredCell: Int?
    ): EliminationDeduction? {
        for (type in listOf(HintUnitType.ROW, HintUnitType.COLUMN)) {
            val bases = HintUnit.all().filter { it.type == type }
            val covers = HintUnit.all().filter {
                it.type != type && it.type != HintUnitType.BOX
            }
            for (digit in 1..9) {
                val eligible = bases.filter { analyzer.positions(it, digit).size in 2..size }
                fun check(lines: List<HintUnit>): EliminationDeduction? {
                    val pattern = lines.flatMap { analyzer.positions(it, digit) }.toSet()
                    val crossed = covers.filter { line -> line.cells.any { it in pattern } }
                    if (crossed.size != size) return null
                    // A singly covered corner is a smaller fish plus a forced placement.
                    if (crossed.any { line -> line.cells.count { it in pattern } < 2 }) return null
                    val targets = crossed.flatMap { analyzer.positions(it, digit) } - pattern
                    return elimination(board, analyzer, technique, digit, lines + crossed, pattern, targets)
                }
                for (i in eligible.indices) for (j in i + 1 until eligible.size) {
                    if (size == 2) {
                        check(listOf(eligible[i], eligible[j]))?.let { return it }
                    } else {
                        for (k in j + 1 until eligible.size) {
                            check(listOf(eligible[i], eligible[j], eligible[k]))?.let { return it }
                        }
                    }
                }
            }
        }
        return null
    }
}

/** Pivot XY sees XZ and YZ. In either case one wing must take Z. */
class XYWingDetector : HintTechniqueDetector {
    override val id = "xy_wing"
    override val displayName = HintTechnique.XY_WING.displayName
    override val priority = 130

    override fun findHint(
        board: HintBoard, analyzer: SudokuCandidateAnalyzer, preferredCell: Int?
    ): EliminationDeduction? {
        val pairs = analyzer.candidatesMap().filterValues { it.size == 2 }
        for ((pivot, xy) in pairs) {
            val units = HintUnit.all().filter { pivot in it.cells }
            val peers = units.flatMap { it.cells }.toSet()
            val wings = pairs.keys.filter { it in peers && (pairs.getValue(it) intersect xy).size == 1 }
            for (i in wings.indices) for (j in i + 1 until wings.size) {
                val a = wings[i]
                val b = wings[j]
                val shared = (pairs.getValue(a) intersect pairs.getValue(b)).singleOrNull() ?: continue
                if (shared in xy) continue
                val links = listOf(units.first { a in it.cells }, units.first { b in it.cells })
                if (links[0] == links[1]) continue // Naked triple in a single unit.
                val pattern = setOf(pivot, a, b)
                val targets = analyzer.candidatesMap().keys.filter {
                    it !in pattern && shared in analyzer.candidates(it) && sees(it, a) && sees(it, b)
                }
                elimination(board, analyzer, HintTechnique.XY_WING, shared, links, pattern, targets, pivot)
                    ?.let { return it }
            }
        }
        return null
    }

    private fun sees(a: Int, b: Int) =
        a / 9 == b / 9 || a % 9 == b % 9 || HintUnit.boxOf(a) == HintUnit.boxOf(b)
}

private fun elimination(
    board: HintBoard, analyzer: SudokuCandidateAnalyzer, technique: HintTechnique, digit: Int,
    units: List<HintUnit>, pattern: Set<Int>, targets: List<Int>, pivot: Int? = null
): EliminationDeduction? {
    if (targets.isEmpty() || targets.any { analyzer.candidates(it).size < 2 }) return null
    val removals = targets.sorted().map { CellElimination(it, setOf(digit)) }
    if (!SudokuHintVerification.verifyPatternCells(board, pattern) ||
        !SudokuHintVerification.verifyEliminationStructure(board, analyzer, removals) ||
        !SudokuHintVerification.verifyEliminationSolution(board, removals)
    ) return null
    return EliminationDeduction(
        technique, units.first(), pattern, setOf(digit), removals,
        EliminationDetectorSupport.evidenceFor(analyzer, pattern, removals), units, pivot
    )
}
