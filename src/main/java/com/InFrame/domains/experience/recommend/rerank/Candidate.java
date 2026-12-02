package com.InFrame.domains.experience.recommend.rerank;

/**
 * 리랭크할 후보
 *
 * @param content 리랭커가 읽을 체험 설명
 * @param score   검색 단계의 점수
 */
public record Candidate(Long experienceId, String content, double score) {
}
