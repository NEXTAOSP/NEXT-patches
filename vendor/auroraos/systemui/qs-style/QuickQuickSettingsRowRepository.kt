/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.systemui.qs.panels.data.repository

import android.content.Context
import android.content.res.Resources
import android.database.ContentObserver
import android.net.Uri
import android.os.UserHandle
import android.provider.Settings
import com.android.systemui.common.ui.data.repository.ConfigurationRepository
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.res.R
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.util.kotlin.emitOnStart
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** AuroraOS: Voltage QS panel style — QQS row count from Settings.System. */
@SysUISingleton
class QuickQuickSettingsRowRepository
@Inject
constructor(
    @Application private val context: Context,
    @ShadeDisplayAware private val resources: Resources,
    @ShadeDisplayAware private val configurationRepository: ConfigurationRepository,
) {
    private fun settingsChanges(): Flow<Unit> = callbackFlow {
        val uris: List<Uri> = listOf(Settings.System.getUriFor(KEY_QQS_ROWS))
        val observer =
            object : ContentObserver(/* handler */ null) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    trySend(Unit)
                }
            }
        val cr = context.contentResolver
        uris.forEach {
            cr.registerContentObserver(it, /* notifyForDescendants */ false, observer, UserHandle.USER_ALL)
        }
        awaitClose { cr.unregisterContentObserver(observer) }
    }

    private fun readRows(): Int {
        val def = resources.getInteger(R.integer.quick_qs_paginated_grid_num_rows)
        return Settings.System.getIntForUser(
                context.contentResolver,
                KEY_QQS_ROWS,
                def,
                UserHandle.USER_CURRENT,
            )
            .coerceAtLeast(1)
    }

    val rows =
        merge(configurationRepository.onConfigurationChange, settingsChanges())
            .emitOnStart()
            .map { readRows() }
            .distinctUntilChanged()

    private companion object {
        const val KEY_QQS_ROWS = "qqs_tiles_rows"
    }
}
