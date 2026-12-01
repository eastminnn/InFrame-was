package com.InFrame.domains.experience.recommend.query;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 정규식으로 "2만원 이하", "3만원대", "1시간 안에", "반나절 이상", "10명 이상", "둘이서" 같은 표현을 조건으로 바꾼다.
 * 규칙에 없는 표현은 조건으로 보지 않고 검색어에 남긴다.
 */
@Component
@ConditionalOnProperty(name = "app.recommend.query-parser", havingValue = "rule")
public class RuleQueryParser implements QueryParser {

    // 금액: "2만원", "2만", "8천원", "15000원"
    private static final String AMOUNT = "(\\d+)\\s*(?:(만)\\s*원?|(천)\\s*원|원)";
    private static final Pattern PRICE_BAND = Pattern.compile(AMOUNT + "\\s*대");
    private static final Pattern PRICE_MAX = Pattern.compile(AMOUNT + "\\s*(이하|이내|안쪽|안으로|아래|밑|까지|미만)(?:으로|로)?");
    private static final Pattern PRICE_MIN = Pattern.compile(AMOUNT + "\\s*(이상|넘는|넘게|부터)");

    private static final Pattern DURATION_MAX = Pattern.compile("(\\d+)\\s*시간\\s*(이하|이내|안에|안쪽|안으로|미만)");
    private static final Pattern DURATION_MIN = Pattern.compile("(\\d+)\\s*시간\\s*(이상|넘게|넘는)");
    private static final Pattern DURATION_ABOUT = Pattern.compile("(\\d+)\\s*시간\\s*(?:정도|쯤|내외|가량)?(?:만)?");
    private static final Pattern HALF_DAY = Pattern.compile("반나절\\s*(?:이상)?");
    private static final int HALF_DAY_HOURS = 4;

    private static final Pattern PEOPLE = Pattern.compile("(\\d+)\\s*명\\s*(?:이상)?(?:이서|이)?");
    private static final Pattern PEOPLE_WORD = Pattern.compile("(둘|셋|넷|다섯)\\s*이서");
    private static final Map<String, Integer> NUMBER_WORDS = Map.of("둘", 2, "셋", 3, "넷", 4, "다섯", 5);

    @Override
    public ParsedQuery parse(String query) {
        Builder b = new Builder(query);

        b.match(PRICE_BAND, m -> {
            int unit = unit(m);
            int n = Integer.parseInt(m.group(1));
            b.minPrice = n * unit;
            b.maxPrice = (n + 1) * unit - 1;
        });
        b.match(PRICE_MAX, m -> b.maxPrice = amount(m) - (m.group(4).equals("미만") ? 1 : 0));
        b.match(PRICE_MIN, m -> b.minPrice = amount(m));

        b.match(DURATION_MAX, m -> b.maxDuration = Integer.parseInt(m.group(1)) - (m.group(2).equals("미만") ? 1 : 0));
        b.match(DURATION_MIN, m -> b.minDuration = Integer.parseInt(m.group(1)));
        b.match(HALF_DAY, m -> b.minDuration = HALF_DAY_HOURS);
        b.match(DURATION_ABOUT, m -> b.minDuration = b.maxDuration = Integer.parseInt(m.group(1)));

        b.match(PEOPLE, m -> b.minCapacity = Integer.parseInt(m.group(1)));
        b.match(PEOPLE_WORD, m -> b.minCapacity = NUMBER_WORDS.get(m.group(1)));

        return b.build();
    }

    private static int unit(Matcher m) {
        if (m.group(2) != null) return 10_000;
        if (m.group(3) != null) return 1_000;
        return 1;
    }

    private static int amount(Matcher m) {
        return Integer.parseInt(m.group(1)) * unit(m);
    }

    private static final class Builder {
        private final String original;
        private String rest;
        private Integer minPrice, maxPrice, minDuration, maxDuration, minCapacity;

        private Builder(String query) {
            this.original = query;
            this.rest = query;
        }

        // 처음 맞은 표현 하나만 조건으로 바꾸고 검색어에서 지운다
        private void match(Pattern pattern, java.util.function.Consumer<Matcher> apply) {
            Matcher m = pattern.matcher(rest);
            if (m.find()) {
                apply.accept(m);
                rest = rest.substring(0, m.start()) + " " + rest.substring(m.end());
            }
        }

        private ParsedQuery build() {
            SearchConditions conditions = new SearchConditions(minPrice, maxPrice, minDuration, maxDuration, minCapacity);
            String text = rest.replaceAll("\\s+", " ").trim();
            // 조건을 빼고 남은 글이 없으면 질문 전체로 검색
            return new ParsedQuery(text.isEmpty() ? original : text, conditions);
        }
    }
}
