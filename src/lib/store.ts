import { create } from "zustand";
import { createJSONStorage, persist } from "zustand/middleware";
import {
  DEFAULT_PERMS,
  DEFAULT_SETTINGS,
  DEFAULT_SKY,
  type AgentInfo,
  type AgentMode,
  type AppView,
  type LogItem,
  type Message,
  type Permissions,
  type PermState,
  type SelectedNode,
  type Settings,
  type SkydiveStatus,
} from "@/lib/types";
import { newId, sanitizeLog } from "@/lib/utils";

type Attachment = { name: string; dataUrl: string };

type Store = {
  view: AppView;
  mode: AgentMode;
  messages: Message[];
  draft: string;
  attachment: Attachment | null;
  busy: boolean;
  notice: string | null;
  settings: Settings;
  logs: LogItem[];
  agents: AgentInfo[];
  skydive: SkydiveStatus;
  permissions: Permissions;
  selectMode: boolean;
  showMap: boolean;
  selected: SelectedNode | null;
  hydrated: boolean;
  setView: (view: AppView) => void;
  setMode: (mode: AgentMode) => void;
  setDraft: (draft: string) => void;
  setAttachment: (attachment: Attachment | null) => void;
  setBusy: (busy: boolean) => void;
  setNotice: (notice: string | null) => void;
  patchSettings: (patch: Partial<Settings>) => void;
  pushMessage: (message: Message) => void;
  setMessages: (messages: Message[]) => void;
  pushLog: (level: LogItem["level"], message: string) => void;
  clearLogs: () => void;
  setAgents: (agents: AgentInfo[]) => void;
  setSkydive: (skydive: SkydiveStatus) => void;
  setPermission: (key: keyof Permissions, value: PermState) => void;
  setSelectMode: (selectMode: boolean) => void;
  setShowMap: (showMap: boolean) => void;
  setSelected: (selected: SelectedNode | null) => void;
  setHydrated: (hydrated: boolean) => void;
  resetAll: () => void;
};

const memoryStorage = {
  getItem: () => null,
  setItem: () => {},
  removeItem: () => {},
};

export const useMikasa = create<Store>()(
  persist(
    (set) => ({
      view: "chat",
      mode: "talk",
      messages: [],
      draft: "",
      attachment: null,
      busy: false,
      notice: null,
      settings: DEFAULT_SETTINGS,
      logs: [],
      agents: [],
      skydive: DEFAULT_SKY,
      permissions: DEFAULT_PERMS,
      selectMode: false,
      showMap: false,
      selected: null,
      hydrated: false,
      setView: (view) => set({ view, selectMode: false, showMap: false }),
      setMode: (mode) => set({ mode }),
      setDraft: (draft) => set({ draft }),
      setAttachment: (attachment) => set({ attachment }),
      setBusy: (busy) => set({ busy }),
      setNotice: (notice) => set({ notice }),
      patchSettings: (patch) => set((s) => ({ settings: { ...s.settings, ...patch } })),
      pushMessage: (message) => set((s) => ({ messages: [...s.messages, message].slice(-40) })),
      setMessages: (messages) => set({ messages }),
      pushLog: (level, message) =>
        set((s) => ({
          logs: [
            ...s.logs,
            { id: newId(), at: Date.now(), level, message: sanitizeLog(message) },
          ].slice(-50),
        })),
      clearLogs: () => set({ logs: [] }),
      setAgents: (agents) => set({ agents }),
      setSkydive: (skydive) => set({ skydive }),
      setPermission: (key, value) => set((s) => ({ permissions: { ...s.permissions, [key]: value } })),
      setSelectMode: (selectMode) => set({ selectMode }),
      setShowMap: (showMap) => set({ showMap }),
      setSelected: (selected) => set({ selected }),
      setHydrated: (hydrated) => set({ hydrated }),
      resetAll: () =>
        set({
          view: "chat",
          mode: "talk",
          messages: [],
          draft: "",
          attachment: null,
          busy: false,
          notice: "App data cleared on this device.",
          settings: DEFAULT_SETTINGS,
          logs: [],
          agents: [],
          skydive: DEFAULT_SKY,
          permissions: DEFAULT_PERMS,
          selectMode: false,
          showMap: false,
          selected: null,
        }),
    }),
    {
      name: "mikasa-ai-v1",
      skipHydration: true,
      storage: createJSONStorage(() =>
        typeof window === "undefined" ? (memoryStorage as unknown as Storage) : localStorage,
      ),
      partialize: (s) => ({
        mode: s.mode,
        messages: s.messages.slice(-30).map((m) => ({ ...m, imageDataUrl: null })),
        draft: s.draft,
        settings: s.settings,
        logs: s.logs.slice(-40),
        agents: s.agents,
        skydive:
          s.skydive.state === "checking"
            ? { ...s.skydive, state: "idle" as const, detail: "Not checked yet" }
            : s.skydive,
        permissions: s.permissions,
      }),
    },
  ),
);
