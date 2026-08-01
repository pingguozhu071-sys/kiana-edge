package com.asmrplayer.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.concurrent.TimeUnit

class FormatUtilsTest {

    @Test
    fun `formatDuration with zero returns 00_00`() {
        assertThat(FormatUtils.formatDuration(0L)).isEqualTo("00:00")
    }

    @Test
    fun `formatDuration with negative returns 00_00`() {
        assertThat(FormatUtils.formatDuration(-1000L)).isEqualTo("00:00")
    }

    @Test
    fun `formatDuration with seconds only`() {
        assertThat(FormatUtils.formatDuration(30_000L)).isEqualTo("00:30")
    }

    @Test
    fun `formatDuration with minutes and seconds`() {
        assertThat(FormatUtils.formatDuration(195_000L)).isEqualTo("03:15")
    }

    @Test
    fun `formatDuration with hours minutes seconds`() {
        val ms = TimeUnit.HOURS.toMillis(1) +
                 TimeUnit.MINUTES.toMillis(30) +
                 TimeUnit.SECONDS.toMillis(45)
        assertThat(FormatUtils.formatDuration(ms)).isEqualTo("1:30:45")
    }

    @Test
    fun `formatDurationShort with zero returns 0_00`() {
        assertThat(FormatUtils.formatDurationShort(0L)).isEqualTo("0:00")
    }

    @Test
    fun `formatDurationShort with valid duration`() {
        assertThat(FormatUtils.formatDurationShort(125_000L)).isEqualTo("2:05")
    }

    @Test
    fun `formatFileSize with zero bytes`() {
        assertThat(FormatUtils.formatFileSize(0L)).isEqualTo("0 B")
    }

    @Test
    fun `formatFileSize with negative bytes`() {
        assertThat(FormatUtils.formatFileSize(-100L)).isEqualTo("0 B")
    }

    @Test
    fun `formatFileSize with bytes`() {
        assertThat(FormatUtils.formatFileSize(500L)).isEqualTo("500.0 B")
    }

    @Test
    fun `formatFileSize with kilobytes`() {
        assertThat(FormatUtils.formatFileSize(1024L)).isEqualTo("1.0 KB")
    }

    @Test
    fun `formatFileSize with megabytes`() {
        assertThat(FormatUtils.formatFileSize(5 * 1024 * 1024L)).isEqualTo("5.0 MB")
    }

    @Test
    fun `formatFileSize with gigabytes`() {
        assertThat(FormatUtils.formatFileSize(2L * 1024 * 1024 * 1024)).isEqualTo("2.0 GB")
    }

    @Test
    fun `formatSpeed with 1x returns 1x`() {
        assertThat(FormatUtils.formatSpeed(1.0f)).isEqualTo("1x")
    }

    @Test
    fun `formatSpeed with 1_5x returns 1_50x`() {
        assertThat(FormatUtils.formatSpeed(1.5f)).isEqualTo("1.50x")
    }

    @Test
    fun `formatSpeed with 0_75x returns 0_75x`() {
        assertThat(FormatUtils.formatSpeed(0.75f)).isEqualTo("0.75x")
    }

    @Test
    fun `formatRemainingTime with valid duration`() {
        assertThat(FormatUtils.formatRemainingTime(125_000L)).isEqualTo("2:05")
    }

    @Test
    fun `parseTimeString with valid mm_ss`() {
        assertThat(FormatUtils.parseTimeString("3:15")).isEqualTo(195_000L)
    }

    @Test
    fun `parseTimeString with valid hh_mm_ss`() {
        assertThat(FormatUtils.parseTimeString("1:30:45")).isEqualTo(
            TimeUnit.HOURS.toMillis(1) + TimeUnit.MINUTES.toMillis(30) + TimeUnit.SECONDS.toMillis(45)
        )
    }

    @Test
    fun `parseTimeString with invalid format returns null`() {
        assertThat(FormatUtils.parseTimeString("invalid")).isNull()
    }

    @Test
    fun `parseTimeString with empty string returns null`() {
        assertThat(FormatUtils.parseTimeString("")).isNull()
    }

    @Test
    fun `parseTimeString with non-numeric returns null`() {
        assertThat(FormatUtils.parseTimeString("ab:cd")).isNull()
    }

    @Test
    fun `parseTimeString with single number returns null`() {
        assertThat(FormatUtils.parseTimeString("123")).isNull()
    }

    @Test
    fun `parseTimeString with too many parts returns null`() {
        assertThat(FormatUtils.parseTimeString("1:2:3:4")).isNull()
    }

    // ERROR SIMULATION TESTS
    @Test
    fun `formatDuration with Long MAX_VALUE does not crash`() {
        val result = FormatUtils.formatDuration(Long.MAX_VALUE)
        assertThat(result).isNotEmpty()
    }

    @Test
    fun `formatFileSize with Long MAX_VALUE handles gracefully`() {
        val result = FormatUtils.formatFileSize(Long.MAX_VALUE)
        assertThat(result).isNotEmpty()
    }

    @Test
    fun `parseTimeString with very large numbers handles gracefully`() {
        val result = FormatUtils.parseTimeString("999999999:999999999")
        // Should not crash, might overflow but that's acceptable
        assertThat(result).isNotNull()
    }
}
