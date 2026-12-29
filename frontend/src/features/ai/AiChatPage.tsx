import { useRef, useEffect } from "react";
import { Send, Loader2, Bot, User, Plus, Trash2, MessageSquare, Sparkles, X } from "lucide-react";
import ReactMarkdown from "react-markdown";
import remarkGfm from "remark-gfm";
import { cn } from "../../lib/cn";
import { useAuth } from "../../store/auth";
import { formatTime, QUICK_QUESTIONS, TOOL_LABELS, useAiChat } from "./useAiChat";

/** 直接访问地址时，未配置模型要给出说明，而不是让用户发了消息才报错 */
export function AiChatPage() {
  const { user } = useAuth();
  if (!user) return null;
  if (!user.aiEnabled) {
    return (
      <div className="rounded-xl border border-divider bg-surface py-16 text-center text-sm text-muted">
        AI 运营助手未启用
      </div>
    );
  }
  return <AiChat />;
}

function AiChat() {
  const {
    sessionId,
    sessions,
    messages,
    input,
    setInput,
    loading,
    currentTool,
    historyLoading,
    sessionsLoading,
    loadSessions,
    loadSessionMessages,
    startNewChat,
    deleteSession,
    sendMessage,
    stop,
  } = useAiChat(300);
  const messagesEndRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages]);

  useEffect(() => {
    void loadSessions();
    inputRef.current?.focus();
  }, [loadSessions]);

  function handleNewChat() {
    startNewChat();
    setTimeout(() => inputRef.current?.focus(), 100);
  }

  function handleKeyDown(e: React.KeyboardEvent) {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      sendMessage(input);
    }
  }

  function handleDeleteSession(sid: string, event: React.MouseEvent) {
    event.stopPropagation();
    void deleteSession(sid);
  }

  return (
    <div className="flex h-[calc(100vh-8rem)] gap-4">
      {/* 左侧：会话历史 */}
      <div className="flex w-72 flex-shrink-0 flex-col rounded-xl border border-divider bg-surface">
        <div className="flex items-center justify-between border-b border-subtle px-4 py-3">
          <span className="text-sm font-semibold text-body">历史对话</span>
          <button
            type="button"
            onClick={handleNewChat}
            className="flex items-center gap-1 rounded-lg bg-blue-600 px-3 py-1.5 text-xs font-medium text-white transition hover:bg-blue-700"
          >
            <Plus className="h-3.5 w-3.5" />
            新对话
          </button>
        </div>
        <div className="flex-1 overflow-y-auto px-2 py-2">
          {sessionsLoading ? (
            <div className="flex flex-col items-center justify-center py-12 text-faint">
              <Loader2 className="mb-2 h-5 w-5 animate-spin" />
              <p className="text-xs">加载中...</p>
            </div>
          ) : sessions.length === 0 ? (
            <div className="flex flex-col items-center justify-center py-12 text-faint">
              <MessageSquare className="mb-2 h-8 w-8" />
              <p className="text-sm">暂无历史对话</p>
            </div>
          ) : (
            <div className="space-y-1">
              {sessions.map((s) => (
                <button
                  key={s.sessionId}
                  type="button"
                  onClick={() => loadSessionMessages(s.sessionId)}
                  className={cn(
                    "group flex w-full items-center gap-3 rounded-lg px-3 py-2.5 text-left transition",
                    s.sessionId === sessionId
                      ? "bg-accent-bg ring-1 ring-accent-border"
                      : "hover:bg-canvas",
                  )}
                >
                  <MessageSquare
                    className={cn(
                      "h-4 w-4 flex-shrink-0",
                      s.sessionId === sessionId ? "text-accent" : "text-faint",
                    )}
                  />
                  <div className="min-w-0 flex-1">
                    <p
                      className={cn(
                        "truncate text-sm",
                        s.sessionId === sessionId
                          ? "font-medium text-accent-strong"
                          : "text-body",
                      )}
                    >
                      {s.title}
                    </p>
                    <p className="text-xs text-faint">{formatTime(s.updateTime || s.createTime)}</p>
                  </div>
                  <span
                    onClick={(e) => handleDeleteSession(s.sessionId, e)}
                    className="flex-shrink-0 rounded p-1 text-faint opacity-0 transition hover:bg-error-bg hover:text-error group-hover:opacity-100"
                    title="删除对话"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </span>
                </button>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* 右侧：聊天区域 */}
      <div className="flex min-w-0 flex-1 flex-col rounded-xl border border-divider bg-surface">
        {/* 聊天头部 */}
        <div className="flex items-center gap-2 border-b border-subtle px-5 py-3">
          <Sparkles className="h-5 w-5 text-accent" />
          <span className="text-sm font-semibold text-strong">AI 运营助手</span>
          <span className="text-xs text-faint">— 短链运营分析助手</span>
        </div>

        {/* 消息区域 */}
        <div className="flex-1 overflow-y-auto px-5 py-4">
          {historyLoading ? (
            <div className="flex h-full items-center justify-center">
              <Loader2 className="h-6 w-6 animate-spin text-accent" />
            </div>
          ) : messages.length === 0 ? (
            /* 欢迎状态 */
            <div className="flex h-full flex-col items-center justify-center gap-5">
              <div className="rounded-full bg-accent-bg p-5">
                <Bot className="h-10 w-10 text-accent" />
              </div>
              <div className="text-center">
                <p className="text-base font-medium text-body">你好，我是你的短链运营分析助手</p>
                <p className="mt-1 text-sm text-muted">
                  可以帮你分析流量数据、检测异常、检查链接健康
                </p>
              </div>
              <div className="flex flex-wrap justify-center gap-2">
                {QUICK_QUESTIONS.map((q) => (
                  <button
                    key={q}
                    type="button"
                    onClick={() => sendMessage(q)}
                    className="rounded-full border border-divider px-4 py-2 text-sm text-secondary transition hover:border-accent-hover hover:bg-accent-bg hover:text-accent-strong"
                  >
                    {q}
                  </button>
                ))}
              </div>
            </div>
          ) : (
            /* 消息列表 */
            messages.map((msg, i) => (
              <div
                key={i}
                className={cn("mb-5 flex gap-3", msg.role === "user" ? "justify-end" : "justify-start")}
              >
                {msg.role === "assistant" && (
                  <div className="mt-0.5 flex-shrink-0 rounded-full bg-accent-bg p-2">
                    <Bot className="h-4 w-4 text-accent" />
                  </div>
                )}
                <div
                  className={cn(
                    "max-w-[80%] rounded-xl px-4 py-3 text-sm leading-relaxed",
                    msg.role === "user"
                      ? "bg-blue-600 text-white"
                      : "bg-canvas text-body",
                  )}
                >
                  {/* Tool call badges */}
                  {msg.toolCalls && msg.toolCalls.length > 0 && (
                    <div className="mb-2 flex flex-wrap gap-1">
                      {msg.toolCalls.map((tool, j) => (
                        <span
                          key={j}
                          className="inline-flex items-center gap-1 rounded-md bg-warning-bg px-2 py-0.5 text-[11px] text-warning"
                        >
                          <Loader2 className="h-2.5 w-2.5" />
                          {TOOL_LABELS[tool] ?? tool}
                        </span>
                      ))}
                    </div>
                  )}

                  {/* 消息内容 */}
                  <div className={cn("break-words text-sm", msg.role === "user" ? "" : "ai-markdown")}>
                    {msg.role === "assistant" && msg.content ? (
                      <ReactMarkdown
                        remarkPlugins={[remarkGfm]}
                        components={{
                          pre: ({ children, node: _n, ...rest }) => (
                            <pre className="my-2 overflow-x-auto rounded bg-slate-800 p-3 text-xs text-slate-100" {...rest}>{children}</pre>
                          ),
                          table: ({ children, node: _n, ...rest }) => (
                            <div className="my-2 overflow-x-auto">
                              <table className="w-full border-collapse border border-divider text-xs" {...rest}>{children}</table>
                            </div>
                          ),
                          thead: ({ children, node: _n, ...rest }) => (
                            <thead className="bg-subtle" {...rest}>{children}</thead>
                          ),
                          th: ({ children, node: _n, ...rest }) => (
                            <th className="border border-divider px-2 py-1 text-left font-semibold text-body" {...rest}>{children}</th>
                          ),
                          td: ({ children, node: _n, ...rest }) => (
                            <td className="border border-divider px-2 py-1 text-secondary" {...rest}>{children}</td>
                          ),
                          p: ({ children, node: _n, ...rest }) => (
                            <p className="mb-1.5 last:mb-0" {...rest}>{children}</p>
                          ),
                          strong: ({ children, node: _n, ...rest }) => (
                            <strong className="font-semibold text-strong" {...rest}>{children}</strong>
                          ),
                          ul: ({ children, node: _n, ...rest }) => (
                            <ul className="mb-1.5 ml-4 list-disc space-y-0.5" {...rest}>{children}</ul>
                          ),
                          ol: ({ children, node: _n, ...rest }) => (
                            <ol className="mb-1.5 ml-4 list-decimal space-y-0.5" {...rest}>{children}</ol>
                          ),
                          code: ({ children, className, node: _n, ...rest }) => (
                            <code className={cn("rounded bg-divider px-1 py-0.5 text-xs text-body", className)} {...rest}>{children}</code>
                          ),
                        }}
                      >
                        {msg.content}
                      </ReactMarkdown>
                    ) : msg.role === "assistant" && loading && i === messages.length - 1 ? (
                      <span className="inline-flex items-center gap-1 text-faint">
                        {currentTool ? (
                          <>
                            <Loader2 className="h-3 w-3 animate-spin" />
                            正在{TOOL_LABELS[currentTool] ?? "查询数据"}...
                          </>
                        ) : (
                          <>
                            <Loader2 className="h-3 w-3 animate-spin" />
                            正在思考...
                          </>
                        )}
                      </span>
                    ) : (
                      <span className="whitespace-pre-wrap">{msg.content}</span>
                    )}
                  </div>
                </div>
                {msg.role === "user" && (
                  <div className="mt-0.5 flex-shrink-0 rounded-full bg-divider p-2">
                    <User className="h-4 w-4 text-secondary" />
                  </div>
                )}
              </div>
            ))
          )}
          <div ref={messagesEndRef} />
        </div>

        {/* 输入区域 */}
        <div className="border-t border-subtle px-5 py-4">
          <div className="flex items-center gap-3">
            <input
              ref={inputRef}
              type="text"
              value={input}
              onChange={(e) => setInput(e.target.value)}
              onKeyDown={handleKeyDown}
              placeholder={loading ? "AI 正在分析中..." : "输入你的问题..."}
              disabled={loading || historyLoading}
              className="flex-1 rounded-lg border border-divider px-4 py-2.5 text-sm outline-none transition placeholder:text-faint focus:border-blue-400 focus:ring-1 focus:ring-blue-400 disabled:bg-canvas"
            />
            {loading ? (
              <button
                type="button"
                onClick={stop}
                className="flex h-10 w-10 items-center justify-center rounded-lg bg-divider text-muted transition hover:bg-highlight"
                title="停止生成"
              >
                <X className="h-4 w-4" />
              </button>
            ) : (
              <button
                type="button"
                onClick={() => sendMessage(input)}
                disabled={!input.trim() || historyLoading}
                className="flex h-10 w-10 items-center justify-center rounded-lg bg-blue-600 text-white transition hover:bg-blue-700 disabled:bg-divider disabled:text-faint"
                title="发送"
              >
                <Send className="h-4 w-4" />
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
