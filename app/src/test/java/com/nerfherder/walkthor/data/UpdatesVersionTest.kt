package com.nerfherder.walkthor.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesVersionTest {
    private fun newer(tag: String, installed: String) = Updates.isNewer(tag, installed, 0L, 0L)

    @Test fun rebuildOfSameVersionIsNotNewer() {
        assertFalse(newer("v1.2.1-1", "1.2.1"))
        assertFalse(newer("v1.2.1", "1.2.1"))
    }

    @Test fun realUpdatesStillShow() {
        assertTrue(newer("v1.2.2-1", "1.2.1"))
        assertTrue(newer("v1.3.0", "1.2.1"))
        assertTrue(newer("v1.2.1.2", "1.2.1.1"))
    }
}
