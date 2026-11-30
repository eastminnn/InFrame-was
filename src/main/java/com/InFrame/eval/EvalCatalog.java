package com.InFrame.eval;

import com.InFrame.domains.experience.entity.Experience;
import com.InFrame.domains.experience.entity.enums.DetailField;
import com.InFrame.domains.experience.entity.enums.ProfessionalField;
import com.InFrame.domains.host.entity.Host;
import com.InFrame.domains.host.entity.enums.Category;
import com.InFrame.domains.user.entity.User;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// RAG 평가용 합성 체험 데이터 (src/main/resources/eval/catalog.json)
public record EvalCatalog(List<HostSeed> hosts) {

    public record HostSeed(
            String key, Category category, String businessName,
            String description, String detailedDescription,
            String addressBase, double latitude, double longitude,
            List<ExperienceSeed> experiences
    ) {
        // 평가 데이터 호스트의 사업자 번호. 10자리 = 99000000 + 호스트 번호 2자리 (h01 → 9900000001)
        public String businessNumber() {
            return "99000000" + key.substring(1);
        }

        public String email() {
            return "eval-" + key + "@inframe.local";
        }

        public Host toEntity(User user) {
            return Host.builder()
                    .businessNumber(businessNumber())
                    .category(category)
                    .businessName(businessName)
                    .businessPhoneNumber("053-000-0000")
                    .businessEmail(email())
                    .kakaoAddress("http://pf.kakao.com/eval")
                    .description(description)
                    .detailedDescription(detailedDescription)
                    .latitude(latitude)
                    .longitude(longitude)
                    .addressBase(addressBase)
                    .contactStartTime(LocalTime.of(9, 0))
                    .contactEndTime(LocalTime.of(18, 0))
                    .cancellationPolicy("체험 3일 전까지 전액 환불")
                    .user(user)
                    .build();
        }
    }

    public record ExperienceSeed(
            String key, ProfessionalField professionalField, DetailField detailField,
            String title, String description, String certifications, String caution,
            int price, int durationInHours, int maxCapacityPerSlot,
            Set<DayOfWeek> days, Set<LocalTime> times
    ) {
        public Experience toEntity(Host host) {
            return Experience.builder()
                    .professionalField(professionalField)
                    .detailField(detailField)
                    .title(title)
                    .description(description)
                    .certifications(certifications)
                    .caution(caution)
                    .price(price)
                    .durationInHours(durationInHours)
                    .maxCapacityPerSlot(maxCapacityPerSlot)
                    .availableDaysOfWeek(new HashSet<>(days))
                    .availableTimes(new HashSet<>(times))
                    .host(host)
                    .build();
        }
    }
}
