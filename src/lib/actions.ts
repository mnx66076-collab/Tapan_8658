import { completeChat, probeSkydive } from "@/lib/ai.functions";
import { primeAudio, speakText, stopSpeaking } from "@/lib/audio";
import type { Command } from "@/lib/commands";
import { buildScreenContext } from "@/lib/screen";
import { stopSpeech } from "@/lib/speech";
import { useMikasa } from "@/lib/store";
import type { Message, Settings } from "@/lib/types";
import { newId } from "@/lib/utils";

function payloadFrom(settings: Settings, messages: Message[], extras: { maxTokens: number; screen: boolean }) {
  const state = useMikasa.getState();
  const agent = state.agents.find((item) => item.id === settings.skydiveAgentId);
  const history = messages.slice(-12);
  return {
    messages: history.map((message, index) => ({
      role: message.role,
      text: message.text,
      imageDataUrl: index === history.length - 1 ? message.imageDataUrl : null,
    })),
    mode: state.mode,
    model: settings.model,
    fallbackModel: settings.fallbackModel,
    provider: settings.provider,
    baseUrl: settings.baseUrl,
    apiKey: settings.provider === "custom" ? settings.apiKey : "",
    timeoutMs: settings.timeoutMs,
    retries: settings.retries,
    maxTokens: extras.maxTokens,
    screenContext: extras.screen && settings.accessibilityEnabled ? buildScreenContext(state.selected) : "",
    agentName: settings.skydiveEnabled && agent ? agent.name : "",
    agentModel: settings.skydiveEnabled && agent ? agent.model || "" : "",
    agentUrl: settings.skydiveEnabled && agent ? agent.url || "" : "",
  };
}

export async function refreshSkydive(): Promise<string> {
  const { settings, setSkydive, setAgents, pushLog, patchSettings } = useMikasa.getState();
  if (!settings.skydiveEnabled) {
    setSkydive({ state: "embedded", detail: "Embedded runtime", checkedAt: Date.now(), latencyMs: null });
    return "Embedded runtime";
  }
  if (!settings.skydiveKey.trim()) {
    setSkydive({ state: "offline", detail: "Add a Skydive key", checkedAt: Date.now(), latencyMs: null });
    pushLog("warn", "Skydive check skipped: no key");
    return "Add a Skydive key";
  }
  setSkydive({ state: "checking", detail: "Contacting Skydive", checkedAt: Date.now(), latencyMs: null });
  try {
    const result = await probeSkydive({
      data: {
        baseUrl: settings.skydiveBaseUrl,
        apiKey: settings.skydiveKey,
        timeoutMs: settings.timeoutMs,
        retries: settings.retries,
      },
    });
    if (!result.ok) {
      setSkydive({
        state: "offline",
        detail: result.error,
        checkedAt: Date.now(),
        latencyMs: result.latencyMs,
      });
      pushLog("error", `Skydive offline after ${result.attempts} attempt(s): ${result.error}`);
      return result.error;
    }
    setAgents(result.agents);
    if (settings.skydiveAgentId && !result.agents.some((agent) => agent.id === settings.skydiveAgentId)) {
      patchSettings({ skydiveAgentId: result.agents[0]?.id || "" });
    } else if (!settings.skydiveAgentId && result.agents[0]) {
      patchSettings({ skydiveAgentId: result.agents[0].id });
    }
    const detail = `${result.agents.length} agent${result.agents.length === 1 ? "" : "s"}`;
    setSkydive({ state: "online", detail, checkedAt: Date.now(), latencyMs: result.latencyMs });
    pushLog("info", `Skydive online · ${result.latencyMs}ms · ${result.attempts} attempt(s) · ${detail}`);
    return `Online · ${detail} · ${result.latencyMs}ms`;
  } catch (error) {
    const message = error instanceof Error ? error.message : "Skydive could not be reached";
    setSkydive({ state: "offline", detail: message, checkedAt: Date.now(), latencyMs: null });
    pushLog("error", message);
    return message;
  }
}

export async function submitTurn(text: string, imageDataUrl: string | null): Promise<{ ok: true; text: string } | { ok: false; error: string }> {
  const snap = useMikasa.getState();
  const trimmed = text.trim();
  if (snap.busy) return { ok: false, error: "Mikasa is still replying." };
  if (!trimmed && !imageDataUrl) return { ok: false, error: "Write a message first." };

  const userMessage: Message = {
    id: newId(),
    role: "user",
    text: trimmed,
    imageDataUrl,
    createdAt: Date.now(),
    meta: null,
  };
  useMikasa.setState({
    busy: true,
    messages: [...snap.messages, userMessage].slice(-40),
    draft: "",
    attachment: null,
    notice: null,
  });

  const mid = useMikasa.getState();
  if (
    mid.settings.skydiveEnabled &&
    (mid.skydive.state === "idle" || mid.skydive.state === "embedded" || !mid.skydive.checkedAt || Date.now() - mid.skydive.checkedAt > 60_000)
  ) {
    await refreshSkydive();
  }

  const current = useMikasa.getState();
  try {
    const result = await completeChat({
      data: payloadFrom(current.settings, current.messages, { maxTokens: 700, screen: true }),
    });
    if (!result.ok) {
      const fail: Message = {
        id: newId(),
        role: "assistant",
        text: result.error,
        imageDataUrl: null,
        createdAt: Date.now(),
        meta: result.attempts ? `${result.attempts} attempt(s)` : null,
      };
      useMikasa.getState().pushLog("error", result.error);
      useMikasa.setState((state) => ({ busy: false, messages: [...state.messages, fail].slice(-40) }));
      return { ok: false, error: result.error };
    }
    const via = useMikasa.getState().skydive.state === "online" ? "Skydive linked" : "Embedded";
    const meta = [
      result.model,
      `${result.latencyMs}ms`,
      `${result.attempts} attempt${result.attempts === 1 ? "" : "s"}`,
      result.usedFallback ? "fallback" : "",
      via,
    ]
      .filter(Boolean)
      .join(" · ");
    const reply: Message = {
      id: newId(),
      role: "assistant",
      text: result.text,
      imageDataUrl: null,
      createdAt: Date.now(),
      meta,
    };
    useMikasa.getState().pushLog("info", `Reply · ${meta}`);
    useMikasa.setState((state) => ({ busy: false, messages: [...state.messages, reply].slice(-40) }));
    return { ok: true, text: result.text };
  } catch (error) {
    const message = error instanceof Error ? error.message : "The request failed.";
    const fail: Message = {
      id: newId(),
      role: "assistant",
      text: message,
      imageDataUrl: null,
      createdAt: Date.now(),
      meta: null,
    };
    useMikasa.getState().pushLog("error", message);
    useMikasa.setState((state) => ({ busy: false, messages: [...state.messages, fail].slice(-40) }));
    return { ok: false, error: message };
  }
}

export async function testModel(): Promise<string> {
  const { settings, setBusy, pushLog, busy } = useMikasa.getState();
  if (busy) return "Wait for the current reply to finish.";
  setBusy(true);
  try {
    const result = await completeChat({
      data: payloadFrom(
        settings,
        [
          {
            id: "test",
            role: "user",
            text: "Reply with the single word OK.",
            imageDataUrl: null,
            createdAt: Date.now(),
            meta: null,
          },
        ],
        { maxTokens: 16, screen: false },
      ),
    });
    if (!result.ok) {
      pushLog("error", `Model test failed: ${result.error}`);
      return result.error;
    }
    const line = `Connected · ${result.model} · ${result.latencyMs}ms · ${result.attempts} attempt(s)${result.usedFallback ? " · fallback" : ""}`;
    pushLog("info", line);
    return line;
  } catch (error) {
    const message = error instanceof Error ? error.message : "Model test failed.";
    pushLog("error", message);
    return message;
  } finally {
    useMikasa.getState().setBusy(false);
  }
}

export async function speakReply(text: string): Promise<void> {
  const { settings, pushLog } = useMikasa.getState();
  try {
    const via = await speakText({
      text,
      provider: settings.ttsProvider,
      voice: settings.ttsVoice,
      deviceVoice: settings.deviceVoice,
      rate: settings.ttsRate,
    });
    pushLog("info", via === "cloud" ? "Spoke with cloud voice" : "Spoke with device voice");
  } catch (error) {
    const message = error instanceof Error ? error.message : "Speech failed.";
    pushLog("warn", message);
    useMikasa.getState().setNotice(message);
  }
}

export async function runCommand(command: Command, openCall: () => Promise<void>): Promise<void> {
  const state = useMikasa.getState();
  if (command.type === "settings") {
    stopSpeech();
    state.setView("settings");
    return;
  }
  if (command.type === "chat") {
    stopSpeech();
    stopSpeaking();
    state.setView("chat");
    return;
  }
  if (command.type === "back") {
    stopSpeech();
    stopSpeaking();
    state.setView("chat");
    return;
  }
  if (command.type === "end") {
    stopSpeech();
    stopSpeaking();
    state.setView("chat");
    state.setNotice("Call ended.");
    return;
  }
  if (command.type === "call") {
    await openCall();
    return;
  }
  if (command.type === "clear") {
    state.setMessages([]);
    state.setNotice("Chat cleared.");
    state.pushLog("info", "Chat cleared");
    return;
  }
  if (command.type === "mode") {
    state.setMode(command.mode);
    state.setNotice(
      command.mode === "code" ? "Code mode" : command.mode === "navigate" ? "Navigate mode" : "Talk mode",
    );
    return;
  }
  if (command.type === "inspect" || command.type === "uninspect" || command.type === "map") {
    if (!state.settings.accessibilityEnabled) {
      state.setNotice("Turn on Access in Settings first.");
      return;
    }
    state.setView("chat");
    if (command.type === "inspect") {
      state.setShowMap(false);
      state.setSelectMode(true);
    }
    if (command.type === "uninspect") {
      state.setSelectMode(false);
    }
    if (command.type === "map") {
      state.setSelectMode(false);
      state.setShowMap(true);
    }
    return;
  }
  if (command.type === "repeat") {
    const last = [...state.messages].reverse().find((message) => message.role === "assistant");
    if (!last) {
      state.setNotice("Nothing to repeat yet.");
      return;
    }
    primeAudio();
    await speakReply(last.text);
  }
}

export async function fileToImage(file: File): Promise<{ name: string; dataUrl: string }> {
  if (!file.type.startsWith("image/")) throw new Error("Choose an image.");
  const bitmap = await createImageBitmap(file);
  const maxEdge = 768;
  const scale = Math.min(1, maxEdge / Math.max(bitmap.width, bitmap.height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.max(1, Math.round(bitmap.width * scale));
  canvas.height = Math.max(1, Math.round(bitmap.height * scale));
  const context = canvas.getContext("2d");
  if (!context) throw new Error("Could not read that image.");
  context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
  bitmap.close();
  const dataUrl = canvas.toDataURL("image/jpeg", 0.72);
  if (dataUrl.length > 1_400_000) throw new Error("That image is still too large.");
  return { name: file.name || "Photo", dataUrl };
}
