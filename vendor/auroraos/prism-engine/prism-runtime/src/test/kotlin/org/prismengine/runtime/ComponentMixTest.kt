// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ComponentMixTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun eachComponentReplacesOnlyItsOwnDocumentAndSurvivesRestart() {
        val original = theme("win10-metro", withOverride = true)
        val donor = theme("md3-expressive")
        for (component in ThemeComponent.entries) {
            val mixed = original.withComponentFrom(component, donor)
            assertEquals(
                original.documents + (component.document to donor.documents.getValue(component.document)),
                mixed.documents,
            )
            assertEquals(original.appOverrides, mixed.appOverrides)
            assertTrue(mixed.properties.none { it.target.substringBefore('.') == component.document })
            val file = File(folder.newFolder(), "active.prism")
            PackIo.write(mixed, file)
            val reopened = PackIo.read(file)
            assertTrue(mixed.matches(reopened))
            assertEquals(original.resolveForApp("com.android.settings").appearance,
                reopened.resolveForApp("com.android.settings").appearance)
        }
    }

    private fun theme(id: String, withOverride: Boolean = false): PrismPack {
        val file = folder.newFile()
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(entry: String, resource: String) {
                zip.putNextEntry(ZipEntry(entry))
                requireNotNull(javaClass.getResourceAsStream(resource)).use { it.copyTo(zip) }
                zip.closeEntry()
            }
            for (name in listOf("manifest", "archetype", "tokens", "motion", "properties")) {
                add("$name.json", "/$id/$name.json")
            }
            if (withOverride) {
                add("apps/com.android.settings/tokens.json", "/md3-expressive/tokens.json")
            }
        }
        return PackIo.read(file)
    }
}
