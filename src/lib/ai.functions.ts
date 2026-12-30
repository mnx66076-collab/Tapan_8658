import { createServerFn } from "@tanstack/react-start";
import { z } from "zod";

const chatSchema = z.object({
  messages: z
    .array(
      z.object({
        role: z.enum(["user", "assistant"]),
        text: z.string().max(6000),
        imageDataUrl: z.string().max(1_500_000).nullable(),
      }),
    )
    .min(1)
    .max(16),
  mode: z.enum(["talk", "code", "navigate"]),
  model: z.string().min(1).max(80),
  fallbackModel: z.string().min(1).max(80),
  provider: z.enum(["builtin", "custom"]),
  baseUrl: z.string().max(300),
  apiKey: z.string().max(500),
  timeoutMs: z.number().int().min(4000).max(25000),
  retries: z.number().int().min(0).max(2),
  maxTokens: z.number().int().min(8).max(900),
  screenContext: z.string().max(4000),
  agentName: z.string().max(120),
  agentModel: z.string().max(120),
  agentUrl: z.string().max(300),
});

const probeSchema = z.object({
  baseUrl: z.string().min(8).max(300),
  apiKey: z.string().min(1).max(500),
  timeoutMs: z.number().int().min(4000).max(25000),
  retries: z.number().int().min(0).max(2),
});

const ttsSchema = z.object({
  text: z.string().min(1).max(500),
  voice: z.string().min(1).max(40),
});

type ChatData = z.infer<typeof chatSchema>;

export type ChatResponse =
  | {
      ok: true;
      text: string;
      model: string;
      usedFallback: boolean;
      attempts: number;
      latencyMs: number;
    }
  | { ok: false; error: string; attempts: number; latencyMs: number };

export type ProbeResponse =
  | {
      ok: true;
      attempts: number;
      latencyMs: number;
      agents: Array<{ id: string; name: string; url: string | null; model: string | null }>;
    }
  | { ok: false; error: string; attempts: number; latencyMs: number };

export type TtsResponse =
  | { ok: true; mime: string; audioBase64: string }
  | { ok: false; error: string };

function parse<T>(schema: z.ZodType<T>, input: unknown): T {
  const parsed = schema.safeParse(input);
  if (!parsed.success) throw new Error("Those settings could not be read. Check them and try again.");
  return parsed.data;
}

function assertPublicHttps(raw: string): URL {
  let url: URL;
  try {
    url = new URL(raw.trim());
  } catch {
    throw new Error("Endpoint must be a full https URL.");
  }
  if (url.protocol !== "https:") throw new Error("Endpoint must use https.");
  if (url.username || url.password) throw new Error("Endpoint cannot include a password.");
  const host = url.hostname.toLowerCase().replace(/^\[|\]$/g, "");
  if (
    host === "localhost" ||
    host.endsWith(".local") ||
    host.endsWith(".internal") ||
    host === "0.0.0.0" ||
    host === "metadata.google.internal" ||
    host === "169.254.169.254"
  ) {
    throw new Error("That host is not allowed.");
  }
  const ipv4 = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(host);
  if (ipv4) {
    const a = Number(ipv4[1]);
    const b = Number(ipv4[2]);
    const blocked =
      a === 10 ||
      a === 127 ||
      a === 0 ||
      (a === 169 && b === 254) ||
      (a === 172 && b >= 16 && b <= 31) ||
      (a === 192 && b === 168) ||
      (a === 100 && b >= 64 && b <= 127);
    if (blocked) throw new Error("Private network addresses are not allowed.");
  }
  if (host.includes(":") && (host === "::1" || host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe80"))) {
    throw new Error("Private network addresses are not allowed.");
  }
  return url;
}

function cleanKey(key: string): string {
  const trimmed = key.trim();
  if (!trimmed || /[\r\n]/.test(trimmed)) throw new Error("API key is empty or invalid.");
  return trimmed;
}

function chatCompletionsUrl(baseRaw: string): string {
  const url = assertPublicHttps(baseRaw || "https://api.x.ai/v1");
  const path = url.pathname.replace(/\/+$/, "");
  if (path.endsWith("/chat/completions")) {
    url.search = "";
    url.hash = "";
    return url.toString();
  }
  const root = path.endsWith("/v1") ? path : `${path === "" || path === "/" ? "" : path}/v1`;
  url.pathname = `${root}/chat/completions`.replace(/\/{2,}/g, "/");
  url.search = "";
  url.hash = "";
  return url.toString();
}

function agentsUrl(baseRaw: string): string {
  const url = assertPublicHttps(baseRaw);
  const path = url.pathname.replace(/\/+$/, "");
  const root = path.endsWith("/v1") ? path : `${path === "" || path === "/" ? "" : path}/v1`;
  url.pathname = `${root}/agents`.replace(/\/{2,}/g, "/");
  url.search = "limit=20";
  url.hash = "";
  return url.toString();
}

class HttpFail extends Error {
  status: number | null;
  constructor(message: string, status: number | null) {
    super(message);
    this.status = status;
  }
}

function shouldRetry(status: number | null): boolean {
  if (status === null) return true;
  return status === 408 || status === 429 || status >= 500;
}

async function fetchText(
  url: string,
  init: RequestInit,
  timeoutMs: number,
): Promise<{ status: number; text: string; latencyMs: number; contentType: string }> {
  const started = Date.now();
  let res: Response;
  try {
    res = await fetch(url, { ...init, redirect: "manual", signal: AbortSignal.timeout(timeoutMs) });
  } catch (error) {
    const timedOut = error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError");
    throw new HttpFail(timedOut ? "Timed out" : "Could not reach the endpoint", null);
  }
  if (res.status >= 300 && res.status < 400) {
    throw new HttpFail("The endpoint tried to redirect, which is blocked.", res.status);
  }
  const text = await res.text();
  return {
    status: res.status,
    text,
    latencyMs: Date.now() - started,
    contentType: res.headers.get("content-type") || "",
  };
}

function errorFromBody(status: number, text: string): string {
  try {
    const body = JSON.parse(text) as { error?: { message?: string } | string };
    if (typeof body.error === "string" && body.error) return body.error.slice(0, 180);
    if (body.error && typeof body.error === "object" && body.error.message) return body.error.message.slice(0, 180);
  } catch {
    /* ignore non-json */
  }
  if (status === 401 || status === 403) return "The key was rejected.";
  if (status === 404) return "That model or path was not found.";
  return `Request failed (${status}).`;
}

async function withRetries<T>(retries: number, run: () => Promise<T>): Promise<{ value: T; attempts: number }> {
  let last: unknown;
  const total = retries + 1;
  for (let attempt = 1; attempt <= total; attempt += 1) {
    try {
      const value = await run();
      return { value, attempts: attempt };
    } catch (error) {
      last = error;
      const status = error instanceof HttpFail ? error.status : null;
      if (attempt === total || !shouldRetry(status)) break;
      await new Promise((resolve) => setTimeout(resolve, 350 * attempt));
    }
  }
  throw last instanceof Error ? last : new Error("Request failed");
}

function systemPrompt(data: ChatData): string {
  const mode =
    data.mode === "code"
      ? "Help with browser coding and bug fixes. Name the likely cause, the change, and how to verify it."
      : data.mode === "navigate"
        ? "Help the user operate this app. Use short numbered steps. Only mention controls that appear in the screen context."
        : "Talk plainly and briefly.";
  const parts = [
    "You are Mikasa, the assistant inside the Mikasa AI app. Reply in the user's language. No emoji.",
    mode,
  ];
  if (data.screenContext.trim()) parts.push(`Screen context:\n${data.screenContext.trim()}`);
  if (data.agentName.trim()) {
    parts.push(
      `A Skydive agent is linked: ${data.agentName.trim()} (${data.agentModel.trim() || "model unset"}). You cannot run code inside that sandbox from here.`,
    );
  }
  return parts.join("\n\n");
}

function toContent(text: string, imageDataUrl: string | null, allowImage: boolean) {
  if (!allowImage || !imageDataUrl) return text;
  if (!/^data:image\/(jpeg|png|webp);base64,[a-z0-9+/=\s]+$/i.test(imageDataUrl)) {
    throw new Error("Only a JPEG, PNG, or WebP image can be attached.");
  }
  return [
    { type: "text", text: text || "What do you see in this image?" },
    { type: "image_url", image_url: { url: imageDataUrl } },
  ];
}

async function completeOnce(
  data: ChatData,
  model: string,
  key: string,
  url: string,
): Promise<{ text: string; latencyMs: number; attempts: number }> {
  const last = data.messages.length - 1;
  const payload = {
    model,
    max_tokens: data.maxTokens,
    messages: [
      { role: "system", content: systemPrompt(data) },
      ...data.messages.map((message, index) => ({
        role: message.role,
        content: toContent(message.text, message.imageDataUrl, index === last),
      })),
    ],
  };
  const { value, attempts } = await withRetries(data.retries, async () => {
    const result = await fetchText(
      url,
      {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${key}`,
        },
        body: JSON.stringify(payload),
      },
      data.timeoutMs,
    );
    if (result.status < 200 || result.status >= 300) {
      throw new HttpFail(errorFromBody(result.status, result.text), result.status);
    }
    return result;
  });
  let text = "";
  try {
    const body = JSON.parse(value.text) as {
      choices?: Array<{ message?: { content?: string | Array<{ text?: string }> } }>;
    };
    const content = body.choices?.[0]?.message?.content;
    if (typeof content === "string") text = content;
    else if (Array.isArray(content)) text = content.map((part) => part.text || "").join("");
  } catch {
    throw new Error("The model returned an unreadable response.");
  }
  text = text.trim();
  if (!text) throw new Error("The model returned an empty reply.");
  return { text, latencyMs: value.latencyMs, attempts };
}

export const completeChat = createServerFn({ method: "POST" })
  .validator((input: unknown) => parse(chatSchema, input))
  .handler(async ({ data }): Promise<ChatResponse> => {
    const started = Date.now();
    try {
      const builtinKey = process.env.XAI_API_KEY?.trim() || "";
      const useCustom = data.provider === "custom";
      if (useCustom && !data.apiKey.trim()) {
        return {
          ok: false,
          error: "Add an API key, or switch back to the built-in model.",
          attempts: 0,
          latencyMs: 0,
        };
      }
      if (!useCustom && !builtinKey) {
        return {
          ok: false,
          error: "The built-in model is unavailable. Add your own endpoint in Settings.",
          attempts: 0,
          latencyMs: 0,
        };
      }
      const key = useCustom ? cleanKey(data.apiKey) : builtinKey;
      const url = chatCompletionsUrl(useCustom ? data.baseUrl : "https://api.x.ai/v1");
      try {
        const primary = await completeOnce(data, data.model.trim(), key, url);
        return {
          ok: true,
          text: primary.text,
          model: data.model.trim(),
          usedFallback: false,
          attempts: primary.attempts,
          latencyMs: primary.latencyMs,
        };
      } catch (error) {
        const status = error instanceof HttpFail ? error.status : null;
        const fallback = data.fallbackModel.trim();
        const canFallback = Boolean(fallback) && fallback !== data.model.trim() && status !== 401 && status !== 403;
        if (!canFallback) {
          return {
            ok: false,
            error: error instanceof Error ? error.message : "Request failed",
            attempts: data.retries + 1,
            latencyMs: Date.now() - started,
          };
        }
        const second = await completeOnce({ ...data, retries: 0 }, fallback, key, url);
        return {
          ok: true,
          text: second.text,
          model: fallback,
          usedFallback: true,
          attempts: data.retries + 1 + second.attempts,
          latencyMs: Date.now() - started,
        };
      }
    } catch (error) {
      return {
        ok: false,
        error: error instanceof Error ? error.message : "Request failed",
        attempts: 1,
        latencyMs: Date.now() - started,
      };
    }
  });

export const probeSkydive = createServerFn({ method: "POST" })
  .validator((input: unknown) => parse(probeSchema, input))
  .handler(async ({ data }): Promise<ProbeResponse> => {
    const started = Date.now();
    try {
      const key = cleanKey(data.apiKey);
      const url = agentsUrl(data.baseUrl);
      const { value, attempts } = await withRetries(data.retries, async () => {
        const result = await fetchText(
          url,
          { method: "GET", headers: { Authorization: `Bearer ${key}`, Accept: "application/json" } },
          data.timeoutMs,
        );
        if (result.status < 200 || result.status >= 300) {
          throw new HttpFail(errorFromBody(result.status, result.text), result.status);
        }
        return result;
      });
      const body = JSON.parse(value.text) as {
        agents?: Array<{ id?: string; name?: string; url?: string | null; model?: string | null }>;
      };
      const agents = (body.agents || [])
        .filter((agent) => agent.id && agent.name)
        .slice(0, 20)
        .map((agent) => ({
          id: String(agent.id),
          name: String(agent.name),
          url: agent.url ? String(agent.url) : null,
          model: agent.model ? String(agent.model) : null,
        }));
      return { ok: true, attempts, latencyMs: value.latencyMs, agents };
    } catch (error) {
      return {
        ok: false,
        error: error instanceof Error ? error.message : "Skydive could not be reached",
        attempts: data.retries + 1,
        latencyMs: Date.now() - started,
      };
    }
  });

function bytesToBase64(bytes: Uint8Array): string {
  let binary = "";
  const size = 0x8000;
  for (let index = 0; index < bytes.length; index += size) {
    binary += String.fromCharCode(...bytes.subarray(index, index + size));
  }
  return btoa(binary);
}

export const synthesizeSpeech = createServerFn({ method: "POST" })
  .validator((input: unknown) => parse(ttsSchema, input))
  .handler(async ({ data }): Promise<TtsResponse> => {
    const key = process.env.XAI_API_KEY?.trim() || "";
    if (!key) return { ok: false, error: "Cloud voice is unavailable." };
    if (!/^[a-zA-Z0-9_-]{1,40}$/.test(data.voice)) return { ok: false, error: "Unknown voice id." };
    let res: Response;
    try {
      res = await fetch("https://api.x.ai/v1/tts", {
        method: "POST",
        redirect: "manual",
        signal: AbortSignal.timeout(20000),
        headers: { "Content-Type": "application/json", Authorization: `Bearer ${key}` },
        body: JSON.stringify({ text: data.text, voice_id: data.voice }),
      });
    } catch (error) {
      const timedOut = error instanceof Error && (error.name === "TimeoutError" || error.name === "AbortError");
      return { ok: false, error: timedOut ? "Voice timed out." : "Cloud voice could not be reached." };
    }
    if (res.status >= 300 && res.status < 400) return { ok: false, error: "Voice endpoint redirected." };
    const bytes = new Uint8Array(await res.arrayBuffer());
    if (res.status < 200 || res.status >= 300) {
      const text = new TextDecoder().decode(bytes);
      return { ok: false, error: errorFromBody(res.status, text) };
    }
    const mime = (res.headers.get("content-type") || "audio/mpeg").split(";")[0]?.trim() || "audio/mpeg";
    if (mime.includes("json") || bytes.length < 32 || bytes.length > 1_500_000) {
      return { ok: false, error: "Cloud voice returned unusable audio." };
    }
    return { ok: true, mime, audioBase64: bytesToBase64(bytes) };
  });
