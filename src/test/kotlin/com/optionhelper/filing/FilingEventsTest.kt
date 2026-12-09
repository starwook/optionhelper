package com.optionhelper.filing

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate

class FilingEventsTest {
    // MU 10-K(2026-10-09 접수) 실제 문장을 줄인 것
    private val html =
        """
        <p>On October 8, 2026, our Board of Directors authorized an increase in the amount authorized for a total authorization of
        $35.16&#160;billion. Any repurchases under the stock repurchase program will be made from December 9, 2026 in accordance
        with our CHIPS Act direct funding agreements.</p>
        <p>Any repurchases under the stock repurchase program will be made from December 9, 2026 in accordance with our CHIPS Act direct funding agreements.</p>
        <p>Our notes mature on February 15, 2033. The fiscal year ended September 3, 2026.</p>
        """.trimIndent()

    @Test
    fun `접수일 뒤 몇 달 안의 날짜가 든 문장만, 같은 문장은 한 번`() {
        val snippets = FilingEvents.snippets(FilingEvents.text(html), LocalDate.of(2026, 10, 9))

        assertThat(snippets).hasSize(1)
        assertThat(snippets[0].date).isEqualTo(LocalDate.of(2026, 12, 9))
        assertThat(snippets[0].text).startsWith("Any repurchases").endsWith("agreements.")
    }

    @Test
    fun `Claude 답에서 문장에 있던 날짜의 이벤트만 읽는다`() {
        val snippets = listOf(DateSnippet(LocalDate.of(2026, 12, 9), "..."))
        val answer =
            """
            답입니다 {"events": [{"date": "2026-12-09", "title": "자사주 매입 재개(한도 351억 달러)"},
            {"date": "2027-01-01", "title": "문장에 없던 날짜"}, {"date": "2026-12-09", "title": " "}]}
            """.trimIndent()

        assertThat(FilingEvents.parse(answer, snippets)).containsExactly(ExtractedEvent(LocalDate.of(2026, 12, 9), "자사주 매입 재개(한도 351억 달러)"))
        assertThat(FilingEvents.parse("모르겠습니다", snippets)).isEmpty()
    }

    @Test
    fun `제출 지연 신고의 연장 기한 - 분기 보고서는 접수일(미국 동부) + 5일`() {
        // NVDA NT 10-Q: 2026-12-04 16:45 ET 접수 → 12/9
        val nt = SecFiling("NVDA", "NT 10-Q", "분기 보고서 제출 지연", emptyList(), Instant.parse("2026-12-04T21:45:13Z"), "u", "a")
        assertThat(SecFilings.lateFilingDeadline(nt)).isEqualTo(LocalDate.of(2026, 12, 9))
        assertThat(SecFilings.lateFilingDeadline(nt.copy(form = "8-K"))).isNull()
    }
}
