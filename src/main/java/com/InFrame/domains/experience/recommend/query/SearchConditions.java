package com.InFrame.domains.experience.recommend.query;

import java.util.ArrayList;
import java.util.List;

/**
 * 질문에서 뽑은 가격, 시간, 인원 조건. 값이 null 이면 그 조건은 없다.
 *
 * @param minPrice    1인 가격 하한(원, 포함)
 * @param maxPrice    1인 가격 상한(원, 포함)
 * @param minDuration 소요 시간 하한(시간, 포함)
 * @param maxDuration 소요 시간 상한(시간, 포함)
 * @param minCapacity 한 번에 예약할 인원. 체험의 최대 인원이 이 값 이상이어야 한다
 */
public record SearchConditions(Integer minPrice, Integer maxPrice,
                               Integer minDuration, Integer maxDuration,
                               Integer minCapacity) {

    public static final SearchConditions NONE = new SearchConditions(null, null, null, null, null);

    public boolean isEmpty() {
        return minPrice == null && maxPrice == null && minDuration == null && maxDuration == null && minCapacity == null;
    }

    public String describe() {
        List<String> parts = new ArrayList<>();
        if (minPrice != null || maxPrice != null) parts.add("가격 " + range(minPrice, maxPrice));
        if (minDuration != null || maxDuration != null) parts.add("시간 " + range(minDuration, maxDuration));
        if (minCapacity != null) parts.add("인원 " + minCapacity + " 이상");
        return parts.isEmpty() ? "조건 없음" : String.join(", ", parts);
    }

    private static String range(Integer min, Integer max) {
        return (min == null ? "" : min) + "~" + (max == null ? "" : max);
    }
}
