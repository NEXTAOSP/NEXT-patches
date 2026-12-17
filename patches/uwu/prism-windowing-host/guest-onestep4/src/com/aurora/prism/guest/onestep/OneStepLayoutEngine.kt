/*
 * Copyright (C) 2026 AuroraAOSP / Prism Engine
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.aurora.prism.guest.onestep

import android.graphics.Rect
import com.aurora.prism.windowing.IPrismWindowingHost
import com.aurora.prism.windowing.PrismTaskSlotInfo

/**
 * Clean-room Apache-2.0 layout & smart window allocation engine for OneStep 4.0.
 */
class OneStepLayoutEngine(
    private var screenWidthPx: Int,
    private var screenHeightPx: Int,
    private val density: Float
) {
    data class Config(
        val sideSlotCount: Int = 4,
        val topBarHeightDp: Int = 72,
        val topBarIconSizeDp: Int = 42,
        val topBarSpacingDp: Int = 10,
        val mainWidthFraction: Float = 0.78f,
        val slotGapDp: Int = 8,
        val cornerRadiusDp: Float = 16f,
        val sidebarOnRight: Boolean = true,
        val swapAnimDurationMs: Int = 240
    )

    data class ComputedGeometry(
        val topBarRect: Rect,
        val mainRect: Rect,
        val sideRects: List<Rect>,
        val cornerRadiusPx: Float
    )

    var config: Config = Config()
        private set

    var mainSlotId: String? = null
        private set
    val sideSlotIds: MutableList<String> = mutableListOf()
    val slotPackageMap: MutableMap<String, String> = mutableMapOf()

    fun updateScreenSize(widthPx: Int, heightPx: Int) {
        screenWidthPx = widthPx.coerceAtLeast(320)
        screenHeightPx = heightPx.coerceAtLeast(480)
    }

    fun updateConfig(newConfig: Config) {
        config = newConfig.copy(
            sideSlotCount = newConfig.sideSlotCount.coerceIn(3, 6),
            topBarHeightDp = newConfig.topBarHeightDp.coerceIn(56, 96),
            mainWidthFraction = newConfig.mainWidthFraction.coerceIn(0.68f, 0.84f)
        )
    }

    fun computeGeometry(): ComputedGeometry {
        val gap = (config.slotGapDp * density).toInt()
        val topH = (config.topBarHeightDp * density).toInt()
        val radiusPx = config.cornerRadiusDp * density

        val topBarRect = Rect(gap, gap, screenWidthPx - gap, topH)
        val contentTop = topH + gap
        val contentBottom = screenHeightPx - gap
        val contentHeight = (contentBottom - contentTop).coerceAtLeast(100)

        val usableWidth = (screenWidthPx - gap * 3).coerceAtLeast(100)
        val mainWidth = (usableWidth * config.mainWidthFraction).toInt()
        val sideWidth = (usableWidth - mainWidth).coerceAtLeast(48)

        val mainLeft = if (config.sidebarOnRight) gap else gap + sideWidth + gap
        val sideLeft = if (config.sidebarOnRight) gap + mainWidth + gap else gap

        val mainRect = Rect(mainLeft, contentTop, mainLeft + mainWidth, contentBottom)

        val count = config.sideSlotCount
        val totalSideGaps = gap * (count - 1)
        val eachSideH = ((contentHeight - totalSideGaps) / count).coerceAtLeast(48)
        val sideRects = (0 until count).map { idx ->
            val t = contentTop + idx * (eachSideH + gap)
            val b = if (idx == count - 1) contentBottom else t + eachSideH
            Rect(sideLeft, t, sideLeft + sideWidth, b)
        }

        return ComputedGeometry(topBarRect, mainRect, sideRects, radiusPx)
    }

    fun ensureSlotsAllocated(host: IPrismWindowingHost) {
        val geom = computeGeometry()
        if (mainSlotId == null) {
            mainSlotId = host.createTaskSlot(
                PrismTaskSlotInfo.ROLE_MAIN,
                geom.mainRect,
                geom.cornerRadiusPx
            )
        }
        while (sideSlotIds.size < config.sideSlotCount) {
            val idx = sideSlotIds.size
            val id = host.createTaskSlot(
                PrismTaskSlotInfo.ROLE_SIDE,
                geom.sideRects[idx],
                geom.cornerRadiusPx * 0.85f
            ) ?: break
            sideSlotIds.add(id)
        }
        while (sideSlotIds.size > config.sideSlotCount) {
            val removed = sideSlotIds.removeAt(sideSlotIds.lastIndex)
            slotPackageMap.remove(removed)
            host.closeSlot(removed)
        }
        applyAllLayouts(host)
    }

    fun applyAllLayouts(host: IPrismWindowingHost) {
        val geom = computeGeometry()
        mainSlotId?.let { id ->
            host.updateSlotLayout(id, geom.mainRect, 10, geom.cornerRadiusPx, 1f, true)
        }
        sideSlotIds.forEachIndexed { idx, id ->
            if (idx < geom.sideRects.size) {
                host.updateSlotLayout(
                    id,
                    geom.sideRects[idx],
                    20 + idx,
                    geom.cornerRadiusPx * 0.85f,
                    1f,
                    true
                )
            }
        }
    }

    fun openAppSmart(host: IPrismWindowingHost, packageName: String, className: String = ""): String {
        ensureSlotsAllocated(host)
        val mainId = mainSlotId ?: return "NO_MAIN_SLOT"

        if (slotPackageMap[mainId] == packageName) {
            host.focusSlot(mainId)
            return "FOCUSED_MAIN"
        }

        val existingSideIdx = sideSlotIds.indexOfFirst { slotPackageMap[it] == packageName }
        if (existingSideIdx >= 0) {
            val sideId = sideSlotIds[existingSideIdx]
            swapMainWithSide(host, existingSideIdx)
            return "SWAPPED_WITH_SIDE:$sideId"
        }

        val currentMainPkg = slotPackageMap[mainId]
        if (currentMainPkg.isNullOrEmpty()) {
            host.launchAppInSlot(mainId, packageName, className)
            slotPackageMap[mainId] = packageName
            host.focusSlot(mainId)
            return "LAUNCHED_EMPTY_MAIN"
        }

        val emptySideIdx = sideSlotIds.indexOfFirst { slotPackageMap[it].isNullOrEmpty() }
        if (emptySideIdx >= 0) {
            val targetSideId = sideSlotIds[emptySideIdx]
            host.swapSlots(mainId, targetSideId, config.swapAnimDurationMs)
            mainSlotId = targetSideId
            sideSlotIds[emptySideIdx] = mainId
            host.launchAppInSlot(targetSideId, packageName, className)
            slotPackageMap[targetSideId] = packageName
            host.focusSlot(targetSideId)
            return "DEMOTED_MAIN_TO_SIDE:$emptySideIdx"
        }

        host.launchAppInSlot(mainId, packageName, className)
        slotPackageMap[mainId] = packageName
        host.focusSlot(mainId)
        return "REPLACED_MAIN"
    }

    fun swapMainWithSide(host: IPrismWindowingHost, sideIndex: Int): Boolean {
        val mainId = mainSlotId ?: return false
        if (sideIndex !in sideSlotIds.indices) return false
        val sideId = sideSlotIds[sideIndex]
        val ok = host.swapSlots(mainId, sideId, config.swapAnimDurationMs)
        if (ok) {
            mainSlotId = sideId
            sideSlotIds[sideIndex] = mainId
            host.focusSlot(sideId)
        }
        return ok
    }
}
