package com.InFrame.domains.experience.recommend.retrieval;

import com.InFrame.domains.experience.recommend.retrieval.ExperienceRetriever.Retrieved;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HybridExperienceRetrieverTest {

    @Test
    @DisplayName("RRF: 두 검색에 모두 나온 체험이 한쪽에만 1위로 나온 체험보다 위")
    void fuse() {
        List<Retrieved> vector = List.of(new Retrieved(1L, 0.9), new Retrieved(2L, 0.8));
        List<Retrieved> keyword = List.of(new Retrieved(3L, 12.0), new Retrieved(2L, 5.0));

        List<Retrieved> fused = HybridExperienceRetriever.fuse(List.of(vector, keyword), 3);

        // 2: 1/62 + 1/62, 1: 1/61, 3: 1/61
        assertThat(fused).extracting(Retrieved::experienceId).containsExactly(2L, 1L, 3L);
        assertThat(fused.get(0).score()).isCloseTo(2.0 / 62, within(1e-9));
    }

    @Test
    @DisplayName("topK 개까지만 돌려준다")
    void limit() {
        List<Retrieved> vector = List.of(new Retrieved(1L, 0.9), new Retrieved(2L, 0.8), new Retrieved(3L, 0.7));

        assertThat(HybridExperienceRetriever.fuse(List.of(vector, List.of()), 2)).hasSize(2);
    }
}
