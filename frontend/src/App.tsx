import { FormEvent, useState } from "react";
import {
  Bot, CarFront, ClipboardList, Wrench, Send, Plus, Search, Settings2, LogOut
} from "lucide-react";

type ChatMessage = { role: "user" | "assistant"; content: string };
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
            setMessages((current) => [...current, { role: "assistant", content: data.answer }]);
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
        <div className="nav-item active"><Bot size={18} />AI 智能助手</div>
        <div className="nav-item"><CarFront size={18} />售前销售</div>
        <div className="nav-item"><Wrench size={18} />售后服务</div>
        <div className="nav-item"><ClipboardList size={18} />任务中心</div>
        <div className="nav-item"><Search size={18} />知识库</div>
        <div className="nav-item"><Settings2 size={18} />系统管理</div>
        <div className="sidebar-bottom">
          <span className="online-dot" />{displayName || username}
          <small>JWT authenticated · Java Edition</small>
        </div>
      </aside>
      <main className="main">
        <header>
          <div><strong>AI 智能服务助手</strong><small>售前 · 售后 · 客户 · 车辆 · 配件</small></div>
          <div className="header-actions">
            <span className="status">● 已安全登录</span>
            <button className="logout-button" onClick={logout}><LogOut size={15} />退出</button>
          </div>
        </header>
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
                <div className="bubble">{message.content}</div>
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
      </main>
    </div>
  );
}
