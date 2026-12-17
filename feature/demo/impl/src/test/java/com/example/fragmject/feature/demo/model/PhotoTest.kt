package com.example.fragmject.feature.demo.model

import com.example.fragmject.core.ui.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PhotoTest {

    @Test
    fun `avatar resource wraps ids and falls back for negative ids`() {
        assertEquals(R.mipmap.avatar_1_raster, Photo(-1).getAvatarRes())
        assertEquals(R.mipmap.avatar_1_raster, Photo(0).getAvatarRes())
        assertEquals(R.mipmap.avatar_3_raster, Photo(2).getAvatarRes())
        assertEquals(R.mipmap.avatar_1_raster, Photo(6).getAvatarRes())
    }
}
