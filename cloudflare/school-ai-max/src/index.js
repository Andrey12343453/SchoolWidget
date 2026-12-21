const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store"
};

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: {
          "access-control-allow-methods": "GET, POST, OPTIONS",
          "access-control-allow-headers": "content-type, authorization, x-request-id",
          "access-control-max-age": "86400"
        }
      });
    }

    if (url.pathname === "/health" && request.method === "GET") {
      let databaseReachable = false;

      if (env.DB) {
        try {
          await env.DB.prepare("SELECT 1 AS ok").first();
          databaseReachable = true;
        } catch {
          databaseReachable = false;
        }
      }

      return json({
        ok: true,
        service: "school-ai-max",
        stage: "preparation",
        databaseConfigured: Boolean(env.DB),
        databaseReachable,
        workersAiConfigured: Boolean(env.AI),
        chatEnabled: false
      });
    }

    if (url.pathname === "/v1/chat" && request.method === "POST") {
      // Chat stays disabled until server-side authentication, atomic quota
      // reservation/refunds, request idempotency, and safety controls are ready.
      return json({
        ok: false,
        error: "AI_NOT_CONFIGURED",
        message: "School AI MAX пока находится на этапе подготовки."
      }, 503);
    }

    return json({ ok: false, error: "NOT_FOUND" }, 404);
  }
};
