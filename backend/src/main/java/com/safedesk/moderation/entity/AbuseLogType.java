package com.safedesk.moderation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.io.Serializable;

/**
 * 폭언 기록 하나에 해당하는 폭언 종류. 종류마다 한 줄이다.
 *
 * abuse_log_type 테이블 (schema.sql 참고)
 *   abuse_log_id  bigint      (FK → abuse_log)  PK
 *   abuse_type    varchar(30)                   PK
 *
 * 폭언 횟수는 abuse_log 의 줄 수로 센다. 이 테이블과 조인해서 세면 종류 수만큼 부풀려진다.
 * 아직 저장하는 코드는 없다. AI 폭언 판정을 붙일 때 쓴다. (docs/ai-design.md 7장)
 */
@Entity
@Table(name = "abuse_log_type")
public class AbuseLogType {

    @EmbeddedId
    private Id id;

    protected AbuseLogType() {}

    public AbuseLogType(Long abuseLogId, AbuseType abuseType) {
        this.id = new Id(abuseLogId, abuseType);
    }

    public Long getAbuseLogId() {
        return id.abuseLogId();
    }

    public AbuseType getAbuseType() {
        return id.abuseType();
    }

    @Embeddable
    public record Id(
            @Column(name = "abuse_log_id", nullable = false) Long abuseLogId,
            @Enumerated(EnumType.STRING) @Column(name = "abuse_type", nullable = false, length = 30) AbuseType abuseType
    ) implements Serializable {}
}
