/*
 * Copyright (C) 2025 The Android Open Source Project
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

// PlasmaOS: Avium large folders — vendor overlay (expressive folder spring path)

package com.android.launcher3.folder

import android.graphics.Rect
import android.view.View
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.folder.FolderAnimationSpringBuilderManager.Companion.getBubbleTextView
import com.android.launcher3.folder.FolderAnimationSpringBuilderManager.Companion.getPreviewIconsOnPage
import com.android.launcher3.views.BaseDragLayer
import org.avium.launcher.folder.AviumLargeFolderManager

/** Position and Scale values for animating opened/closed [Folder] */
data class FolderAnimationData(
    val isOpening: Boolean,
    val startScale: Float,
    val folderScale: Float,
    val xDistance: Float,
    val yDistance: Float,
    val contentHeightDifference: Float,
    val folderRadiusDifference: Int,
    val initialFolderScale: Float,
    val initialFolderSize: Float,
    val previewOffsetX: Int,
    val scaledPreviewOffsetX: Int,
    val contentOffsetY: Int,
    val defaultDuration: Int,
    val backgroundXDistance: Float,
    val backgroundYDistance: Float,
    val backgroundScaleX: Float,
    val backgroundScaleY: Float,
    val initialFolderHeight: Float,
    val contentTopOffset: Int,
) {

    companion object Factory {
        fun Folder.getAnimationData(isOpening: Boolean): FolderAnimationData {
            val layoutParams = layoutParams as BaseDragLayer.LayoutParams
            val previewBackground = folderIcon.mBackground
            val isAviumLargeFolder = AviumLargeFolderManager.isLargeFolder(mInfo)
            val largeFolderIconBounds = Rect()
            if (isAviumLargeFolder) {
                AviumLargeFolderManager.getIconBounds(folderIcon, largeFolderIconBounds)
            }

            val itemsInPreview: List<View> = getPreviewIconsOnPage(this, 0)
            val previewScale: Float = folderIcon.layoutRule.scaleForItem(itemsInPreview.size, 0)
            val previewSize: Float =
                if (isAviumLargeFolder) {
                    AviumLargeFolderManager.getGridIconSize(folderIcon)
                } else {
                    folderIcon.layoutRule.iconSize * previewScale
                }

            val folderIconWorkspacePosition = Rect()
            val scaleRelativeToDragLayer: Float =
                mActivityContext.dragLayer.getDescendantRectRelativeToSelf(
                    folderIcon,
                    folderIconWorkspacePosition,
                )
            val scaledFolderRadius: Int = previewBackground.scaledRadius
            val baseIconSize: Float =
                if (itemsInPreview.isEmpty()) {
                    mActivityContext.deviceProfile.folderProfile.folderIconSizePx.toFloat()
                } else {
                    getBubbleTextView(itemsInPreview[0]).iconSize.toFloat()
                }
            val initialFolderSize =
                if (isAviumLargeFolder) {
                    largeFolderIconBounds.width() * scaleRelativeToDragLayer
                } else {
                    (scaledFolderRadius * 2) * scaleRelativeToDragLayer
                }
            val initialFolderHeight =
                if (isAviumLargeFolder) {
                    largeFolderIconBounds.height() * scaleRelativeToDragLayer
                } else {
                    initialFolderSize
                }
            val initialFolderScale = previewSize / baseIconSize * scaleRelativeToDragLayer

            val initialPreviewItemOffsetX =
                if (!isAviumLargeFolder && Utilities.isRtl(context.resources)) {
                    (layoutParams.width * initialFolderScale - initialFolderSize).toInt()
                } else {
                    0
                }
            val contentOffsetX = (content.paddingLeft * initialFolderScale).toInt()
            val contentOffsetY = (content.paddingTop * initialFolderScale).toInt()
            val contentTopOffset = paddingTop + content.top

            val initialX =
                if (isAviumLargeFolder) {
                    folderIconWorkspacePosition.left +
                        Math.round(largeFolderIconBounds.left * scaleRelativeToDragLayer) -
                        contentOffsetX
                } else {
                    ((folderIconWorkspacePosition.left +
                        paddingLeft +
                        Math.round(previewBackground.offsetX * scaleRelativeToDragLayer)) -
                        contentOffsetX -
                        initialPreviewItemOffsetX)
                }
            val initialY =
                if (isAviumLargeFolder) {
                    folderIconWorkspacePosition.top +
                        Math.round(largeFolderIconBounds.top * scaleRelativeToDragLayer) -
                        contentTopOffset -
                        contentOffsetY
                } else {
                    ((folderIconWorkspacePosition.top +
                        paddingTop +
                        Math.round(previewBackground.offsetY * scaleRelativeToDragLayer)) -
                        contentTopOffset -
                        contentOffsetY)
                }

            val xDistance = (initialX - layoutParams.x).toFloat()
            val yDistance = (initialY - layoutParams.y).toFloat()
            val backgroundXDistance =
                if (isAviumLargeFolder) {
                    (folderIconWorkspacePosition.left +
                        Math.round(largeFolderIconBounds.left * scaleRelativeToDragLayer) -
                        layoutParams.x).toFloat()
                } else {
                    xDistance
                }
            val backgroundYDistance =
                if (isAviumLargeFolder) {
                    (folderIconWorkspacePosition.top +
                        Math.round(largeFolderIconBounds.top * scaleRelativeToDragLayer) -
                        layoutParams.y -
                        contentTopOffset).toFloat()
                } else {
                    yDistance
                }
            val backgroundScaleX =
                if (isAviumLargeFolder && layoutParams.width > 0) {
                    initialFolderSize / layoutParams.width
                } else {
                    initialFolderScale
                }
            val finalBackgroundHeight = layoutParams.height - contentTopOffset
            val backgroundScaleY =
                if (isAviumLargeFolder && finalBackgroundHeight > 0) {
                    initialFolderHeight / finalBackgroundHeight
                } else {
                    initialFolderScale
                }

            val scaledContentHeight = contentAreaHeight.toFloat() * initialFolderScale
            val contentHeightDifference = contentAreaHeight.toFloat() - scaledContentHeight
            val folderRadiusDifference = previewBackground.scaledRadius - previewBackground.radius

            return FolderAnimationData(
                isOpening = isOpening,
                startScale = if (isOpening) initialFolderScale else 1f,
                folderScale = initialFolderScale / scaleRelativeToDragLayer,
                xDistance = xDistance,
                yDistance = yDistance,
                contentHeightDifference = contentHeightDifference,
                folderRadiusDifference = folderRadiusDifference,
                initialFolderScale = initialFolderScale,
                initialFolderSize = initialFolderSize,
                previewOffsetX = initialPreviewItemOffsetX + contentOffsetX,
                scaledPreviewOffsetX =
                    (initialPreviewItemOffsetX / scaleRelativeToDragLayer).toInt() +
                        folderRadiusDifference,
                contentOffsetY = contentOffsetY,
                defaultDuration =
                    content.resources.getInteger(R.integer.config_materialFolderExpandDuration),
                backgroundXDistance = backgroundXDistance,
                backgroundYDistance = backgroundYDistance,
                backgroundScaleX = backgroundScaleX,
                backgroundScaleY = backgroundScaleY,
                initialFolderHeight = initialFolderHeight,
                contentTopOffset = contentTopOffset,
            )
        }
    }
}
