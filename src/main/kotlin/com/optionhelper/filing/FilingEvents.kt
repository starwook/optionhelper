package com.optionhelper.filing

import com.fasterxml.jackson.databind.ObjectMapper
import java.time.LocalDate

/** 공시 본문에서 찾은 "앞으로의 날짜"가 든 문장. */
data class DateSnippet(val date: LocalDate, val text: String)

/** Claude가 문장에서 뽑은 예정 이벤트. title은 한국어 한 줄. */
data class ExtractedEvent(val date: LocalDate, val title: String)

/**
 * 공시 본문 → 앞으로 몇 달 안의 날짜가 든 문장 → (Claude) 예정 이벤트. Spring 없이 테스트할 수 있게 순수 함수로 둔다.
 * 예: MU 10-K(2026-10-09 접수, 39만 자)에서 문장 11개 → "자사주 매입 재개(12/9)" 등 사건 3개(docs/기획서.md).
 */
object FilingEvents {
    // 접수일 뒤 이 기간 안의 날짜만 본다(먼 날짜는 부채 만기 같은 장기 일정이라 뺀다)
    const val HORIZON_DAYS = 200L
    private const val MAX_SNIPPETS = 15
    private const val MAX_SNIPPET_CHARS = 400
    private const val MAX_TITLE_CHARS = 60

    private val MONTHS =
        listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
    private val DATE = Regex("(${MONTHS.joinToString("|")}) (\\d{1,2}), (20\\d\\d)")
    private val mapper = ObjectMapper()

    /** HTML 태그·엔티티를 걷어 낸 본문(공백 하나로). */
    fun text(html: String): String =
        html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace(
                "&nbsp;",
                " ",
            ).replace("&#160;", " ").replace("&amp;", "&").replace("&#8217;", "'").replace("&#8220;", "\"").replace("&#8221;", "\"")
            .replace(Regex("&#?\\w+;"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    /** filedOn 뒤 [HORIZON_DAYS]일 안의 날짜가 든 문장. 같은 문장이 여러 번 나오면 하나만(10-K는 같은 내용을 본문·주석에 되풀이한다). */
    fun snippets(
        text: String,
        filedOn: LocalDate,
    ): List<DateSnippet> {
        val seen = mutableSetOf<String>()
        return DATE.findAll(text).mapNotNull { m ->
            val date =
                runCatching { LocalDate.of(m.groupValues[3].toInt(), MONTHS.indexOf(m.groupValues[1]) + 1, m.groupValues[2].toInt()) }
                    .getOrNull() ?: return@mapNotNull null
            if (!date.isAfter(filedOn) || date.isAfter(filedOn.plusDays(HORIZON_DAYS))) return@mapNotNull null
            val sentence = sentenceAround(text, m.range.first, m.range.last)
            val key = sentence.lowercase().replace(Regex("[^a-z0-9]"), "")
            if (!seen.add(key)) null else DateSnippet(date, sentence)
        }.take(MAX_SNIPPETS).toList()
    }

    private fun sentenceAround(
        text: String,
        start: Int,
        end: Int,
    ): String {
        val from = (text.lastIndexOf(". ", start).takeIf { it >= 0 }?.plus(2) ?: 0).coerceAtLeast(start - MAX_SNIPPET_CHARS)
        val to = (text.indexOf(". ", end).takeIf { it >= 0 }?.plus(1) ?: text.length).coerceAtMost(end + MAX_SNIPPET_CHARS)
        return text.substring(from, to).trim()
    }

    fun prompt(
        symbol: String,
        form: String,
        snippets: List<DateSnippet>,
    ): String =
        """
        Below are sentences from $symbol's SEC filing (form $form) that mention upcoming dates.
        List only scheduled events an options trader in $symbol should see on a calendar because they may move the stock price:
        e.g. share repurchases starting or resuming, end of a buyback restriction, earnings release date, investor day,
        shareholder meeting vote on a major item, deadline or expiry of a key agreement/regulation, product launch, split, ex-dividend date.
        Skip routine items: insider 10b5-1 trading plans, dividend payment dates, boilerplate, past dates.
        If nothing qualifies, return an empty list. Use only dates that appear in the sentences.
        Answer with one JSON object only:
        {"events": [{"date": "YYYY-MM-DD", "title": "Korean one-line summary under 40 characters, e.g. '자사주 매입 재개(한도 351억 달러)'"}]}

        Sentences:
        ${snippets.joinToString("\n") { "- [${it.date}] ${it.text}" }}
        """.trimIndent()

    /** Claude 답에서 이벤트를 읽는다. 문장에 없던 날짜나 빈 제목은 버린다. 답 앞뒤 군더더기는 첫 `{`~마지막 `}`만 읽어 넘긴다. */
    fun parse(
        answer: String,
        snippets: List<DateSnippet>,
    ): List<ExtractedEvent> {
        val json = answer.substringAfter("{", "").substringBeforeLast("}", "").let { "{$it}" }
        val root = runCatching { mapper.readTree(json) }.getOrNull() ?: return emptyList()
        val dates = snippets.map { it.date }.toSet()
        return root.path("events").mapNotNull { node ->
            val date = runCatching { LocalDate.parse(node.path("date").asText()) }.getOrNull()
            val title = node.path("title").asText().trim().take(MAX_TITLE_CHARS)
            if (date == null || date !in dates || title.isBlank()) null else ExtractedEvent(date, title)
        }.distinct()
    }
}
