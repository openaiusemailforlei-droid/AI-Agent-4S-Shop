import { FormEvent, useState } from "react";
import {
  Bot, CarFront, ClipboardList, Wrench, Send, Plus, Search, Settings2, LogOut
} from "lucide-react";

type ChatMessage = { role: "user" | "assistant"; content: string; citations?: string[] };
type ChatResponse = {
  sessionId: string;
  taskId: string;
  status: string;
  answer: string;
  intent: string;
  citations: string[];
};
type LoginResponse = {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: { userId: string; username: string; displayName: string; roles: string[] };
};
type KnowledgeDocument = {
  id: string;
  title: string;
  sourceName: string;
  version: string;
  status: "DRAFT" | "PUBLISHED" | "REVOKED";
  indexStatus: "PENDING" | "INDEXED" | "FAILED";
  createdAt: string;
  domain: string;
};
type IngestionResult = {
  documentId: string;
  fileName: string;
  chunkCount: number;
  status: string;
  indexStatus: string;
};
type WorkflowTask = {
  taskId: string;
  taskType: string;
  status: string;
  message: string;
  answer: string | null;
  errorMessage: string | null;
  createdAt: string;
  updatedAt: string;
};

const quickPrompts = [
  "帮我推荐一款适合家庭使用的 SUV",
  "查询我的车辆维修进度",
  "我的车辆最近启动困难，可能是什么原因？",
  "查询凯美瑞常用保养项目"
];

export default function App() {
  const [token, setToken] = useState(() => sessionStorage.getItem("accessToken") ?? "");
  const [displayName, setDisplayName] = useState(() => sessionStorage.getItem("displayName") ?? "");
  const [tenantCode, setTenantCode] = useState("DEMO-4S");
  const [username, setUsername] = useState("demo.admin");
  const [password, setPassword] = useState("DemoAdmin!2026");
  const [loginError, setLoginError] = useState("");
  const [loginBusy, setLoginBusy] = useState(false);
  const [messages, setMessages] = useState<ChatMessage[]>([
    {
      role: "assistant",
      content: "您好！我是 4S 店智能服务助手，可以协助您进行车型咨询、车辆档案、保养维修、配件查询和维修进度查询。请问有什么可以帮您？"
    }
  ]);
  const [input, setInput] = useState("");
  const [busy, setBusy] = useState(false);
  const [progress, setProgress] = useState("");
  const [activeView, setActiveView] = useState<"chat" | "knowledge" | "tasks">("chat");
  const [tasks, setTasks] = useState<WorkflowTask[]>([]);
  const [taskBusy, setTaskBusy] = useState(false);
  const [taskError, setTaskError] = useState("");
  const [knowledgeDocs, setKnowledgeDocs] = useState<KnowledgeDocument[]>([]);
  const [knowledgeError, setKnowledgeError] = useState("");
  const [knowledgeBusy, setKnowledgeBusy] = useState(false);
  const [knowledgeFile, setKnowledgeFile] = useState<File | null>(null);
  const [knowledgeDomain, setKnowledgeDomain] = useState("AFTER_SALES");
  const [knowledgeVersion, setKnowledgeVersion] = useState("2026.1");
  const [revokeReason, setRevokeReason] = useState("知识内容已过期或被新版本替代");
  const [sessionId, setSessionId] = useState(() => crypto.randomUUID());

  async function login(event: FormEvent) {
    event.preventDefault();
    setLoginBusy(true);
    setLoginError("");
    try {
      const response = await fetch("/api/v1/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ tenantCode, username, password })
      });
      if (!response.ok) {
        throw new Error(response.status === 401 ? "用户名或密码不正确。" : "登录服务暂时不可用。");
      }
      const data = await response.json() as LoginResponse;
      sessionStorage.setItem("accessToken", data.accessToken);
      sessionStorage.setItem("displayName", data.user.displayName);
      setToken(data.accessToken);
      setDisplayName(data.user.displayName);
    } catch (error) {
      setLoginError(error instanceof Error ? error.message : "登录失败，请稍后重试。");
    } finally {
      setLoginBusy(false);
    }
  }

  function logout() {
    sessionStorage.removeItem("accessToken");
    sessionStorage.removeItem("displayName");
    setToken("");
    setDisplayName("");
    setMessages([{ role: "assistant", content: "您好！请登录后开始使用 4S 店智能服务助手。" }]);
  }

  function createNewChat() {
    setSessionId(crypto.randomUUID());
    setMessages([{ role: "assistant", content: "新会话已创建，请描述您的需求。" }]);
  }

  async function loadTasks() {
    setTaskBusy(true);
    setTaskError("");
    try {
      const response = await fetch("/api/v1/tasks?limit=50", {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!response.ok) throw new Error("无法读取任务历史。");
      setTasks(await response.json() as WorkflowTask[]);
    } catch (error) {
      setTaskError(error instanceof Error ? error.message : "任务历史读取失败。");
    } finally {
      setTaskBusy(false);
    }
  }

  async function loadKnowledgeDocs() {
    setKnowledgeBusy(true);
    setKnowledgeError("");
    try {
      const response = await fetch("/api/v1/knowledge", {
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!response.ok) throw new Error("无法读取知识库目录，请检查当前账号权限。");
      setKnowledgeDocs(await response.json() as KnowledgeDocument[]);
    } catch (error) {
      setKnowledgeError(error instanceof Error ? error.message : "知识库读取失败。");
    } finally {
      setKnowledgeBusy(false);
    }
  }

  async function uploadKnowledge(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!knowledgeFile || knowledgeBusy) return;
    setKnowledgeBusy(true);
    setKnowledgeError("");
    try {
      const form = new FormData();
      form.append("file", knowledgeFile);
      form.append("domain", knowledgeDomain);
      form.append("version", knowledgeVersion);
      const response = await fetch("/api/v1/knowledge/ingest", {
        method: "POST",
        headers: { Authorization: `Bearer ${token}` },
        body: form
      });
      if (!response.ok) throw new Error("文档解析或入库失败，请检查文件格式及管理员权限。");
      const result = await response.json() as IngestionResult;
      setKnowledgeFile(null);
      setKnowledgeError(`已解析 ${result.fileName}：${result.chunkCount} 个文本片段，索引状态：${result.indexStatus}。文档当前为草稿，发布后才可用于问答。`);
      await loadKnowledgeDocs();
    } catch (error) {
      setKnowledgeError(error instanceof Error ? error.message : "知识文档上传失败。");
    } finally {
      setKnowledgeBusy(false);
    }
  }

  async function publishKnowledge(documentId: string) {
    if (knowledgeBusy) return;
    setKnowledgeBusy(true);
    setKnowledgeError("");
    try {
      const response = await fetch(`/api/v1/knowledge/${documentId}/publish`, {
        method: "POST",
        headers: { Authorization: `Bearer ${token}` }
      });
      if (!response.ok) throw new Error("发布失败：仅允许已完成向量索引的草稿文档发布。");
      await loadKnowledgeDocs();
    } catch (error) {
      setKnowledgeError(error instanceof Error ? error.message : "知识文档发布失败。");
    } finally {
      setKnowledgeBusy(false);
    }
  }

  async function revokeKnowledge(documentId: string) {
    if (knowledgeBusy || !revokeReason.trim()) return;
    setKnowledgeBusy(true);
    setKnowledgeError("");
    try {
      const response = await fetch(
        `/api/v1/knowledge/${documentId}/revoke?reason=${encodeURIComponent(revokeReason)}`,
        { method: "POST", headers: { Authorization: `Bearer ${token}` } }
      );
      if (!response.ok) throw new Error("撤销失败：请确认文档状态及管理员权限。");
      await loadKnowledgeDocs();
    } catch (error) {
      setKnowledgeError(error instanceof Error ? error.message : "知识文档撤销失败。");
    } finally {
      setKnowledgeBusy(false);
    }
  }

  async function sendMessage(text: string) {
    if (!text.trim() || busy || !token) return;
    setMessages((current) => [...current, { role: "user", content: text }]);
    setInput("");
    setBusy(true);
    try {
      const response = await fetch("/api/v1/chat/stream", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`
        },
        body: JSON.stringify({ sessionId, message: text })
      });
      if (response.status === 401) {
        logout();
        throw new Error("登录状态已失效，请重新登录。");
      }
      if (!response.ok) throw new Error("服务暂时不可用，请稍后重试。");
      if (!response.body) throw new Error("当前浏览器不支持流式响应。");

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let buffer = "";
      let assistantAdded = false;

      while (true) {
        const chunk = await reader.read();
        if (chunk.done) {
          buffer += decoder.decode();
          break;
        }
        buffer += decoder.decode(chunk.value, { stream: true });

        let boundary = buffer.indexOf("\n\n");
        while (boundary >= 0) {
          const eventBlock = buffer.slice(0, boundary);
          buffer = buffer.slice(boundary + 2);
          const eventName = eventBlock.split("\n").find((line) => line.startsWith("event:"))?.slice(6).trim();
          const dataLine = eventBlock.split("\n").find((line) => line.startsWith("data:"))?.slice(5).trim();

          if (eventName === "progress" && dataLine) {
            const update = JSON.parse(dataLine) as { stage: string; message: string };
            setProgress(update.message);
          } else if (eventName === "task" && dataLine) {
            const data = JSON.parse(dataLine) as ChatResponse;
            setMessages((current) => [...current, {
              role: "assistant",
              content: data.answer,
              citations: data.citations
            }]);
            assistantAdded = true;
          } else if (eventName === "error" && dataLine) {
            setMessages((current) => [...current, { role: "assistant", content: dataLine }]);
            assistantAdded = true;
          }
          boundary = buffer.indexOf("\n\n");
        }
      }

      if (!assistantAdded) {
        setMessages((current) => [...current, {
          role: "assistant",
          content: "任务已结束，但没有收到有效答复，请稍后重试。"
        }]);
      }
    } catch (error) {
      setMessages((current) => [
        ...current,
        { role: "assistant", content: error instanceof Error ? error.message : "请求失败，请稍后重试。" }
      ]);
    } finally {
      setBusy(false);
      setProgress("");
    }
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    void sendMessage(input);
  }

  if (!token) {
    return (
      <div className="login-screen">
        <form className="login-card" onSubmit={login}>
          <div className="login-brand-icon"><Bot size={28} /></div>
          <h1>AutoCare AI</h1>
          <p>4S 店智能服务平台 · 安全登录</p>
          <label>租户编码</label>
          <input value={tenantCode} onChange={(event) => setTenantCode(event.target.value)} required />
          <label>用户名</label>
          <input value={username} onChange={(event) => setUsername(event.target.value)} autoComplete="username" required />
          <label>密码</label>
          <input type="password" value={password} onChange={(event) => setPassword(event.target.value)} autoComplete="current-password" required />
          {loginError && <div className="login-error">{loginError}</div>}
          <button type="submit" disabled={loginBusy}>{loginBusy ? "正在登录..." : "登录"}</button>
          <small>本地演示账号：demo.admin / DemoAdmin!2026</small>
        </form>
      </div>
    );
  }

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">
          <div className="brand-icon"><Bot size={22} /></div>
          <div><b>AutoCare AI</b><small>4S 店智能服务平台</small></div>
        </div>
        <button className="new-chat" onClick={createNewChat}><Plus size={17} />新建对话</button>
        <div className="nav-label">业务工作台</div>
        <button className={`nav-item ${activeView === "chat" ? "active" : ""}`} onClick={() => setActiveView("chat")}><Bot size={18} />AI 智能助手</button>
        <div className="nav-item"><CarFront size={18} />售前销售</div>
        <div className="nav-item"><Wrench size={18} />售后服务</div>
        <button className={`nav-item ${activeView === "tasks" ? "active" : ""}`} onClick={() => { setActiveView("tasks"); void loadTasks(); }}><ClipboardList size={18} />任务中心</button>
        <button className={`nav-item ${activeView === "knowledge" ? "active" : ""}`} onClick={() => { setActiveView("knowledge"); void loadKnowledgeDocs(); }}><Search size={18} />知识库</button>
        <div className="nav-item"><Settings2 size={18} />系统管理</div>
        <div className="sidebar-bottom">
          <span className="online-dot" />{displayName || username}
          <small>JWT authenticated · Java Edition</small>
        </div>
      </aside>
      <main className="main">
        <header>
          <div><strong>{activeView === "chat" ? "AI 智能服务助手" : activeView === "knowledge" ? "企业知识库管理" : "任务中心"}</strong><small>售前 · 售后 · 客户 · 车辆 · 配件</small></div>
          <div className="header-actions">
            <span className="status">● 已安全登录</span>
            <button className="logout-button" onClick={logout}><LogOut size={15} />退出</button>
          </div>
        </header>
        {activeView === "chat" ? <>
        <section className="chat">
          <div className="welcome">
            <div className="welcome-icon"><Bot size={28} /></div>
            <h1>您好，欢迎使用 AutoCare AI</h1>
            <p>从购车咨询到售后服务，让每一次用车体验更简单。</p>
          </div>
          <div className="messages">
            {messages.map((message, index) => (
              <div className={`message ${message.role}`} key={index}>
                <div className="avatar">{message.role === "assistant" ? <Bot size={18} /> : "我"}</div>
                <div className="message-content">
                  <div className="bubble">{message.content}</div>
                  {message.citations && message.citations.length > 0 &&
                    <div className="citation-list">
                      <strong>资料来源</strong>
                      {message.citations.map((citation) => <span key={citation}>{citation}</span>)}
                    </div>}
                </div>
              </div>
            ))}
          </div>
          {messages.length < 3 && (
            <div className="quick-prompts">
              {quickPrompts.map((prompt) => (
                <button key={prompt} onClick={() => void sendMessage(prompt)}>{prompt}</button>
              ))}
            </div>
          )}
        </section>
        <form className="composer" onSubmit={submit}>
          {busy && <div className="progress-label">{progress || "正在启动智能工作流..."}</div>}
          <textarea
            value={input}
            onChange={(event) => setInput(event.target.value)}
            placeholder="请输入您的问题，例如：查询我的车辆维修进度..."
            onKeyDown={(event) => {
              if (event.key === "Enter" && !event.shiftKey) {
                event.preventDefault();
                void sendMessage(input);
              }
            }}
          />
          <button disabled={busy || !input.trim()}><Send size={18} /></button>
          <small>AI 生成内容仅供参考；预约、报价及业务变更须经确认。</small>
        </form>
        </> : activeView === "knowledge" ? <section className="knowledge-page">
          <div className="knowledge-heading">
            <div><h2>知识文档</h2><p>上传文档后先进入草稿状态，完成向量索引并经管理员发布后才参与 Agent 检索。</p></div>
            <span>{knowledgeDocs.length} 份文档</span>
          </div>
          <form className="knowledge-upload" onSubmit={uploadKnowledge}>
            <h3>上传企业知识</h3>
            <label>文档文件（PDF / Office 等 LlamaParse 支持格式）</label>
            <input type="file" onChange={(event) => setKnowledgeFile(event.target.files?.[0] ?? null)} />
            <div className="knowledge-fields">
              <label>业务领域<input value={knowledgeDomain} onChange={(event) => setKnowledgeDomain(event.target.value)} required /></label>
              <label>文档版本<input value={knowledgeVersion} onChange={(event) => setKnowledgeVersion(event.target.value)} required /></label>
            </div>
            <button type="submit" disabled={knowledgeBusy || !knowledgeFile}>{knowledgeBusy ? "处理中..." : "解析并入库"}</button>
          </form>
          <div className="knowledge-notice">
            <label>撤销原因（撤销已发布文档时使用）</label>
            <input value={revokeReason} onChange={(event) => setRevokeReason(event.target.value)} maxLength={500} />
          </div>
          {knowledgeError && <div className="knowledge-message">{knowledgeError}</div>}
          {knowledgeBusy && <div className="progress-label">正在处理知识文档...</div>}
          <div className="knowledge-list">
            {knowledgeDocs.map((doc) => (
              <article className="knowledge-card" key={doc.id}>
                <div className="knowledge-card-main">
                  <strong>{doc.title}</strong>
                  <small>{doc.sourceName} · {doc.domain} · 版本 {doc.version}</small>
                  <div className="knowledge-status">
                    <span>{doc.status}</span><span>向量索引：{doc.indexStatus}</span>
                  </div>
                </div>
                <div className="knowledge-actions">
                  {doc.status === "DRAFT" && doc.indexStatus === "INDEXED" &&
                    <button disabled={knowledgeBusy} onClick={() => void publishKnowledge(doc.id)}>发布</button>}
                  {doc.status === "PUBLISHED" &&
                    <button className="danger-button" disabled={knowledgeBusy || !revokeReason.trim()} onClick={() => void revokeKnowledge(doc.id)}>撤销</button>}
                </div>
              </article>
            ))}
            {!knowledgeBusy && knowledgeDocs.length === 0 && <p className="empty-knowledge">暂无知识文档，上传第一份企业资料开始构建知识库。</p>}
          </div>
        </section> : <section className="task-page">
          <div className="knowledge-heading">
            <div><h2>任务执行记录</h2><p>仅显示当前登录用户发起的任务，包含执行状态、原始请求和已持久化结果。</p></div>
            <button className="refresh-button" onClick={() => void loadTasks()} disabled={taskBusy}>刷新</button>
          </div>
          {taskError && <div className="knowledge-message">{taskError}</div>}
          {taskBusy && <div className="progress-label">正在读取任务记录...</div>}
          <div className="task-list">
            {tasks.map((task) => (
              <article className="task-card" key={task.taskId}>
                <div className="task-card-header">
                  <strong>{task.taskType} · {task.status}</strong>
                  <small>{new Date(task.createdAt).toLocaleString()}</small>
                </div>
                <p className="task-request">{task.message}</p>
                {task.answer && <p className="task-answer">{task.answer}</p>}
                {task.errorMessage && <small className="task-error">错误代码：{task.errorMessage}</small>}
                <small className="task-id">Task ID: {task.taskId}</small>
              </article>
            ))}
            {!taskBusy && tasks.length === 0 && <p className="empty-knowledge">暂无任务记录。开始一次 AI 对话后，任务会自动出现在这里。</p>}
          </div>
        </section>}
      </main>
    </div>
  );
}
