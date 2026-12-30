package com.safedesk.moderation.entity;

/**
 * 폭언 종류. abuse_log_type.abuse_type 의 CHECK 제약과 값이 같아야 한다.
 * 기준은 wiki/abuse/criteria.md 에 있다.
 */
public enum AbuseType {
    PROFANITY,          // 욕설
    INSULT,             // 인격 모독
    THREAT,             // 협박
    SEXUAL_HARASSMENT,  // 성희롱
    DISCRIMINATION,     // 차별
    PRIVACY             // 사생활 침해
}
