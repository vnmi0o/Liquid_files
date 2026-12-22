/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.ui

/** The difference of two lists where one only has more items than the other, in linear time. */
object GrowthDiff {
    /** A run of [count] items at [position] in the longer list. */
    data class Run(val position: Int, val count: Int)

    /**
     * The runs of [longer] that are missing in [shorter], or null if there is any other difference.
     */
    fun missingRuns(
        shorterSize: Int,
        longerSize: Int,
        isSame: (shorter: Int, longer: Int) -> Boolean
    ): List<Run>? {
        if (shorterSize > longerSize) {
            return null
        }
        val runs = mutableListOf<Run>()
        var shorter = 0
        var runStart = -1
        for (longer in 0..<longerSize) {
            if (shorter < shorterSize && isSame(shorter, longer)) {
                if (runStart != -1) {
                    runs += Run(runStart, longer - runStart)
                    runStart = -1
                }
                ++shorter
            } else {
                if (runStart == -1) {
                    runStart = longer
                }
                if (longerSize - longer - 1 < shorterSize - shorter) {
                    return null
                }
            }
        }
        if (runStart != -1) {
            runs += Run(runStart, longerSize - runStart)
        }
        return runs
    }
}
