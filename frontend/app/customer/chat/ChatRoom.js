"use client";

import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import Icon from "../../_components/Icon";
import { useApiGet } from "../../_lib/useApiGet";
import { cancelChat, chatPath, getMessages, requestHandoff, sendBotMessage, sendFaqMessage } from "../_lib/chatApi";
import EndChatDialog from "./EndChatDialog";
import FaqButtons from "./FaqButtons";
import Typewriter from "./Typewriter";

const MAX_LENGTH = 500;

const GREETING =
  "안녕하세요, 쿠션모바일 AI 상담입니다. 궁금한 내용을 입력하시거나 아래 버튼에서 자주 묻는 질문을 선택해 주세요.";

function AiAvatar() {
  return <div className="avatar">AI</div>;
}

let nextKey = 0;
const newKey = () => `m${nextKey++}`;

// SCR-005 AI 상담 (CUS-02 메시지 전송, CUS-03 상담원 연결, CUS-04 상담 종료, CUS-06·07 FAQ 버튼)
// Cache Components 는 이 화면을 숨겨 두었다가 다시 쓴다. 상담 번호가 바뀌면 이전 상담의 대화가
// 남지 않도록 chatId 를 key 로 줘서 새로 그린다.
export default function ChatRoom() {
  const chatId = useSearchParams().get("chatId");
  return <ChatRoomContent key={chatId ?? "none"} chatId={chatId} />;
}

function ChatRoomContent({ chatId }) {
  const router = useRouter();

  // { key, role: "me" | "bot" | "note", content, typing, handoff }
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState("");
  const [waitingReply, setWaitingReply] = useState(false);
  // 새로고침해도 이어서 보이도록, 저장된 대화를 불러온 뒤에 질문을 받는다
  const [historyLoaded, setHistoryLoaded] = useState(false);
  const faqList = useApiGet("/api/faqs");
  const [connecting, setConnecting] = useState(false);
  // 「상담 종료」를 누르면 해결됐는지 묻는 창
  const [askingEnd, setAskingEnd] = useState(false);
  const [ending, setEnding] = useState(false);
  const [error, setError] = useState(null);
  const endRef = useRef(null);
  const busy = waitingReply || !historyLoaded;

  // 화면이 숨겨질 때 「연결 요청 중」 잠금을 풀고 묻는 창을 닫는다. 돌아왔을 때 버튼이 눌리지 않는 일을 막는다.
  useLayoutEffect(() => {
    return () => {
      setConnecting(false);
      setEnding(false);
      setAskingEnd(false);
    };
  }, []);

  const closeEndDialog = useCallback(() => {
    setAskingEnd(false);
    setError(null);
  }, []);

  const scrollToEnd = useCallback(() => {
    endRef.current?.scrollIntoView({ block: "end" });
  }, []);

  // 상담 번호 없이 들어오면 상담 시작부터 하도록 고객 메인으로 보낸다
  useEffect(() => {
    if (!chatId) router.replace("/customer");
  }, [chatId, router]);

  // 숨겨졌다가 다시 보일 때는 화면에 있는 대화를 그대로 쓴다 (historyLoaded)
  useEffect(() => {
    if (!chatId || historyLoaded) return;
    let cancelled = false;
    getMessages(chatId)
      .then(({ status, body }) => {
        if (cancelled) return;
        if (status === 401) {
          router.replace("/login");
          return;
        }
        if (body?.errorCode === "CHAT_NOT_FOUND" || body?.errorCode === "CHAT_ACCESS_DENIED") {
          router.replace("/customer");
          return;
        }
        if (body?.success) {
          setMessages(
            body.data.map((m) => ({
              key: `s${m.messageId}`,
              role: m.senderType === "CUSTOMER" ? "me" : "bot",
              content: m.content,
            })),
          );
        } else {
          setError("이전 대화를 불러오지 못했습니다. 상담은 계속할 수 있습니다.");
        }
        setHistoryLoaded(true);
      })
      .catch(() => {
        if (cancelled) return;
        setError("이전 대화를 불러오지 못했습니다. 상담은 계속할 수 있습니다.");
        setHistoryLoaded(true);
      });
    return () => {
      cancelled = true;
    };
  }, [chatId, historyLoaded, router]);

  useEffect(scrollToEnd, [messages, waitingReply, faqList.status, scrollToEnd]);

  const addMessage = (message) => setMessages((prev) => [...prev, { key: newKey(), ...message }]);

  const finishTyping = useCallback((key) => {
    setMessages((prev) => prev.map((m) => (m.key === key ? { ...m, typing: false } : m)));
  }, []);

  // 고객이 직접 입력한 질문 (CUS-02)
  function send(text) {
    const content = text.trim();
    if (!content || busy) return;
    if (content.length > MAX_LENGTH) {
      setError(`메시지는 ${MAX_LENGTH}자까지 보낼 수 있습니다.`);
      return;
    }

    setInput("");
    ask(content, () => sendBotMessage(chatId, content), () => setInput(content));
  }

  // 버튼으로 고른 FAQ (CUS-07). 질문과 답은 서버가 DB 에서 읽으므로 faqId 만 보낸다
  function selectFaq(faq) {
    if (busy) return;
    ask(faq.question, () => sendFaqMessage(chatId, faq.faqId));
  }

  // 질문을 보내고 답을 화면에 붙인다. onRejected: 서버가 질문을 저장하지 않고 거절했을 때
  async function ask(content, request, onRejected) {
    setError(null);
    // 서버 응답을 기다리지 않고 고객 말풍선을 먼저 띄운다. 실패하면 이 key 로 거둔다
    const myKey = newKey();
    setMessages((prev) => [...prev, { key: myKey, role: "me", content }]);
    setWaitingReply(true);

    try {
      const { status, body } = await request();
      const code = body?.errorCode;

      if (status === 200 && body?.success) {
        addMessage({
          role: "bot",
          content: body.data.botMessage.content,
          typing: true,
          handoff: body.data.handoffSuggested,
        });
      } else if (code === "CHAT_NOT_IN_BOT" || code === "CHAT_CLOSED") {
        // AI 응답을 기다리는 중에 상담원 연결·종료가 된 경우. 고객 메시지는 서버에 이미 저장돼 있어서
        // 말풍선은 지우지 않는다 (#71 리뷰). 상태에 맞는 화면으로 보낸다.
        // TODO(#82): CHAT_NOT_IN_BOT 은 QUEUED·IN_PROGRESS 둘 다라 일단 대기 화면으로 보낸다.
        //  대기 화면이 들어올 때 GET /api/chats/{chatId} 로 상태를 확인하면 IN_PROGRESS 는 채팅으로 넘어간다.
        addMessage({ role: "note", content: body.message });
        router.replace(code === "CHAT_CLOSED" ? chatPath("CLOSED", chatId) : chatPath("QUEUED", chatId));
      } else if (code === "INVALID_INPUT" || code === "FAQ_NOT_FOUND") {
        // 서버가 저장하지 않았으므로 말풍선을 거둔다. 직접 입력한 글은 입력창에 돌려준다
        setMessages((prev) => prev.filter((m) => m.key !== myKey));
        onRejected?.();
        setError(body.message);
      } else if (status === 401) {
        router.replace("/login");
      } else if (code === "CHAT_NOT_FOUND" || code === "CHAT_ACCESS_DENIED") {
        router.replace("/customer");
      } else {
        addMessage({ role: "note", content: body?.message ?? "답변을 받지 못했습니다. 다시 보내 주세요." });
      }
    } catch {
      // 15초 타임아웃이나 연결 실패. 서버에는 고객 메시지가 저장됐을 수 있어서 말풍선은 남긴다
      addMessage({ role: "note", content: "응답이 늦어지고 있습니다. 잠시 후 다시 보내 주세요." });
    }
    setWaitingReply(false);
  }

  async function connectAgent() {
    if (connecting || ending) return;
    setConnecting(true);
    setError(null);
    try {
      const { status, body } = await requestHandoff(chatId);
      const code = body?.errorCode;
      if (status === 200 && body?.success) {
        router.push(chatPath(body.data.status, chatId));
        return;
      }
      if (code === "CHAT_ALREADY_ACTIVE") {
        router.push(chatPath("IN_PROGRESS", chatId));
        return;
      }
      if (code === "CHAT_CLOSED") {
        router.push(chatPath("CLOSED", chatId));
        return;
      }
      if (status === 401) {
        router.replace("/login");
        return;
      }
      setError(body?.message ?? "상담원을 연결하지 못했습니다. 다시 시도해주세요.");
    } catch {
      setError("서버에 연결할 수 없습니다. 잠시 후 다시 시도해주세요.");
    }
    setConnecting(false);
  }

  // 해결됐는지 대답하고 상담을 끝낸다 (CUS-04)
  async function endChat(resolved) {
    if (connecting || ending) return;
    setEnding(true);
    setError(null);
    try {
      const { status, body } = await cancelChat(chatId, resolved);
      const code = body?.errorCode;
      // 이미 종료된 상담도 200 이 온다
      if (status === 200 && body?.success) {
        router.replace(chatPath(body.data.status, chatId));
        return;
      }
      // 다른 탭에서 상담원 연결이 먼저 된 경우: 끝내지 않고 지금 상태에 맞는 화면으로
      if (code === "CHAT_NOT_IN_BOT" || code === "CHAT_ALREADY_ACTIVE") {
        router.replace(chatPath(code === "CHAT_NOT_IN_BOT" ? "QUEUED" : "IN_PROGRESS", chatId));
        return;
      }
      if (status === 401) {
        router.replace("/login");
        return;
      }
      if (code === "CHAT_NOT_FOUND" || code === "CHAT_ACCESS_DENIED") {
        router.replace("/customer");
        return;
      }
      setError(body?.message ?? "상담을 종료하지 못했습니다. 다시 시도해주세요.");
    } catch {
      setError("서버에 연결할 수 없습니다. 잠시 후 다시 시도해주세요.");
    }
    setEnding(false);
  }

  function handleSubmit(e) {
    e.preventDefault();
    send(input);
  }

  if (!chatId) return null;

  return (
    <div className="chat-page">
      <div className="chat-shell">
        <div className="chat-top">
          <div style={{ display: "flex", alignItems: "center", gap: 10 }}>
            <Link href="/customer" aria-label="뒤로" className="icon-link">
              <Icon name="back" />
            </Link>
            <div className="stack">
              <span className="bold" style={{ fontSize: 16 }}>AI 상담</span>
              <span className="muted" style={{ fontSize: 12 }}>
                FAQ 기반 자동 응답
              </span>
            </div>
          </div>
          <div style={{ display: "flex", gap: 8 }}>
            <button type="button" className="btn btn-outline-primary btn-sm" onClick={connectAgent} disabled={connecting}>
              <Icon name="user" size={16} />
              <span>{connecting ? "연결 요청 중..." : "상담원 연결"}</span>
            </button>
            <button
              type="button"
              className="btn btn-sm"
              onClick={() => {
                setError(null);
                setAskingEnd(true);
              }}
              disabled={connecting}
            >
              상담 종료
            </button>
          </div>
        </div>

        <div className="chat-body" aria-live="polite">
          <div className="center-note">상담이 시작되었습니다</div>

          <div className="msg-row">
            <AiAvatar />
            <div className="bubble">{GREETING}</div>
          </div>

          {messages.map((m) => {
            if (m.role === "me") {
              return <div key={m.key} className="bubble-me">{m.content}</div>;
            }
            if (m.role === "note") {
              return <div key={m.key} className="center-note">{m.content}</div>;
            }
            return (
              <div key={m.key} className="msg-row">
                <AiAvatar />
                <div className="bubble stack gap-12" style={m.handoff ? { padding: 14 } : undefined}>
                  <span style={{ whiteSpace: "pre-wrap" }}>
                    {m.typing ? (
                      <Typewriter text={m.content} onTick={scrollToEnd} onDone={() => finishTyping(m.key)} />
                    ) : (
                      m.content
                    )}
                  </span>
                  {/* 자동 이관 안내: 서버가 상담원 연결을 제안하면 답변이 다 나온 뒤 버튼을 보여준다 */}
                  {m.handoff && !m.typing && (
                    <button
                      type="button"
                      className="btn btn-primary btn-sm"
                      style={{ alignSelf: "flex-start" }}
                      onClick={connectAgent}
                      disabled={connecting}
                    >
                      상담원 연결하기
                    </button>
                  )}
                </div>
              </div>
            );
          })}

          {waitingReply && (
            <div className="msg-row">
              <AiAvatar />
              <div className="bubble muted">
                답변을 준비하고 있어요
                <span className="cursor" />
              </div>
            </div>
          )}

          {/* 대화 맨 끝에 둔다. 처음에는 인사말 바로 아래, 답을 본 뒤에는 답 아래에 보여 다시 고를 수 있다 */}
          {faqList.status === "ready" && <FaqButtons faqs={faqList.data} disabled={busy} onSelect={selectFaq} />}
          {faqList.status === "error" && (
            <div className="center-note">자주 묻는 질문을 불러오지 못했습니다. 궁금한 내용을 직접 입력해 주세요.</div>
          )}
          <div ref={endRef} />
        </div>

        <div className="chat-foot">
          {error && !askingEnd && (
            <p role="alert" className="small" style={{ color: "var(--danger)", marginBottom: 8 }}>
              {error}
            </p>
          )}
          <form className="chat-input" onSubmit={handleSubmit}>
            <label htmlFor="ai-input" className="sr-only">메시지 입력</label>
            <input
              id="ai-input"
              className="input"
              type="text"
              placeholder="메시지를 입력하세요"
              style={{ borderRadius: 10 }}
              value={input}
              onChange={(e) => setInput(e.target.value)}
              maxLength={MAX_LENGTH}
              disabled={busy}
              autoComplete="off"
            />
            <button type="submit" className="send" aria-label="전송" disabled={busy || !input.trim()}>
              <Icon name="send" />
            </button>
          </form>
        </div>
      </div>

      {askingEnd && (
        <EndChatDialog
          busy={ending || connecting}
          error={error}
          onAnswer={endChat}
          onConnectAgent={connectAgent}
          onClose={closeEndDialog}
        />
      )}
    </div>
  );
}
