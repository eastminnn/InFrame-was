package com.InFrame.domains.experience.recommend.retrieval;

import com.InFrame.domains.experience.recommend.query.SearchConditions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.filter.FilterExpressionTextParser;

import static org.assertj.core.api.Assertions.assertThat;

class VectorExperienceRetrieverTest {

    private final FilterExpressionTextParser text = new FilterExpressionTextParser();

    @Test
    @DisplayName("조건이 없으면 체험 문서만 거른다")
    void noCondition() {
        assertThat(VectorExperienceRetriever.filter(SearchConditions.NONE))
                .isEqualTo(text.parse("type == 'experience'"));
    }

    @Test
    @DisplayName("가격, 시간, 인원 조건을 AND 로 붙인다")
    void allConditions() {
        SearchConditions conditions = new SearchConditions(30000, 39999, 2, 3, 6);

        assertThat(VectorExperienceRetriever.filter(conditions)).isEqualTo(text.parse(
                "type == 'experience' && price >= 30000 && price <= 39999"
                        + " && durationInHours >= 2 && durationInHours <= 3 && maxCapacityPerSlot >= 6"));
    }
}
