import { Camera, Mic, Send, Settings, X } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { fileToImage, speakReply, submitTurn } from "@/lib/actions";
import { readScreenNodes } from "@/lib/screen";
import { useMikasa } from "@/lib/store";
import type { AgentMode } from "@/lib/types";
import { formatClock } from "@/lib/utils";
import { Button, TextArea } from "@/components/ui";

const MODES: Array<{ id: AgentMode; label: string; detail: string }> = [
  { id: "talk", label: "Talk", detail: "Everyday answers" },
  { id: "code", label: "Code", detail: "Bugs and browser fixes" },
  { id: "navigate", label: "Navigate", detail: "Steps for this screen" },
];

export function ChatScreen({
  listening,
  onMic,
  onCall,
}: {
  listening: boolean;
  onMic: () => void;
  onCall: () => void;
}) {
  const messages = useMikasa((s) => s.messages);
  const draft = useMikasa((s) => s.draft);
  const setDraft = useMikasa((s) => s.setDraft);
  const attachment = useMikasa((s) => s.attachment);
  const setAttachment = useMikasa((s) => s.setAttachment);
  const busy = useMikasa((s) => s.busy);
  const mode = useMikasa((s) => s.mode);
  const setMode = useMikasa((s) => s.setMode);
  const skydive = useMikasa((s) => s.skydive);
  const setView = useMikasa((s) => s.setView);
  const notice = useMikasa((s) => s.notice);
  const setNotice = useMikasa((s) => s.setNotice);
  const settings = useMikasa((s) => s.settings);
  const selectMode = useMikasa((s) => s.selectMode);
  const setSelectMode = useMikasa((s) => s.setSelectMode);
  const selected = useMikasa((s) => s.selected);
  const setSelected = useMikasa((s) => s.setSelected);
  const showMap = useMikasa((s) => s.showMap);
  const setShowMap = useMikasa((s) => s.setShowMap);
  const pushLog = useMikasa((s) => s.pushLog);
  const speakReplies = settings.speakReplies;
  const fileRef = useRef<HTMLInputElement>(null);
  const scroller = useRef<HTMLDivElement>(null);
  const [menuOpen, setMenuOpen] = useState(false);
  const [nodes, setNodes] = useState<Array<{ id: string; label: string }>>([]);

  useEffect(() => {
    const node = scroller.current;
    if (!node) return;
    node.scrollTop = node.scrollHeight;
  }, [messages, busy]);

  useEffect(() => {
    if (!showMap) return;
    setNodes(readScreenNodes());
  }, [showMap, selectMode, selected]);

  useEffect(() => {
    document.querySelectorAll("[data-selected]").forEach((el) => el.removeAttribute("data-selected"));
    if (!selected) return;
    const match = document.querySelector<HTMLElement>(`[data-node="${CSS.escape(selected.id)}"]`);
    match?.setAttribute("data-selected", "true");
  }, [selected, showMap, menuOpen]);

  const statusTone =
    skydive.state === "online" ? "bg-ok" : skydive.state === "offline" ? "bg-accent" : skydive.state === "checking" ? "bg-warn" : "bg-muted";
  const statusLabel =
    skydive.state === "online"
      ? `Skydive · ${skydive.detail}`
      : skydive.state === "offline"
        ? "Skydive offline"
        : skydive.state === "checking"
          ? "Checking Skydive"
          : skydive.state === "idle"
            ? "Skydive not checked"
            : "Embedded";

  async function send(text: string) {
    const image = attachment?.dataUrl ?? null;
    const result = await submitTurn(text, image);
    if (result.ok && speakReplies) {
      await speakReply(result.text);
    }
  }

  async function onFile(file: File | undefined) {
    if (!file) return;
    try {
      setAttachment(await fileToImage(file));
      setNotice(null);
    } catch (error) {
      const message = error instanceof Error ? error.message : "Could not attach that image.";
      setNotice(message);
      pushLog("warn", message);
    }
  }

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <header className="safe-top flex items-center gap-3 border-b border-line px-4 pb-3 pt-3">
        <img src="/favicon.svg" alt="" className="size-11 rounded-lg" />
        <div className="min-w-0 flex-1">
          <h1 className="font-display text-xl leading-none tracking-tight text-fg">Mikasa</h1>
          <p className="mt-1 flex items-center gap-2 truncate text-xs text-muted">
            <span className={`size-1.5 shrink-0 rounded-full ${statusTone}`} />
            <span className="truncate">{statusLabel}</span>
          </p>
        </div>
        <Button data-node="mic" aria-label={listening ? "Stop voice" : "Voice command"} aria-pressed={listening} size="icon" onClick={onMic}>
          <Mic className={listening ? "text-accent" : undefined} />
        </Button>
        <Button data-node="camera" aria-label="Camera or attachment" size="icon" onClick={() => fileRef.current?.click()}>
          <Camera />
        </Button>
        <div className="relative">
          <Button
            data-node="mode"
            aria-label={`Mode ${mode}`}
            aria-expanded={menuOpen}
            size="sm"
            onClick={() => setMenuOpen((open) => !open)}
          >
            {mode === "talk" ? "Talk" : mode === "code" ? "Code" : "Nav"}
          </Button>
          {menuOpen ? (
            <div className="menu-in absolute right-0 z-20 mt-2 w-56 rounded-xl border border-line bg-elevated p-1">
              {MODES.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  data-node={`mode-${item.id}`}
                  className="flex w-full flex-col rounded-lg px-3 py-2 text-left hover:bg-subtle"
                  onClick={() => {
                    setMode(item.id);
                    setMenuOpen(false);
                  }}
                >
                  <span className="text-sm text-fg">{item.label}</span>
                  <span className="text-xs text-muted">{item.detail}</span>
                </button>
              ))}
              <button
                type="button"
                data-node="open-settings"
                className="flex w-full items-center gap-2 rounded-lg px-3 py-2 text-left text-sm text-fg hover:bg-subtle"
                onClick={() => {
                  setMenuOpen(false);
                  setView("settings");
                }}
              >
                <Settings className="size-4" />
                Settings
              </button>
            </div>
          ) : null}
        </div>
      </header>

      <input
        ref={fileRef}
        type="file"
        accept="image/*"
        capture="environment"
        className="hidden"
        onChange={(event) => {
          const file = event.target.files?.[0];
          event.target.value = "";
          void onFile(file);
        }}
      />

      {settings.accessibilityEnabled ? (
        <div className="flex items-center gap-2 border-b border-line px-4 py-2">
          <Button data-node="screen-map" size="sm" variant={showMap ? "soft" : "ghost"} onClick={() => setShowMap(!showMap)}>
            Map
          </Button>
          <Button
            data-node="select-control"
            size="sm"
            variant={selectMode ? "primary" : "ghost"}
            onClick={() => setSelectMode(!selectMode)}
          >
            {selectMode ? "Tap a control" : "Select"}
          </Button>
          {selected ? (
            <button
              type="button"
              className="truncate text-xs text-muted"
              onClick={() => setSelected(null)}
            >
              {selected.label}
            </button>
          ) : (
            <span className="truncate text-xs text-muted">Access on</span>
          )}
        </div>
      ) : null}

      {showMap ? (
        <div className="enter max-h-40 overflow-y-auto border-b border-line bg-elevated px-4 py-3">
          {nodes.length === 0 ? (
            <p className="text-sm text-muted">No controls on this screen yet.</p>
          ) : (
            <ul className="flex flex-col gap-1">
              {nodes.map((node) => (
                <li key={node.id}>
                  <button
                    type="button"
                    className="w-full truncate text-left text-sm text-fg"
                    onClick={() => {
                      setSelected(node);
                      setShowMap(false);
                    }}
                  >
                    {node.label}
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      ) : null}

      <div ref={scroller} className="min-h-0 flex-1 overflow-y-auto px-4 py-4" aria-live="polite">
        {messages.length === 0 ? (
          <div className="enter flex h-full flex-col justify-center gap-4">
            <p className="font-display text-3xl leading-none tracking-tight text-fg">Ask Mikasa.</p>
            <p className="max-w-xs text-sm text-muted">Chat, a voice command, or a live call. Nothing is sent until you do.</p>
            <div className="flex flex-col gap-2">
              {["What can you do here?", "Help me fix a bug in this screen", "How do I start a live call?"].map((prompt) => (
                <button
                  key={prompt}
                  type="button"
                  data-node={`prompt-${prompt.slice(0, 12)}`}
                  className="rounded-xl bg-elevated px-4 py-3 text-left text-sm text-fg"
                  onClick={() => void send(prompt)}
                >
                  {prompt}
                </button>
              ))}
            </div>
          </div>
        ) : (
          <div className="flex flex-col gap-4">
            {messages.map((message) =>
              message.role === "user" ? (
                <div key={message.id} className="enter ml-10 rounded-xl bg-subtle px-3 py-2">
                  {message.imageDataUrl ? (
                    <img src={message.imageDataUrl} alt="Attached" className="mb-2 max-h-40 w-full rounded-lg object-cover" />
                  ) : null}
                  {message.text ? <p className="whitespace-pre-wrap text-sm text-fg">{message.text}</p> : null}
                  <p className="mt-1 text-right text-xs text-muted">{formatClock(message.createdAt)}</p>
                </div>
              ) : (
                <div key={message.id} className="enter mr-8">
                  <p className="whitespace-pre-wrap text-sm text-fg">{message.text}</p>
                  {message.meta ? <p className="mt-1 text-xs text-muted">{message.meta}</p> : null}
                </div>
              ),
            )}
            {busy ? <p className="text-sm text-muted">Thinking</p> : null}
          </div>
        )}
      </div>

      <footer className="safe-bottom border-t border-line px-3 pt-2">
        {notice ? (
          <div className="mb-2 flex items-start justify-between gap-3 px-1">
            <p className="text-sm text-muted">{notice}</p>
            <button type="button" aria-label="Dismiss notice" onClick={() => setNotice(null)}>
              <X className="size-4 text-muted" />
            </button>
          </div>
        ) : null}
        {attachment ? (
          <div className="mb-2 flex items-center gap-2 px-1">
            <img src={attachment.dataUrl} alt="" className="size-12 rounded-md object-cover" />
            <p className="min-w-0 flex-1 truncate text-sm text-muted">{attachment.name}</p>
            <Button aria-label="Remove attachment" size="icon" onClick={() => setAttachment(null)}>
              <X />
            </Button>
          </div>
        ) : null}
        <div className="flex items-end gap-2 rounded-2xl bg-elevated p-2">
          <TextArea
            data-node="composer"
            aria-label="Message"
            rows={1}
            value={draft}
            placeholder={mode === "code" ? "Describe the bug" : "Message Mikasa"}
            onChange={(event) => setDraft(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter" && !event.shiftKey) {
                event.preventDefault();
                void send(draft);
              }
            }}
          />
          <Button data-node="live-call" variant="outline" size="md" onClick={onCall}>
            Live
          </Button>
          <Button
            data-node="send"
            aria-label="Send"
            variant="primary"
            size="icon"
            disabled={busy || (!draft.trim() && !attachment)}
            onClick={() => void send(draft)}
          >
            <Send />
          </Button>
        </div>
      </footer>
    </div>
  );
}
