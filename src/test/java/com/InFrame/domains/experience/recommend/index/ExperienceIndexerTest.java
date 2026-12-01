package com.InFrame.domains.experience.recommend.index;

import com.InFrame.domains.experience.entity.Experience;
import com.InFrame.domains.experience.entity.enums.DetailField;
import com.InFrame.domains.experience.entity.enums.ProfessionalField;
import com.InFrame.domains.host.entity.Host;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ExperienceIndexerTest {

    private final ExperienceIndexer indexer = new ExperienceIndexer(mock(VectorStore.class), mock(ExperienceKeywordIndex.class));

    @Test
    @DisplayName("문서 내용에는 체험 내용만 들어가고, 가격, 시간, 인원은 필터용 메타데이터로 들어간다")
    void contentHasExperienceOnly() {
        Host host = Host.builder().businessName("하양 흙가마 도예공방").description("30년 경력 도예 명인의 공방")
                .addressBase("경북 경산시 하양읍").build();
        ReflectionTestUtils.setField(host, "id", 1L);
        Experience experience = Experience.builder()
                .title("물레로 빚는 나만의 찻사발").description("물레를 돌려 찻사발을 빚습니다")
                .professionalField(ProfessionalField.CRAFT_CREATION).detailField(DetailField.CERAMIC_CRAFT)
                .certifications("경상북도 무형문화재 전수자")
                .price(45000).durationInHours(2).maxCapacityPerSlot(6).host(host).build();
        ReflectionTestUtils.setField(experience, "id", 10L);

        Document document = indexer.toDocument(experience);

        assertThat(document.getText()).isEqualTo(String.join("\n",
                "물레로 빚는 나만의 찻사발",
                "물레를 돌려 찻사발을 빚습니다",
                ProfessionalField.CRAFT_CREATION.getDescription(),
                DetailField.CERAMIC_CRAFT.getDescription(),
                "경상북도 무형문화재 전수자") + "\n");
        assertThat(document.getMetadata())
                .containsEntry("experienceId", 10L)
                .containsEntry("hostId", 1L)
                .containsEntry("type", "experience")
                .containsEntry("formatVersion", ExperienceIndexer.FORMAT_VERSION)
                .containsEntry("price", 45000)
                .containsEntry("durationInHours", 2)
                .containsEntry("maxCapacityPerSlot", 6);
    }
}
