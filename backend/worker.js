const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization",
  "Content-Type": "application/json; charset=utf-8"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: corsHeaders });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") return new Response(null, { headers: corsHeaders });
    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "ai-launcher-worker" });
    }
    if (request.method !== "POST" || url.pathname !== "/chat") {
      return json({ error: "Not found" }, 404);
    }
    if (!env.OPENAI_API_KEY) return json({ error: "AI service is not configured" }, 503);

    let body;
    try { body = await request.json(); } catch { return json({ error: "Invalid JSON" }, 400); }
    const messages = Array.isArray(body.messages) ? body.messages : [];
    if (messages.length === 0 || messages.length > 20) {
      return json({ error: "Send between 1 and 20 messages" }, 400);
    }
    const safeMessages = [];
    for (const item of messages) {
      if (!item || !["user", "assistant"].includes(item.role) || typeof item.content !== "string") {
        return json({ error: "Invalid message format" }, 400);
      }
      const content = item.content.trim();
      if (!content || content.length > 4000) return json({ error: "Each message must be 1–4000 characters" }, 400);
      safeMessages.push({ role: item.role, content });
    }

    try {
      const upstream = await fetch("https://api.openai.com/v1/chat/completions", {
        method: "POST",
        headers: {
          "Authorization": `Bearer ${env.OPENAI_API_KEY}`,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          model: env.MODEL_NAME || "gpt-4o-mini",
          messages: [
            { role: "system", content: "Ты Звезда — полезный, краткий и безопасный ИИ-ассистент внутри Android-лаунчера AI Launcher. Отвечай на русском, если пользователь пишет по-русски. Не утверждай, что выполнил действия на устройстве: приложение выполняет только явно реализованные локальные команды." },
            ...safeMessages
          ],
          temperature: 0.7,
          max_tokens: 700
        }),
        signal: AbortSignal.timeout(30000)
      });
      if (!upstream.ok) {
        return json({ error: upstream.status === 429 ? "AI usage limit reached" : "AI provider request failed" }, 502);
      }
      const data = await upstream.json();
      const reply = data.choices?.[0]?.message?.content;
      if (typeof reply !== "string" || !reply.trim()) return json({ error: "Empty AI response" }, 502);
      return json({ reply: reply.trim() });
    } catch {
      return json({ error: "Could not reach AI provider" }, 502);
    }
  }
};
