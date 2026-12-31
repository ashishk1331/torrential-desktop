package dev.torrential.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenKindTest {
    @Test
    fun televisionUiModeIsATv() {
        assertEquals(DeviceClass.Tv, ScreenKind.of(ScreenKind.UI_MODE_TV, false, 960))
    }

    @Test
    fun leanbackFeatureIsATv() {
        assertEquals(DeviceClass.Tv, ScreenKind.of(1, true, 1080))
    }

    @Test
    fun smallNonTvIsAPhone() {
        assertEquals(DeviceClass.Phone, ScreenKind.of(1, false, 411))
    }

    @Test
    fun wideNonTvIsATablet() {
        assertEquals(DeviceClass.Tablet, ScreenKind.of(1, false, 800))
    }
}
