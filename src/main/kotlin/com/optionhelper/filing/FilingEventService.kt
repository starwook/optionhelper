package com.optionhelper.filing

import com.optionhelper.claude.ClaudeBudgetExceeded
import com.optionhelper.claude.ClaudeClient
import com.optionhelper.watchlist.WatchedSymbol
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 공시에서 찾은 관심 종목의 예정 이벤트(미국 날짜). 시장 달력에 "예정"으로 보여 준다. */
@Entity
@Table(name = "company_event", indexes = [Index(name = "idx_company_event_date", columnList = "eventDate")])
class CompanyEventEntity(
    @Column(nullable = false, length = 16)
    val symbol: String,
    @Column(nullable = false)
    val eventDate: LocalDate,
    @Column(nullable = false, length = 100)
    val title: String,
    @Column(nullable = false, length = 16)
    val form: String,
    @Column(nullable = false, length = 500)
    val sourceUrl: String,
    @Column(nullable = false, length = 32)
    val accession: String,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
)

/** 본문을 읽은 공시. 같은 공시를 두 번 읽지 않게(Claude 호출을 아끼게) 기록한다. */
@Entity
@Table(name = "filing_scan")
class FilingScanEntity(
    @Id
    @Column(length = 32)
    val accession: String,
    @Column(nullable = false, length = 16)
    val symbol: String,
    @Column(nullable = false)
    val scannedAt: Instant,
    @Column(nullable = false)
    val eventCount: Int,
)

interface CompanyEventRepository : JpaRepository<CompanyEventEntity, Long> {
    fun findByEventDateGreaterThanEqualOrderByEventDate(from: LocalDate): List<CompanyEventEntity>
}

interface FilingScanRepository : JpaRepository<FilingScanEntity, String>

data class CompanyEvent(val symbol: String, val date: LocalDate, val title: String, val form: String, val sourceUrl: String)

/**
 * 관심 종목의 최근 공시 본문을 읽어 앞으로의 일정을 뽑는다(30분마다, 새 공시만).
 * 날짜가 든 문장이 없으면 Claude를 부르지 않는다. 제출 지연 신고는 규칙으로 연장 기한을 바로 만든다.
 * Claude 키가 없으면 지연 신고 기한만 만든다.
 */
@Service
class FilingEventService(
    private val source: FilingSource,
    private val claude: ClaudeClient,
    private val events: CompanyEventRepository,
    private val scans: FilingScanRepository,
    private val clock: Clock,
    @Value("\${optionhelper.filing.background-refresh:true}") private val enabled: Boolean,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun upcoming(from: LocalDate): List<CompanyEvent> =
        events.findByEventDateGreaterThanEqualOrderByEventDate(
            from,
        ).map { CompanyEvent(it.symbol, it.eventDate, it.title, it.form, it.sourceUrl) }

    @Scheduled(initialDelay = 60_000, fixedDelay = REFRESH_MS)
    fun refresh() {
        if (enabled) scanAll()
    }

    /** 최근 [LOOKBACK_DAYS]일 공시 중 아직 안 읽은 것을 최신순으로 읽는다. 이번 달 Claude 상한에 닿으면 멈춘다(다음 달에 이어서). */
    fun scanAll() {
        val since = clock.instant().minus(Duration.ofDays(LOOKBACK_DAYS))
        val pending =
            WatchedSymbol.SYMBOLS.flatMap { symbol ->
                runCatching { source.recent(symbol) }
                    .onFailure { log.warn("공시 목록 조회 실패({}): {}", symbol, it.message) }
                    .getOrDefault(emptyList())
            }.filter { it.acceptedAt.isAfter(since) && !scans.existsById(it.accession) }
                .sortedByDescending { it.acceptedAt }
        for (filing in pending) {
            val found =
                try {
                    scan(filing) ?: continue
                } catch (e: ClaudeBudgetExceeded) {
                    log.info("공시 예정 이벤트: {}", e.message)
                    return
                } catch (e: Exception) {
                    log.warn("공시 읽기 실패({} {}): {}", filing.symbol, filing.form, e.message)
                    continue
                }
            found.forEach { events.save(CompanyEventEntity(filing.symbol, it.date, it.title, filing.form, filing.url, filing.accession)) }
            scans.save(FilingScanEntity(filing.accession, filing.symbol, clock.instant(), found.size))
            if (found.isNotEmpty()) log.info("공시 예정 이벤트({} {}): {}", filing.symbol, filing.form, found)
        }
    }

    /** 한 공시의 예정 이벤트. 읽지 않고 넘길 공시(Claude 꺼짐)는 null이라 다음에 다시 본다. */
    private fun scan(filing: SecFiling): List<ExtractedEvent>? {
        SecFilings.lateFilingDeadline(
            filing,
        )?.let { return listOf(ExtractedEvent(it, "${filing.formLabel.removeSuffix(" 제출 지연")} 연장 제출 기한")) }
        if (filing.form !in SecFilings.SCAN_FORMS) return emptyList()
        if (!claude.enabled) return null
        Thread.sleep(SEC_GAP_MS)
        val filedOn = filing.acceptedAt.atZone(NEW_YORK).toLocalDate()
        val snippets = FilingEvents.snippets(FilingEvents.text(source.document(filing.url)), filedOn)
        if (snippets.isEmpty()) return emptyList()
        val answer =
            claude.ask(
                "filing-event:${filing.symbol}:${filing.accession}",
                FilingEvents.prompt(filing.symbol, filing.form, snippets),
            )
        return FilingEvents.parse(answer.text, snippets)
    }

    private companion object {
        const val REFRESH_MS = 30 * 60 * 1000L

        // 처음 켤 때 이만큼 거슬러 읽는다(분기 보고서 한 번은 들어가게)
        const val LOOKBACK_DAYS = 120L
        const val SEC_GAP_MS = 200L
        val NEW_YORK: ZoneId = ZoneId.of("America/New_York")
    }
}
