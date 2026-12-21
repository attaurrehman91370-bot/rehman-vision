package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionComparatorTest {
    @Test fun comparesPatchVersions() {
        assertTrue(AppVersionComparator.isNewer("v1.2.181", "1.2.180"))
        assertFalse(AppVersionComparator.isNewer("1.2.180", "v1.2.181"))
    }

    @Test fun comparesMultiDigitSegmentsNumerically() {
        assertTrue(AppVersionComparator.isNewer("1.10.0", "1.9.99"))
        assertTrue(AppVersionComparator.isNewer("2.0.0", "1.99.99"))
    }

    @Test fun equalVersionsAreNotNewer() {
        assertFalse(AppVersionComparator.isNewer("v1.2.181", "1.2.181"))
    }
}
