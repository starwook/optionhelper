package com.optionhelper.stocknews

import com.optionhelper.filing.FilingService
import com.optionhelper.watchlist.WatchedSymbol
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration

/** 관심 종목의 최근 SEC 공시를 모은다. 일정에 없는 돌발 소식을 놓치지 않게 하는 칸. */
@Service
class StockNewsService(
    private val filings: FilingService,
    private val clock: Clock,
) {
    fun news(): StockNewsResponse {
        val since = clock.instant().minus(Duration.ofDays(FILING_DAYS))
        val rows =
            WatchedSymbol.SYMBOLS.map { symbol ->
                StockNewsRow(
                    symbol = symbol,
                    filings = filings.recent(symbol, since).map { FilingView(it.form, it.formLabel, it.items, it.acceptedAt, it.url) },
                    newsUrl = newsUrl(symbol),
                )
            }.filter { it.filings.isNotEmpty() }
                .sortedByDescending { it.filings.first().acceptedAt }
        val links = WatchedSymbol.SYMBOLS.map { NewsLink(it, newsUrl(it)) }
        return StockNewsResponse(rows, links, filings.sourceName, filings.lastFetchedAt, FILING_DAYS)
    }

    companion object {
        private const val FILING_DAYS = 7L

        /** 여러 매체 기사·보도자료를 한 페이지에 모아 보여 주는 종목 페이지(Finviz). 헤드라인을 가져오지 않고 링크만 둔다. */
        fun newsUrl(symbol: String) = "https://finviz.com/quote.ashx?t=$symbol"
    }
}
