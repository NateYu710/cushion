package com.safedesk.moderation.entity;

/**
 * 폭언이 나온 상담 단계. abuse_log.chat_stage 의 CHECK 제약과 값이 같아야 한다.
 * 경고 횟수와 이용정지는 AGENT_CHAT 만 센다. (docs/ai-design.md 3장)
 */
public enum ChatStage {
    AI_CHAT,
    AGENT_CHAT
}
