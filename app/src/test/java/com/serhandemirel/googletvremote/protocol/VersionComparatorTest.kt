package com.serhandemirel.googletvremote.protocol

import com.serhandemirel.googletvremote.update.VersionComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {

    @Test
    fun isNewer_handlesStandardSemverAndPrefix() {
        assertTrue(VersionComparator.isNewer("v1.2.0", "1.1.0"))
        assertTrue(VersionComparator.isNewer("V1.2.1", "v1.2.0"))
        assertTrue(VersionComparator.isNewer("2.0.0", "1.9.9"))
        assertTrue(VersionComparator.isNewer("1.2.1", "1.2"))
    }

    @Test
    fun isNewer_handlesMultiDigitSegmentsNumerically() {
        assertTrue(VersionComparator.isNewer("v1.10.0", "1.2.0"))
        assertTrue(VersionComparator.isNewer("1.2.10", "1.2.2"))
        assertFalse(VersionComparator.isNewer("v1.2.0", "1.10.0"))
    }

    @Test
    fun isNewer_returnsFalseForEqualOrOlderVersions() {
        assertFalse(VersionComparator.isNewer("v1.2.0", "1.2.0"))
        assertFalse(VersionComparator.isNewer("1.2.0", "v1.2.0"))
        assertFalse(VersionComparator.isNewer("1.2.0", "1.2"))
        assertFalse(VersionComparator.isNewer("v1.1.0", "1.2.0"))
        assertFalse(VersionComparator.isNewer("0.9.9", "1.0.0"))
    }

    @Test
    fun isNewer_returnsFalseForMalformedStrings() {
        assertFalse(VersionComparator.isNewer("", "1.0.0"))
        assertFalse(VersionComparator.isNewer("v", "1.0.0"))
        assertFalse(VersionComparator.isNewer("abc", "1.0.0"))
        assertFalse(VersionComparator.isNewer("1.x.0", "1.0.0"))
        assertFalse(VersionComparator.isNewer("v1.2.0", "not-a-version"))
        assertFalse(VersionComparator.isNewer("1..0", "1.0.0"))
    }

    @Test
    fun normalize_stripsLeadingVAndWhitespace() {
        assertEquals("1.2.0", VersionComparator.normalize("  v1.2.0 "))
        assertEquals("2.0.1", VersionComparator.normalize("V2.0.1"))
    }
}
