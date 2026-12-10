package com.optionhelper.stocknews

import java.time.Instant

/** 시장 화면 "종목 소식": 최근 공시가 있는 관심 종목만. */
data class StockNewsResponse(
    val rows: List<StockNewsRow>,
    // 관심 종목 전체의 뉴스 페이지 링크(공시가 없어도 바로 가 볼 수 있게)
    val newsLinks: List<NewsLink>,
    val filingSource: String,
    val filingFetchedAt: Instant?,
    // 공시를 보여 주는 기간(일)
    val filingDays: Long,
)

// newsUrl은 종목 뉴스 모음 페이지 링크(Finviz, 헤드라인은 재배포 약관 때문에 가져오지 않는다, docs/데이터소스-조사.md 15절)
data class StockNewsRow(
    val symbol: String,
    val filings: List<FilingView>,
    val newsUrl: String,
)

data class NewsLink(val symbol: String, val url: String)

data class FilingView(val form: String, val formLabel: String, val items: List<String>, val acceptedAt: Instant, val url: String)
