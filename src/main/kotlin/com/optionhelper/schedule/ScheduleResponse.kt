package com.optionhelper.schedule

import com.optionhelper.macro.MacroActualView
import com.optionhelper.seasonality.MonthStats
import java.time.LocalDate

/** 종목과 상관없는 시장 일정 화면: 경제지표 + 관심 종목 실적발표 달력 + 나스닥 월별 수익률. 날짜·시각은 모두 한국 시간. */
data class ScheduleResponse(
    val today: LocalDate,
    val macro: List<ScheduleMacroView>,
    // 경제지표 일정 파일이 채워진 마지막 날짜
    val macroCoversUntil: LocalDate?,
    // 경제지표 발표 결과 출처와 마지막으로 받은 날짜(한국). 출처 표기 의무(BLS 약관) 때문에 화면에 쓴다
    val macroActualSource: String,
    val macroActualFetchedOn: LocalDate?,
    // 속보를 뽑는 Claude 모델. 속보 기능이 꺼져 있으면 null
    val flashModel: String?,
    // 발표 직전·직후라 화면이 자주(30초) 새로 받아야 하는가
    val fastPoll: Boolean,
    val earnings: List<ScheduleEarningsView>,
    val earningsSource: String,
    // 공시에서 찾은 관심 종목 예정 이벤트(자사주 매입 재개, 보고서 연장 기한 등)
    val companyEvents: List<ScheduleCompanyEventView>,
    val nasdaq: NasdaqSeasonality,
    // S&P500 20일 실현변동성 추이(우리 계산, VIX 아님). 일봉을 못 받으면 빈 목록
    val spxVolatility: List<VolatilityPoint>,
    // 최신값의 높고 낮음(낮음/보통/높음/매우 높음)과 차트에 그을 구간 경계(%)
    val spxVolatilityLevel: String?,
    val volatilityBoundaries: List<Double>,
    val warnings: List<String>,
)

// date는 한국 날짜, timeKst는 "HH:mm". actual은 지난 발표의 결과(공식 값, 없으면 속보).
// status: OFFICIAL(공식) / FLASH(속보, 공식 확인 전) / WAITING(발표 직후 확인 중) / null
data class ScheduleMacroView(
    val type: String,
    val label: String,
    val date: LocalDate,
    val timeKst: String,
    val actual: MacroActualView?,
    val status: String?,
    // 속보의 공식 발표 페이지, 예상치를 실은 기사
    val sourceUrl: String?,
    val expectedSourceUrl: String?,
)

// date는 한국 날짜. timeKst는 장 시작 전 발표면 "이 시각 전", 장 마감 후면 "이 시각 후"의 기준 시각, 시점 미상이면 null
data class ScheduleEarningsView(val symbol: String, val date: LocalDate, val timing: String, val timeKst: String?)

// date는 미국 날짜(공시에 시각이 없다). title은 한국어 한 줄, sourceUrl은 공시 원문
data class ScheduleCompanyEventView(val symbol: String, val date: LocalDate, val title: String, val form: String, val sourceUrl: String)

data class NasdaqSeasonality(val symbol: String, val label: String, val months: List<MonthStats>, val currentMonth: Int)

// hv20은 연율 %(29.0 = 29.0%). 해외 가상자산 거래소의 S&P500 추종 무기한 선물 일봉(미국 거래일만)으로 계산.
// today=true는 오늘 장중 가격을 임시 종가로 넣어 계산한 값(장중 계속 바뀜)
data class VolatilityPoint(val date: LocalDate, val hv20: Double, val today: Boolean = false)
