package com.safedesk.chat.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name="message")
public class Message {

    @Id
    @Column(name="message_id")
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long messageId;

    @Column(name="content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name="sender_type", nullable = false, length = 20)
    private String senderType;

    @Column(name="abuse_status", nullable = true, length = 20)
    private String abuseStatus;

    // 아래 세 칸은 아직 채우는 코드가 없다. AI 폭언 판정과 AI 답변을 붙일 때 쓴다. (docs/ai-design.md 7장)
    @Column(name="request_summary", length = 255)
    private String requestSummary;

    @Column(name="faq_id")
    private Long faqId;

    @Column(name="source_doc", length = 100)
    private String sourceDoc;

    @Column(name="created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name="consultation_id", nullable = false)
    private long consultationId;

    @Column(name="sender_id", nullable = true)
    private Long senderId;

    public long getMessageId() {
        return messageId;
    }

    public String getContent() {
        return content;
    }

    public String getSenderType() {
        return senderType;
    }

    public String getAbuseStatus() {
        return abuseStatus;
    }

    public String getRequestSummary() {
        return requestSummary;
    }

    public Long getFaqId() {
        return faqId;
    }

    public String getSourceDoc() {
        return sourceDoc;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public long getConsultationId() {
        return consultationId;
    }

    public Long getSenderId() {
        return senderId;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public void setSenderType(String senderType) {
        this.senderType = senderType;
    }

    public void setAbuseStatus(String abuseStatus) {
        this.abuseStatus = abuseStatus;
    }

    public void setRequestSummary(String requestSummary) {
        this.requestSummary = requestSummary;
    }

    public void setFaqId(Long faqId) {
        this.faqId = faqId;
    }

    public void setSourceDoc(String sourceDoc) {
        this.sourceDoc = sourceDoc;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public void setConsultationId(long consultationId) {
        this.consultationId = consultationId;
    }

    public void setSenderId(Long senderId) {
        this.senderId = senderId;
    }
}
