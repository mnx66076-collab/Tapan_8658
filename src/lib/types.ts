export type AgentMode = "talk" | "code" | "navigate";
export type ProviderMode = "builtin" | "custom";
export type TtsProvider = "auto" | "cloud" | "device";
export type PermState = "unknown" | "granted" | "denied" | "unsupported";
export type AppView = "chat" | "settings" | "call";
export type SkydiveState = "embedded" | "idle" | "checking" | "online" | "offline";

export type Settings = {
  provider: ProviderMode;
  baseUrl: string;
  apiKey: string;
  model: string;
  fallbackModel: string;
  timeoutMs: number;
  retries: number;
  ttsProvider: TtsProvider;
  ttsVoice: string;
  deviceVoice: string;
  ttsRate: number;
  speakReplies: boolean;
  skydiveEnabled: boolean;
  skydiveBaseUrl: string;
  skydiveKey: string;
  skydiveAgentId: string;
  accessibilityEnabled: boolean;
};

export type Message = {
  id: string;
  role: "user" | "assistant";
  text: string;
  imageDataUrl: string | null;
  createdAt: number;
  meta: string | null;
};

export type LogItem = {
  id: string;
  at: number;
  level: "info" | "warn" | "error";
  message: string;
};

export type AgentInfo = {
  id: string;
  name: string;
  url: string | null;
  model: string | null;
};

export type SkydiveStatus = {
  state: SkydiveState;
  detail: string;
  checkedAt: number | null;
  latencyMs: number | null;
};

export type Permissions = {
  microphone: PermState;
  camera: PermState;
  notifications: PermState;
};

export type SelectedNode = {
  id: string;
  label: string;
};

export const MODEL_PRESETS = [
  { id: "grok-4.5", label: "Grok 4.5" },
  { id: "grok-4", label: "Grok 4" },
  { id: "grok-3", label: "Grok 3" },
] as const;

export const CLOUD_VOICES = ["eve", "ara", "rex", "sal", "leo"] as const;

export const DEFAULT_SETTINGS: Settings = {
  provider: "builtin",
  baseUrl: "https://api.x.ai/v1",
  apiKey: "",
  model: "grok-4.5",
  fallbackModel: "grok-4.5",
  timeoutMs: 12000,
  retries: 1,
  ttsProvider: "auto",
  ttsVoice: "eve",
  deviceVoice: "",
  ttsRate: 1,
  speakReplies: false,
  skydiveEnabled: false,
  skydiveBaseUrl: "https://api.skydive.com/v1",
  skydiveKey: "",
  skydiveAgentId: "",
  accessibilityEnabled: false,
};

export const DEFAULT_SKY: SkydiveStatus = {
  state: "embedded",
  detail: "Embedded runtime",
  checkedAt: null,
  latencyMs: null,
};

export const DEFAULT_PERMS: Permissions = {
  microphone: "unknown",
  camera: "unknown",
  notifications: "unknown",
};
