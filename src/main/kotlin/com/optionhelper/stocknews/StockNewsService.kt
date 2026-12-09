package com.optionhelper.stocknews

import com.optionhelper.filing.FilingService
import com.optionhelper.marketdata.DailyBarService
import com.optionhelper.marketdata.MarketDataSource
import com.optionhelper.pricing.MarketClock
import com.optionhelper.volatility.RealizedVsExpected
import com.optionhelper.volatility.VolatilityMetrics
import com.optionhelper.watchlist.WatchedSymbol
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration

/** 관심 종목의 오늘 급변 여부(시세)와 최근 SEC 공시를 모은다. 일정에 없는 돌발 소식을 놓치지 않게 하는 칸. */
@Service
class StockNewsService(
    private val filings: FilingService,
    private val marketData: MarketDataSource,
    private val dailyBars: DailyBarService,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun news(): StockNewsResponse {
        val since = clock.instant().minus(Duration.ofDays(FILING_DAYS))
        val rows =
            WatchedSymbol.SYMBOLS.map { symbol ->
                val move = move(symbol)
                StockNewsRow(
                    symbol = symbol,
                    changePct = move?.realizedPct,
                    moveRatio = move?.ratio,
                    surge = move?.surge ?: false,
                    filings = filings.recent(symbol, since).map { FilingView(it.form, it.formLabel, it.items, it.acceptedAt, it.url) },
                    newsUrl = newsUrl(symbol),
                )
            }.filter { it.surge || it.filings.isNotEmpty() }
                .sortedWith(compareByDescending<StockNewsRow> { it.surge }.thenByDescending { it.filings.firstOrNull()?.acceptedAt })
        val links = WatchedSymbol.SYMBOLS.map { NewsLink(it, newsUrl(it)) }
        return StockNewsResponse(rows, links, filings.sourceName, filings.lastFetchedAt, RealizedVsExpected.SURGE_RATIO, FILING_DAYS)
    }

    /** 전일 종가 대비 움직임 ÷ 하루 예상 변동폭. 이 사이트의 ATM IV가 HV20 기반이라 HV20으로 하루 예상폭을 잡는다. */
    private fun move(symbol: String): RealizedVsExpected? =
        runCatching {
            val quote = marketData.stockQuote(symbol)
            val bars = dailyBars.bars(symbol)
            val today = clock.instant().atZone(MarketClock.NEW_YORK).toLocalDate()
            val previousClose = quote.previousClose ?: bars.lastOrNull { it.date.isBefore(today) }?.close
            val hv20 = VolatilityMetrics.historicalVolatility(bars.map { it.close })
            if (previousClose == null || hv20 == null || hv20 <= 0) return@runCatching null
            RealizedVsExpected.of(previousClose, quote.price, VolatilityMetrics.dailyMove(hv20))
        }.onFailure { log.warn("{} 급변 계산 실패: {}", symbol, it.message) }.getOrNull()

    companion object {
        private const val FILING_DAYS = 7L

        /** 여러 매체 기사·보도자료를 한 페이지에 모아 보여 주는 종목 페이지(Finviz). 헤드라인을 가져오지 않고 링크만 둔다. */
        fun newsUrl(symbol: String) = "https://finviz.com/quote.ashx?t=$symbol"
    }
}
