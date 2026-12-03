package com.crowleysimon.browser.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseDriftTest {
    @Test
    fun everyDeclaredLibraryIsCovered() {
        val toml = sequenceOf(
            File("gradle/libs.versions.toml"),
            File("../gradle/libs.versions.toml"),
        ).first { it.exists() }.readText()
        val groups = Regex("""group = "([^"]+)"""").findAll(toml)
            .map { it.groupValues[1] }
            .filterNot { it == "com.crowleysimon" || it.startsWith("com.crowleysimon.") }
            .distinct()
            .toList()
        val covered = Licenses.entries.map { it.groupPrefix }
        val missing = groups.filterNot { group ->
            covered.any { prefix -> group == prefix || group.startsWith("$prefix.") }
        }
        assertTrue("licences missing for: $missing", missing.isEmpty())
    }

    @Test
    fun bundledDataLicencesArePinned() {
        val readability = Licenses.entries.first { it.name.contains("Readability") }
        val peterLowe = Licenses.entries.first { it.name.contains("Peter Lowe") }
        assertEquals("Apache-2.0", readability.licence)
        assertEquals("MIT", peterLowe.licence)
    }
}
