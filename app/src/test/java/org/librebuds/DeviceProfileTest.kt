package org.librebuds

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceProfileTest {
    @Test
    fun acceptsKnownNamesWithoutMatchingSimilarModels() {
        assertTrue(ep10Pro.matches(" BASEUS Bass EP10 Pro "))
        assertTrue(ep10Pro.matches("EP10 Pro"))
        assertFalse(ep10Pro.matches("Baseus Bass BP1 Pro"))
        assertFalse(ep10Pro.matches("Baseus Bass EP10 Pro Ultra"))
        assertFalse(ep10Pro.matches(null))
    }
}
