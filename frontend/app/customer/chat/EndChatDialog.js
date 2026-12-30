"use client";

import { useEffect } from "react";

// 「상담 종료」를 누르면 해결됐는지 묻는 창. 그리기만 한다. 서버에 보내는 일은 ChatRoom 이 한다.
//  - onAnswer(resolved): 「해결됐어요」 true, 「아직이에요」 false. 대답과 함께 상담이 끝난다
//  - onConnectAgent: 끝내지 않고 상담원에게 연결한다
//  - onClose: 창만 닫고 상담으로 돌아간다 (버튼, Esc)
export default function EndChatDialog({ busy, error, onAnswer, onConnectAgent, onClose }) {
  useEffect(() => {
    const onKeyDown = (e) => {
      if (e.key === "Escape" && !busy) onClose();
    };
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, [busy, onClose]);

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="end-chat-title"
      style={{
        position: "fixed", inset: 0, zIndex: 100, padding: 16,
        background: "rgba(0, 0, 0, 0.4)", display: "flex", alignItems: "center", justifyContent: "center",
      }}
    >
      <div className="modal-box">
        <h3 id="end-chat-title" style={{ fontSize: 18 }}>궁금한 점이 해결됐나요?</h3>
        <p className="muted" style={{ fontSize: 14, lineHeight: 1.6 }}>
          「해결됐어요」나 「아직이에요」를 누르면 상담이 종료됩니다.
        </p>
        <div style={{ display: "flex", flexWrap: "wrap", gap: 8 }}>
          <button type="button" className="btn btn-primary" onClick={() => onAnswer(true)} disabled={busy} autoFocus>
            해결됐어요
          </button>
          <button type="button" className="btn" onClick={() => onAnswer(false)} disabled={busy}>
            아직이에요
          </button>
          <button type="button" className="btn btn-outline-primary" onClick={onConnectAgent} disabled={busy}>
            상담원 연결
          </button>
        </div>
        {error && <span role="alert" className="msg-err">{error}</span>}
        <button type="button" className="btn btn-sm" style={{ alignSelf: "flex-end" }} onClick={onClose} disabled={busy}>
          상담으로 돌아가기
        </button>
      </div>
    </div>
  );
}
