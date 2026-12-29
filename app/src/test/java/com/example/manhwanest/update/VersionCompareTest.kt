package com.example.manhwanest.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionCompareTest {
    @Test fun newerVersions() {
        assertTrue(VersionCompare.isNewer("v2.1.0", "2.0.0"))
        assertTrue(VersionCompare.isNewer("2.10.0", "2.9.0"))
        assertTrue(VersionCompare.isNewer("3", "2.9.9"))
    }

    @Test fun sameOlderOrUnreadable() {
        assertFalse(VersionCompare.isNewer("2.0", "2.0.0"))
        assertFalse(VersionCompare.isNewer("1.9.9", "2.0.0"))
        assertFalse(VersionCompare.isNewer("latest", "2.0.0"))
    }
}
