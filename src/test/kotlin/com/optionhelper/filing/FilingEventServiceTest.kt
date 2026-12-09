package com.optionhelper.filing

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.ActiveProfiles
import java.time.LocalDate

@SpringBootTest
@ActiveProfiles("test")
class FilingEventServiceTest {
    @Autowired
    lateinit var service: FilingEventService

    @Test
    fun `제출 지연 신고는 Claude 없이 연장 기한을 저장하고, 두 번 읽지 않는다`() {
        service.scanAll()
        service.scanAll()

        val events = service.upcoming(LocalDate.of(2000, 1, 1))
        assertThat(events.filter { it.symbol == "MU" }.map { it.title }).containsExactly("분기 보고서 연장 제출 기한")
    }
}
