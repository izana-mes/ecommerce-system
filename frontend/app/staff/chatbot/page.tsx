"use client";

import { FormEvent, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import AgentConsole from "@/components/ai/AgentConsole";
import "./staff-chatbot.css";

type Message = { id: string; role: "user" | "assistant"; content: string };
type Conversation = { id: string };

const ADMIN_PRESETS = [
  "Audit platform operational metrics and pending moderation",
  "Inspect inventory health and low stock alerts",
  "Review incoming seller and supplier queues",
];

export default function StaffChatbotPage() {
  const router = useRouter();
  const [mode, setMode] = useState<"agent" | "chat">("agent");
  const [ready, setReady] = useState(false);
  const [allowed, setAllowed] = useState(false);
  const [input, setInput] = useState("");
  const [sending, setSending] = useState(false);
  const [error, setError] = useState("");
  const [id, setId] = useState<string>();
  const [messages, setMessages] = useState<Message[]>([]);
  const [items, setItems] = useState<Conversation[]>([]);

  const load = async () => {
    const r = await fetch("/api/ai/conversations", { cache: "no-store" });
    if (r.ok) setItems(await r.json());
  };

  useEffect(() => {
    fetch("/api/auth/me", { credentials: "include", cache: "no-store" })
      .then(async (r) => {
        const d = await r.json().catch(() => ({}));
        const roles = [d?.data?.role, ...(d?.data?.roles || [])].map((x: unknown) => String(x).toUpperCase());
        setAllowed(roles.some((x: string) => x === "ADMIN" || x === "ROLE_ADMIN"));
        setReady(true);
        if (!r.ok) router.replace("/login");
      })
      .catch(() => setReady(true));
    void load();
  }, [router]);

  const open = async (conversationId: string) => {
    const r = await fetch(`/api/ai/conversations/${conversationId}`);
    if (r.ok) {
      const c = await r.json();
      setId(c.id);
      setMessages(c.messages.map((m: Message) => ({ id: m.id, role: m.role, content: m.content })));
    }
  };

  const send = async (e: FormEvent) => {
    e.preventDefault();
    const message = input.trim();
    if (!message || sending) return;
    setSending(true);
    setError("");
    setMessages((v) => [...v, { id: `u-${Date.now()}`, role: "user", content: message }]);
    setInput("");
    try {
      const r = await fetch("/api/ai/ask", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ message, conversationId: id }),
      });
      const d = await r.json().catch(() => ({}));
      if (!r.ok) {
        setError(d.error || "Request failed.");
        return;
      }
      setMessages((v) => [...v, { id: `a-${Date.now()}`, role: "assistant", content: d.message }]);
      const all = await fetch("/api/ai/conversations").then((x) => (x.ok ? x.json() : []));
      setItems(all);
      if (!id && all[0]) setId(all[0].id);
    } catch {
      setError("Network error. Please retry.");
    } finally {
      setSending(false);
    }
  };

  if (!ready) {
    return (
      <section className="staffChatbotPage">
        <div className="staffChatbotContainer">
          <p>Checking access…</p>
        </div>
      </section>
    );
  }

  if (!allowed) {
    return (
      <section className="staffChatbotPage">
        <div className="staffChatbotContainer">
          <h1>Admin AI Assistant</h1>
          <p>Administrator access is required.</p>
        </div>
      </section>
    );
  }

  return (
    <section className="staffChatbotPage" style={{ padding: "1.5rem" }}>
      <div style={{ maxWidth: 960, margin: "0 auto 1rem auto", display: "flex", gap: "0.5rem" }}>
        <button
          onClick={() => setMode("agent")}
          style={{
            padding: "0.5rem 1rem",
            borderRadius: "0.5rem",
            fontWeight: 600,
            fontSize: "0.875rem",
            border: "1px solid #cbd5e1",
            background: mode === "agent" ? "#0f172a" : "#ffffff",
            color: mode === "agent" ? "#ffffff" : "#475569",
            cursor: "pointer",
          }}
        >
          Autonomous Admin Agent
        </button>
        <button
          onClick={() => setMode("chat")}
          style={{
            padding: "0.5rem 1rem",
            borderRadius: "0.5rem",
            fontWeight: 600,
            fontSize: "0.875rem",
            border: "1px solid #cbd5e1",
            background: mode === "chat" ? "#0f172a" : "#ffffff",
            color: mode === "chat" ? "#ffffff" : "#475569",
            cursor: "pointer",
          }}
        >
          Chat Assistant
        </button>
      </div>

      {mode === "agent" ? (
        <AgentConsole role="ADMIN" presetGoals={ADMIN_PRESETS} />
      ) : (
        <div className="staffChatbotContainer">
          <header className="staffChatbotHeader">
            <h1>Admin AI Assistant</h1>
            <p>Ask for live operational information using natural language.</p>
          </header>
          <div className="staffChatbotQuickPrompts">
            <button
              onClick={() => {
                setId(undefined);
                setMessages([]);
              }}
            >
              New conversation
            </button>
            {items.map((x) => (
              <button key={x.id} onClick={() => void open(x.id)}>
                Conversation
              </button>
            ))}
          </div>
          <div className="staffChatbotMessages">
            {messages.length === 0 && <p className="staffChatbotLoading">Start an operational conversation.</p>}
            {messages.map((m) => (
              <article key={m.id} className={`staffMessageBubble ${m.role === "assistant" ? "assistant" : "user"}`}>
                <p>{m.content}</p>
              </article>
            ))}
            {sending && <p className="staffChatbotLoading">Analyzing…</p>}
            {error && (
              <p role="alert" className="staffChatbotLoading">
                {error}
              </p>
            )}
          </div>
          <form className="staffChatbotComposer" onSubmit={send}>
            <textarea
              value={input}
              onChange={(e) => setInput(e.target.value)}
              maxLength={2000}
              placeholder="Write a message…"
              rows={3}
            />
            <button disabled={!input.trim() || sending}>{sending ? "Working…" : "Send"}</button>
          </form>
        </div>
      )}
    </section>
  );
}
