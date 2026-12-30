package com.safedesk.moderation.entity;

/**
 * 폭언 판정 결과. message.abuse_status 의 CHECK 제약과 값이 같아야 한다.
 * PENDING(판정 중)은 아직 저장하는 코드가 없다. AI 폭언 판정을 붙일 때 쓴다.
 */
public enum AbuseStatus {
    PENDING,
    NORMAL,
    ABUSIVE
}
