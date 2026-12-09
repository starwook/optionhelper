package com.optionhelper.filing

import com.fasterxml.jackson.databind.JsonNode
import java.time.Instant

/** SEC에 올라온 공시 한 건. url은 공시 원문(SEC 사이트). */
data class SecFiling(
    val symbol: String,
    val form: String,
    val formLabel: String,
    // 8-K 항목 설명(예: "실적 발표"). 6-K·지연 신고는 빈 목록
    val items: List<String>,
    val acceptedAt: Instant,
    val url: String,
    // SEC 접수 번호(공시마다 하나). 본문을 이미 읽었는지 기록하는 키
    val accession: String,
)

/**
 * 주가에 바로 영향을 주는 공시와 정기 보고서만 다룬다(임원 지분 Form 4·144, 주총 서류 등은 뺀다).
 * 형식은 docs/외부API-명세.md 8-3.
 */
object SecFilings {
    val FORM_LABELS =
        mapOf(
            "8-K" to "수시 공시",
            "8-K/A" to "수시 공시 정정",
            "6-K" to "해외 기업 수시 공시",
            "NT 10-Q" to "분기 보고서 제출 지연",
            "NT 10-K" to "연차 보고서 제출 지연",
            "10-Q" to "분기 보고서",
            "10-K" to "연차 보고서",
            "20-F" to "해외 기업 연차 보고서",
        )

    // 앞으로의 일정(자사주 매입 시작일, 배당일 등)이 적혀 있을 수 있어 본문을 읽어 볼 양식
    val SCAN_FORMS = setOf("8-K", "8-K/A", "6-K", "10-Q", "10-K", "20-F")

    // 제출 지연 신고(Rule 12b-25)로 늘어나는 기한: 분기 보고서 5일, 연차 보고서 15일
    private val LATE_FILING_EXTENSION_DAYS = mapOf("NT 10-Q" to 5L, "NT 10-K" to 15L)

    /**
     * 제출 지연 신고의 연장 기한(미국 동부 날짜). 원래 기한 다음 날까지 신고하므로 접수일 + 연장 일수로 잡는다(근사값).
     * 이날까지 보고서가 안 나오면 상장 유지 문제로 번질 수 있어 달력에 미리 띄운다.
     */
    fun lateFilingDeadline(filing: SecFiling): java.time.LocalDate? =
        LATE_FILING_EXTENSION_DAYS[filing.form]?.let { days ->
            filing.acceptedAt.atZone(java.time.ZoneId.of("America/New_York")).toLocalDate().plusDays(days)
        }

    // 8-K 항목 번호 → 설명. 9.01(첨부 서류)은 내용이 없어 뺀다
    private val ITEM_LABELS =
        mapOf(
            "1.01" to "중요 계약 체결",
            "1.02" to "중요 계약 종료",
            "1.05" to "사이버 보안 사고",
            "2.01" to "인수·매각 완료",
            "2.02" to "실적 발표",
            "2.03" to "채무 발생",
            "2.05" to "구조조정 비용",
            "2.06" to "자산 손상",
            "3.01" to "상장 유지 문제",
            "3.02" to "주식 발행",
            "4.01" to "회계법인 변경",
            "4.02" to "과거 재무제표 신뢰 불가",
            "5.02" to "임원 변경",
            "5.03" to "정관 변경",
            "5.07" to "주총 결과",
            "7.01" to "공정 공시(FD)",
            "8.01" to "기타 중요 사항",
        )

    /** `data.sec.gov/submissions/CIK….json` 응답에서 보여 줄 양식만, 최신순. */
    fun parse(
        symbol: String,
        cik: Long,
        json: JsonNode,
    ): List<SecFiling> {
        val recent = json.path("filings").path("recent")
        val forms = recent.path("form")
        return (0 until forms.size()).mapNotNull { i ->
            val form = forms[i].asText()
            val label = FORM_LABELS[form] ?: return@mapNotNull null
            val accession = recent.path("accessionNumber")[i].asText()
            SecFiling(
                symbol = symbol,
                form = form,
                formLabel = label,
                items = itemLabels(recent.path("items")[i]?.asText().orEmpty()),
                acceptedAt = Instant.parse(recent.path("acceptanceDateTime")[i].asText()),
                url = "https://www.sec.gov/Archives/edgar/data/$cik/${accession.replace(
                    "-",
                    "",
                )}/${recent.path("primaryDocument")[i].asText()}",
                accession = accession,
            )
        }.sortedByDescending { it.acceptedAt }
    }

    fun itemLabels(items: String): List<String> =
        items.split(",").map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { ITEM_LABELS[it] }
}
