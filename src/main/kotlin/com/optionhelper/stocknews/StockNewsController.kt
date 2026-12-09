package com.optionhelper.stocknews

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class StockNewsController(private val service: StockNewsService) {
    @GetMapping("/api/stock-news")
    fun news(): StockNewsResponse = service.news()
}
