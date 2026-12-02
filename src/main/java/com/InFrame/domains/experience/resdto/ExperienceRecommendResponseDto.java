package com.InFrame.domains.experience.resdto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.swagger.v3.oas.annotations.media.Schema;

// 체험 정보에 추천 이유를 붙인 응답. 체험 필드는 기존 응답과 같은 위치(최상위)에 나간다
@Schema(description = "AI 추천 체험 응답 DTO")
public record ExperienceRecommendResponseDto(
        @JsonUnwrapped
        ExperienceResponseDto experience,

        @Schema(description = "이 체험을 추천한 이유. 생성하지 못하면 null", example = "커플이 각자 머그컵을 만들어 이니셜을 새길 수 있어요")
        String reason
) {
}
