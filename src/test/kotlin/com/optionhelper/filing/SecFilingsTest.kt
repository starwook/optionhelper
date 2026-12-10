package com.optionhelper.filing

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant

class SecFilingsTest {
    // data.sec.gov/submissions 응답 모양(열 단위 배열, 2026-12-10 NVDA 실측에서 줄임)
    private val json =
        ObjectMapper().readTree(
            """
            {"filings": {"recent": {
              "accessionNumber": ["0001921094-26-001293", "0001045810-26-000095", "0001045810-26-000088"],
              "acceptanceDateTime": ["2026-12-07T21:43:21.000Z", "2026-12-04T21:45:13.000Z", "2026-11-17T21:20:51.000Z"],
              "form": ["144", "NT 10-Q", "8-K"],
              "items": ["", "", "2.02,9.01"],
              "primaryDocument": ["xsl144X01/primary_doc.xml", "q3fy27nt10-q.htm", "nvda-20261117.htm"]
            }}}
            """.trimIndent(),
        )

    @Test
    fun `보여 줄 양식만 남기고 8-K 항목을 설명으로 바꾼다`() {
        val filings = SecFilings.parse("NVDA", 1045810, json)

        assertThat(filings.map { it.form }).containsExactly("NT 10-Q", "8-K")
        assertThat(filings[0].formLabel).isEqualTo("분기 보고서 제출 지연")
        assertThat(filings[0].acceptedAt).isEqualTo(Instant.parse("2026-12-04T21:45:13Z"))
        // 같은 공시를 두 번 읽지 않게 기록하는 키(DB 열 32자 안)
        assertThat(filings[0].accession).isEqualTo("0001045810-26-000095")
        assertThat(filings[0].url).isEqualTo("https://www.sec.gov/Archives/edgar/data/1045810/000104581026000095/q3fy27nt10-q.htm")
        // 9.01(첨부 서류)은 뺀다
        assertThat(filings[1].items).containsExactly("실적 발표")
    }
}
