package com.optionhelper.filing

import com.optionhelper.watchlist.WatchedSymbol
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * 관심 종목 공시를 백그라운드로 5분마다 받아 메모리에 둔다(다시 받을 수 있어 DB에 저장하지 않는다).
 * 화면 요청은 메모리만 읽는다. 10종목 × 5분이라 SEC 요청 제한(초당 10회)에 한참 못 미친다.
 */
@Service
class FilingService(
    private val source: FilingSource,
    private val clock: Clock,
    @Value("\${optionhelper.filing.background-refresh:true}") private val enabled: Boolean,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val filings = ConcurrentHashMap<String, List<SecFiling>>()

    @Volatile
    private var fetchedAt: Instant? = null

    val lastFetchedAt: Instant? get() = fetchedAt

    val sourceName: String get() = source.name

    @Scheduled(initialDelay = 20_000, fixedDelay = REFRESH_MS)
    fun refresh() {
        if (!enabled) return
        WatchedSymbol.SYMBOLS.forEach { symbol ->
            runCatching { source.recent(symbol) }
                .onSuccess { filings[symbol] = it }
                .onFailure { log.warn("공시 조회 실패({}): {}", symbol, it.message) }
            Thread.sleep(CALL_GAP_MS)
        }
        fetchedAt = clock.instant()
    }

    /** since 이후 공시, 종목별 최신순. 아직 못 받았으면 소스에서 바로 받는다(백그라운드가 꺼진 테스트·첫 요청). */
    fun recent(
        symbol: String,
        since: Instant,
    ): List<SecFiling> {
        val list = filings[symbol] ?: runCatching { source.recent(symbol) }.getOrDefault(emptyList()).also { filings[symbol] = it }
        return list.filter { it.acceptedAt.isAfter(since) }
    }

    private companion object {
        const val REFRESH_MS = 5 * 60 * 1000L
        const val CALL_GAP_MS = 200L
    }
}
