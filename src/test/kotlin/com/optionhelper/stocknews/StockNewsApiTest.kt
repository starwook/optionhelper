package com.optionhelper.stocknews

import com.fasterxml.jackson.databind.ObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StockNewsApiTest {
    @Autowired
    lateinit var mockMvc: MockMvc

    @Autowired
    lateinit var objectMapper: ObjectMapper

    @Test
    fun `최근 공시가 있는 종목이 공시와 뉴스 링크를 같이 준다`() {
        val body = mockMvc.get("/api/stock-news").andExpect { status { isOk() } }.andReturn().response.getContentAsString(Charsets.UTF_8)
        val d = objectMapper.readTree(body)

        val mu = d["rows"].first { it["symbol"].asText() == "MU" }
        assertThat(mu["filings"][0]["form"].asText()).isEqualTo("NT 10-Q")
        assertThat(mu["newsUrl"].asText()).isEqualTo("https://finviz.com/quote.ashx?t=MU")
        assertThat(d["surgeRatio"].asDouble()).isEqualTo(2.0)
        // 급변도 공시도 없는 종목은 빠진다
        assertThat(d["rows"].map { it["symbol"].asText() }).allMatch { sym ->
            val row = d["rows"].first { it["symbol"].asText() == sym }
            row["surge"].asBoolean() || row["filings"].size() > 0
        }
    }
}
