package com.InFrame.domains.experience.recommend.query;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class RuleQueryParserTest {

    private final RuleQueryParser parser = new RuleQueryParser();

    @ParameterizedTest(name = "{0}")
    @DisplayName("조건 표현을 조건으로 바꾸고 검색어에서 뺀다")
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            2만원 이하로 할 수 있는 체험          | -     | 20000 | - | - | -  | 할 수 있는 체험
            3만원대 향초 만들기                   | 30000 | 39999 | - | - | -  | 향초 만들기
            5만원 미만 공방                       | -     | 49999 | - | - | -  | 공방
            8천원 이상 체험                       | 8000  | -     | - | - | -  | 체험
            1시간 안에 끝나는 짧은 클래스         | -     | -     | - | 1 | -  | 끝나는 짧은 클래스
            2시간 정도만 하는 요리 수업           | -     | -     | 2 | 2 | -  | 하는 요리 수업
            반나절 이상 야외 활동                 | -     | -     | 4 | - | -  | 야외 활동
            10명 이상 단체로 예약 가능한 곳       | -     | -     | - | - | 10 | 단체로 예약 가능한 곳
            커플 둘이서 5만원 안쪽으로 공방 체험  | -     | 50000 | - | - | 2  | 커플 공방 체험
            """)
    void parse(String query, Integer minPrice, Integer maxPrice, Integer minDuration, Integer maxDuration,
               Integer minCapacity, String searchText) {
        ParsedQuery parsed = parser.parse(query);

        assertThat(parsed.conditions())
                .isEqualTo(new SearchConditions(minPrice, maxPrice, minDuration, maxDuration, minCapacity));
        assertThat(parsed.searchText()).isEqualTo(searchText);
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("조건 표현이 없으면 질문 그대로, 조건 없이")
    @CsvSource({"물레 돌려서 그릇 만들어보고 싶어요", "점심시간에 할 만한 체험"})
    void noCondition(String query) {
        assertThat(parser.parse(query)).isEqualTo(ParsedQuery.plain(query));
    }
}
