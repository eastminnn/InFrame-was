package com.InFrame.domains.experience.resdto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ExperienceRecommendResponseDtoTest {

    @Test
    @DisplayName("체험 필드는 기존 응답처럼 최상위에 나가고, reason 이 같은 수준에 추가된다")
    void flatJson() throws Exception {
        ExperienceResponseDto experience = new ExperienceResponseDto(10L, 1L, "커플 머그컵", "설명", 38000, 2, 8,
                List.of(), Set.of(), Set.of(), null);

        JsonNode json = new ObjectMapper().registerModule(new JavaTimeModule())
                .valueToTree(new ExperienceRecommendResponseDto(experience, "둘이 각자 머그컵을 만들어요"));

        assertThat(json.has("experience")).isFalse();
        assertThat(json.get("experienceId").asLong()).isEqualTo(10L);
        assertThat(json.get("title").asText()).isEqualTo("커플 머그컵");
        assertThat(json.get("reason").asText()).isEqualTo("둘이 각자 머그컵을 만들어요");
    }
}
