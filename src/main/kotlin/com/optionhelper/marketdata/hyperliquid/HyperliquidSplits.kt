package com.optionhelper.marketdata.hyperliquid

import java.time.Duration
import java.time.Instant

/** 주식 1주가 [ratio]주가 된 분할. [switchedAt]은 봉 가격이 새 기준으로 바뀐 시각(공시의 분할일이 아니라 실측). */
data class HyperliquidSplit(val ratio: Double, val switchedAt: Instant)

/** Hyperliquid 봉은 분할 조정이 안 돼 있어 분할 전 봉을 지금 기준으로 바꾼다(docs/외부API-명세.md 5-3). 새 분할은 여기에 추가한다. */
object HyperliquidSplits {
    private val SPLITS =
        mapOf("SNDK" to listOf(HyperliquidSplit(8.0, Instant.parse("2026-11-20T01:05:00Z"))))

    /** 전환 시각까지 끝난 봉만 바꾼다. 전환 시각을 걸친 봉(그날 일봉, 01:00 시작 15·30분봉)은 이미 새 가격으로 온다(실측). */
    fun adjust(
        symbol: String,
        candle: HyperliquidCandle,
        length: Duration,
    ): HyperliquidCandle {
        val ratio =
            SPLITS[symbol.uppercase()].orEmpty()
                .filter { !candle.start.plus(length).isAfter(it.switchedAt) }
                .fold(1.0) { acc, split -> acc * split.ratio }
        return candle.copy(
            open = candle.open / ratio,
            high = candle.high / ratio,
            low = candle.low / ratio,
            close = candle.close / ratio,
            volume = candle.volume * ratio,
        )
    }
}
