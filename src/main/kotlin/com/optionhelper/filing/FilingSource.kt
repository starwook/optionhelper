package com.optionhelper.filing

import com.fasterxml.jackson.databind.JsonNode
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import java.time.Clock
import java.time.Duration

/** 종목별 최근 공시를 주는 곳. 공시하지 않는 종목(SOXL 등)은 빈 목록. */
interface FilingSource {
    val name: String

    fun recent(symbol: String): List<SecFiling>

    /** 공시 원문(HTML 등)의 내용. */
    fun document(url: String): String
}

/**
 * SEC EDGAR(키 없음, 공공 정보라 재배포 가능). 요청 제한 초당 10회, User-Agent에 이름과 연락 이메일을 넣으라고 한다
 * (docs/외부API-명세.md 8절).
 */
@Component
@ConditionalOnProperty(prefix = "optionhelper.filing", name = ["source"], havingValue = "sec", matchIfMissing = true)
class SecEdgarFilingSource(
    restClientBuilder: RestClient.Builder,
    @Value("\${optionhelper.filing.user-agent:optionhelper}") userAgent: String,
) : FilingSource {
    private val client = restClientBuilder.baseUrl("https://data.sec.gov").defaultHeader("User-Agent", userAgent).build()

    // 공시 원문은 www.sec.gov에 있다
    private val archive = restClientBuilder.defaultHeader("User-Agent", userAgent).build()

    override val name = "미국 증권거래위원회(SEC)"

    override fun recent(symbol: String): List<SecFiling> {
        val cik = CIK[symbol] ?: return emptyList()
        val json =
            client.get().uri("/submissions/CIK%010d.json".format(cik)).retrieve().body(JsonNode::class.java)
                ?: error("SEC 응답이 비었습니다")
        return SecFilings.parse(symbol, cik, json)
    }

    override fun document(url: String): String {
        require(url.startsWith("https://www.sec.gov/Archives/")) { "SEC 공시 원문 주소가 아닙니다: $url" }
        return archive.get().uri(url).retrieve().body(String::class.java) ?: ""
    }

    companion object {
        // sec.gov/files/company_tickers.json 실측(2026-12-10). SOXL(ETF)은 회사 공시가 없다
        val CIK =
            mapOf(
                "NVDA" to 1045810L,
                "AMD" to 2488L,
                "AVGO" to 1730168L,
                "TSM" to 1046179L,
                "MU" to 723125L,
                "INTC" to 50863L,
                "QCOM" to 804328L,
                "ARM" to 1973239L,
                "SNDK" to 2023554L,
                "SKHY" to 2120882L,
            )
    }
}

/** 네트워크 없이 테스트·화면 확인용. NVDA에 하루 전 실적 8-K, MU에 사흘 전 제출 지연 신고 하나씩. 원문은 자사주 문장 하나. */
@Component
@ConditionalOnProperty(prefix = "optionhelper.filing", name = ["source"], havingValue = "fake")
class FakeFilingSource(private val clock: Clock) : FilingSource {
    override val name = "가짜 데이터"

    override fun recent(symbol: String): List<SecFiling> {
        val now = clock.instant()
        return when (symbol) {
            "NVDA" ->
                listOf(
                    SecFiling(
                        symbol,
                        "8-K",
                        "수시 공시",
                        listOf("실적 발표"),
                        now.minus(Duration.ofDays(1)),
                        "https://www.sec.gov/",
                        "fake-nvda-8k",
                    ),
                )
            "MU" ->
                listOf(
                    SecFiling(
                        symbol,
                        "NT 10-Q",
                        "분기 보고서 제출 지연",
                        emptyList(),
                        now.minus(Duration.ofDays(3)),
                        "https://www.sec.gov/",
                        "fake-mu-nt",
                    ),
                )
            else -> emptyList()
        }
    }

    override fun document(url: String): String =
        "<p>On October 8, 2026, our Board authorized repurchases to be made from December 9, 2026 to \$35 billion.</p>"
}
