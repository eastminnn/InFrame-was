package com.InFrame.domains.experience.recommend.index;

import com.InFrame.domains.experience.entity.Experience;
import com.InFrame.domains.experience.entity.enums.DetailField;
import com.InFrame.domains.experience.entity.enums.ProfessionalField;
import com.InFrame.domains.experience.recommend.index.ExperienceKeywordIndex.Hit;
import com.InFrame.domains.experience.recommend.query.SearchConditions;
import com.InFrame.domains.experience.repository.ExperienceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ExperienceKeywordIndexTest {

    private ExperienceKeywordIndex index;

    @BeforeEach
    void setUp() throws Exception {
        index = new ExperienceKeywordIndex(mock(ExperienceRepository.class));
        index.rebuild(List.of(
                experience(1L, "물레로 빚는 나만의 찻사발", "전동 물레 위에서 흙을 올려 찻사발을 완성합니다", 55000),
                experience(2L, "손바느질 가죽 카드지갑", "가죽을 재단하고 손바느질로 카드지갑을 만듭니다", 45000),
                experience(3L, "가족이 함께 만드는 흙 접시", "물레 없이 손으로 흙을 눌러 접시를 만듭니다", 25000)));
    }

    @AfterEach
    void tearDown() throws Exception {
        index.close();
    }

    @Test
    @DisplayName("조사가 붙어도 같은 단어로 찾는다: '물레를' → '물레로', '물레'")
    void particle() {
        List<Hit> hits = index.search("물레를 돌려 보고 싶어요", SearchConditions.NONE, 5);

        assertThat(hits).extracting(Hit::experienceId).containsExactly(1L, 3L);
    }

    @Test
    @DisplayName("가격 조건은 필터로 거른다")
    void filter() {
        SearchConditions maxPrice30000 = new SearchConditions(null, 30000, null, null, null);

        assertThat(index.search("물레", maxPrice30000, 5)).extracting(Hit::experienceId).containsExactly(3L);
    }

    @Test
    @DisplayName("겹치는 단어가 없거나 분석 후 남는 단어가 없으면 빈 결과")
    void noMatch() {
        assertThat(index.search("스쿠버다이빙", SearchConditions.NONE, 5)).isEmpty();
        assertThat(index.search("을 를", SearchConditions.NONE, 5)).isEmpty();
    }

    @Test
    @DisplayName("같은 체험을 다시 색인하면 갱신된다")
    void update() {
        index.index(experience(2L, "가죽 키링", "가죽 키링 만들기", 20000));

        assertThat(index.search("카드지갑", SearchConditions.NONE, 5)).isEmpty();
        assertThat(index.search("키링", SearchConditions.NONE, 5)).extracting(Hit::experienceId).containsExactly(2L);
    }

    private static Experience experience(Long id, String title, String description, int price) {
        Experience e = Experience.builder().title(title).description(description)
                .professionalField(ProfessionalField.CRAFT_CREATION).detailField(DetailField.CERAMIC_CRAFT)
                .price(price).durationInHours(2).maxCapacityPerSlot(6).build();
        ReflectionTestUtils.setField(e, "id", id);
        return e;
    }
}
