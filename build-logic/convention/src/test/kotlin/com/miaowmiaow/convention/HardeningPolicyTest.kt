package com.miaowmiaow.convention

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.miaowmiaow.convention.policy.HardeningPolicy

/** 加固增强项的全局旁路优先级：`-PdisableHardening=true` 必须压过任何单独开关。 */
class HardeningPolicyTest {

    @Test
    fun `global disable wins over per-feature switches and defaults`() {
        assertFalse(HardeningPolicy.resolveEnabled("true", "true", default = false))
        assertFalse(HardeningPolicy.resolveEnabled("true", "true", default = true))
        assertFalse(HardeningPolicy.resolveEnabled(" true ", null, default = true))
    }

    @Test
    fun `without global disable each enhancement follows its own switch`() {
        assertTrue(HardeningPolicy.resolveEnabled(null, "true", default = false))
        assertFalse(HardeningPolicy.resolveEnabled(null, null, default = false))
        assertTrue(HardeningPolicy.resolveEnabled(null, null, default = true))
        assertTrue(HardeningPolicy.resolveEnabled("false", null, default = true))
        assertFalse(HardeningPolicy.resolveEnabled(null, "false", default = true))
        assertTrue(HardeningPolicy.resolveEnabled(null, "True", default = false))
    }

    @Test
    fun `global disable flag only treats explicit true as disabled`() {
        assertTrue(HardeningPolicy.resolveDisabled("true"))
        assertTrue(HardeningPolicy.resolveDisabled(" true "))
        assertFalse(HardeningPolicy.resolveDisabled(null))
        assertFalse(HardeningPolicy.resolveDisabled(""))
        assertFalse(HardeningPolicy.resolveDisabled("false"))
    }
}