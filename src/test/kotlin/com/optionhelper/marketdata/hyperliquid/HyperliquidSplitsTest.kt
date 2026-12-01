package com.optionhelper.marketdata.hyperliquid

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

/** 2026-12-02 실측 SNDK 봉(8대1 분할 전후). */
class HyperliquidSplitsTest {
    private val day = Duration.ofDays(1)

    private fun candle(
        start: String,
        price: Double,
    ) = HyperliquidCandle(Instant.parse(start), price, price, price, price, 100.0)

    private fun adjust(
        start: String,
        price: Double,
        length: Duration,
        symbol: String = "SNDK",
    ) = HyperliquidSplits.adjust(symbol, candle(start, price), length)

    @Test
    fun `분할 전 일봉은 가격을 8로 나누고 거래량에 8을 곱한다`() {
        val expected = HyperliquidCandle(Instant.parse("2026-11-19T00:00:00Z"), 94.21125, 94.21125, 94.21125, 94.21125, 800.0)
        assertThat(adjust("2026-11-19T00:00:00Z", 753.69, day)).isEqualTo(expected)
        assertThat(adjust("2026-11-19T00:00:00Z", 753.69, day, "sndk")).isEqualTo(expected)
    }

    @Test
    fun `전환 시각을 걸친 봉은 이미 새 가격이라 그대로 둔다`() {
        assertThat(adjust("2026-11-20T00:00:00Z", 92.583, day).close).isEqualTo(92.583)
        assertThat(adjust("2026-11-20T01:00:00Z", 92.583, Duration.ofMinutes(15)).close).isEqualTo(92.583)
        assertThat(adjust("2026-11-20T01:00:00Z", 92.583, Duration.ofMinutes(30)).close).isEqualTo(92.583)
    }

    @Test
    fun `5분봉은 전환 시각에 끝나는 봉까지 바꾼다`() {
        val fiveMinutes = Duration.ofMinutes(5)
        assertThat(adjust("2026-11-20T01:00:00Z", 753.69, fiveMinutes).close).isEqualTo(94.21125)
        assertThat(adjust("2026-11-20T01:05:00Z", 92.583, fiveMinutes).close).isEqualTo(92.583)
    }

    @Test
    fun `분할이 없는 종목은 그대로 둔다`() {
        assertThat(adjust("2026-11-19T00:00:00Z", 146.0, day, "NVDA").close).isEqualTo(146.0)
        assertThat(adjust("2026-11-19T00:00:00Z", 7000.0, day, "SP500").volume).isEqualTo(100.0)
    }
}
