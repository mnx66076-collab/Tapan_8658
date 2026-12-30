import { ChevronLeft } from "lucide-react";
import { useEffect, useState } from "react";
import { refreshSkydive, testModel } from "@/lib/actions";
import { deviceVoices } from "@/lib/audio";
import { requestCamera, requestMicrophone, requestNotifications } from "@/lib/permissions";
import { useMikasa } from "@/lib/store";
import { CLOUD_VOICES, MODEL_PRESETS, type PermState, type TtsProvider } from "@/lib/types";
import { formatClock } from "@/lib/utils";
import { Button, Choice, FieldLabel, Panel, TextField, ToggleRow } from "@/components/ui";

const PERM_LABEL: Record<PermState, string> = {
  unknown: "Not asked",
  granted: "Allowed",
  denied: "Denied",
  unsupported: "Unavailable",
};

export function SettingsScreen() {
  const setView = useMikasa((s) => s.setView);
  const settings = useMikasa((s) => s.settings);
  const patchSettings = useMikasa((s) => s.patchSettings);
  const skydive = useMikasa((s) => s.skydive);
  const agents = useMikasa((s) => s.agents);
  const setSkydive = useMikasa((s) => s.setSkydive);
  const permissions = useMikasa((s) => s.permissions);
  const setPermission = useMikasa((s) => s.setPermission);
  const logs = useMikasa((s) => s.logs);
  const clearLogs = useMikasa((s) => s.clearLogs);
  const pushLog = useMikasa((s) => s.pushLog);
  const resetAll = useMikasa((s) => s.resetAll);
  const setNotice = useMikasa((s) => s.setNotice);
  const busy = useMikasa((s) => s.busy);
  const [showKey, setShowKey] = useState(false);
  const [showSky, setShowSky] = useState(false);
  const [modelNote, setModelNote] = useState("");
  const [skyNote, setSkyNote] = useState("");
  const [voices, setVoices] = useState<SpeechSynthesisVoice[]>([]);
  const [armReset, setArmReset] = useState(false);

  useEffect(() => {
    const load = () => setVoices(deviceVoices());
    load();
    window.speechSynthesis?.addEventListener("voiceschanged", load);
    return () => window.speechSynthesis?.removeEventListener("voiceschanged", load);
  }, []);

  async function allow(kind: "microphone" | "camera" | "notifications") {
    const result =
      kind === "microphone" ? await requestMicrophone() : kind === "camera" ? await requestCamera() : await requestNotifications();
    setPermission(kind, result);
    const label = kind === "microphone" ? "Microphone" : kind === "camera" ? "Camera" : "Notifications";
    if (result === "granted") pushLog("info", `${label} allowed`);
    else pushLog("warn", `${label} ${result === "denied" ? "denied" : "unavailable"}`);
  }

  async function copyLogs() {
    const text = logs
      .map((item) => `${new Date(item.at).toISOString()} ${item.level} ${item.message}`)
      .join("\n");
    try {
      await navigator.clipboard.writeText(text || "No diagnostics yet.");
      setNotice("Diagnostics copied.");
    } catch {
      setNotice("Could not copy diagnostics.");
    }
  }

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <header className="safe-top flex items-center gap-2 border-b border-line px-2 pb-3 pt-3">
        <Button data-node="settings-back" aria-label="Back to chat" size="icon" onClick={() => setView("chat")}>
          <ChevronLeft />
        </Button>
        <h1 className="font-display text-xl tracking-tight">Settings</h1>
      </header>
      <div className="safe-bottom min-h-0 flex-1 overflow-y-auto px-4 py-4">
        <div className="flex flex-col gap-4">
          <Panel title="Model">
            <div className="grid grid-cols-2 gap-2">
              <Choice
                node="provider-builtin"
                active={settings.provider === "builtin"}
                onClick={() => patchSettings({ provider: "builtin" })}
              >
                Built-in
              </Choice>
              <Choice
                node="provider-custom"
                active={settings.provider === "custom"}
                onClick={() => patchSettings({ provider: "custom" })}
              >
                Custom
              </Choice>
            </div>
            <div className="flex flex-wrap gap-2">
              {MODEL_PRESETS.map((model) => (
                <Choice
                  key={model.id}
                  node={`model-${model.id}`}
                  active={settings.model === model.id}
                  onClick={() => patchSettings({ model: model.id })}
                >
                  {model.label}
                </Choice>
              ))}
            </div>
            <div>
              <FieldLabel htmlFor="model-id">Model id</FieldLabel>
              <TextField
                id="model-id"
                data-node="model-id"
                value={settings.model}
                autoComplete="off"
                onChange={(event) => patchSettings({ model: event.target.value })}
              />
            </div>
            <div>
              <FieldLabel htmlFor="fallback-model">Fallback model</FieldLabel>
              <TextField
                id="fallback-model"
                data-node="fallback-model"
                value={settings.fallbackModel}
                autoComplete="off"
                onChange={(event) => patchSettings({ fallbackModel: event.target.value })}
              />
            </div>
            <p className="text-sm text-muted">If the chosen model fails, Mikasa tries the fallback once. Keys stay on this device.</p>
          </Panel>

          <Panel title="API">
            <div>
              <FieldLabel htmlFor="base-url">Endpoint</FieldLabel>
              <TextField
                id="base-url"
                data-node="base-url"
                value={settings.baseUrl}
                autoComplete="off"
                spellCheck={false}
                disabled={settings.provider !== "custom"}
                onChange={(event) => patchSettings({ baseUrl: event.target.value })}
              />
            </div>
            <div>
              <FieldLabel htmlFor="api-key">API key</FieldLabel>
              <TextField
                id="api-key"
                data-node="api-key"
                type={showKey ? "text" : "password"}
                value={settings.apiKey}
                autoComplete="off"
                spellCheck={false}
                disabled={settings.provider !== "custom"}
                placeholder={settings.provider === "custom" ? "Paste a key" : "Used only in custom mode"}
                onChange={(event) => patchSettings({ apiKey: event.target.value })}
              />
            </div>
            <div className="flex flex-wrap gap-2">
              <Button data-node="toggle-key" size="sm" variant="soft" onClick={() => setShowKey((value) => !value)}>
                {showKey ? "Hide key" : "Show key"}
              </Button>
              <Button
                data-node="test-model"
                size="sm"
                variant="primary"
                disabled={busy}
                onClick={() => {
                  setModelNote("Checking…");
                  void testModel().then(setModelNote);
                }}
              >
                Test connection
              </Button>
            </div>
            {modelNote ? <p className="text-sm text-muted">{modelNote}</p> : null}
            <div>
              <FieldLabel>Timeout</FieldLabel>
              <div className="grid grid-cols-3 gap-2">
                {[8000, 12000, 20000].map((timeoutMs) => (
                  <Choice
                    key={timeoutMs}
                    node={`timeout-${timeoutMs}`}
                    active={settings.timeoutMs === timeoutMs}
                    onClick={() => patchSettings({ timeoutMs })}
                  >
                    {timeoutMs / 1000}s
                  </Choice>
                ))}
              </div>
            </div>
            <div>
              <FieldLabel>Retries</FieldLabel>
              <div className="grid grid-cols-3 gap-2">
                {[0, 1, 2].map((retries) => (
                  <Choice
                    key={retries}
                    node={`retries-${retries}`}
                    active={settings.retries === retries}
                    onClick={() => patchSettings({ retries })}
                  >
                    {retries}
                  </Choice>
                ))}
              </div>
            </div>
          </Panel>

          <Panel title="Voice">
            <div className="grid grid-cols-3 gap-2">
              {(
                [
                  ["auto", "Auto"],
                  ["cloud", "Cloud"],
                  ["device", "Device"],
                ] as Array<[TtsProvider, string]>
              ).map(([id, label]) => (
                <Choice
                  key={id}
                  node={`tts-${id}`}
                  active={settings.ttsProvider === id}
                  onClick={() => patchSettings({ ttsProvider: id })}
                >
                  {label}
                </Choice>
              ))}
            </div>
            <p className="text-sm text-muted">Auto uses cloud speech, then the device voice. On Android that device voice is usually Google TTS.</p>
            <div>
              <FieldLabel htmlFor="cloud-voice">Cloud voice</FieldLabel>
              <select
                id="cloud-voice"
                data-node="cloud-voice"
                className="h-11 w-full rounded-lg border border-line bg-bg px-3 text-sm text-fg"
                value={settings.ttsVoice}
                onChange={(event) => patchSettings({ ttsVoice: event.target.value })}
              >
                {CLOUD_VOICES.map((voice) => (
                  <option key={voice} value={voice}>
                    {voice}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <FieldLabel htmlFor="device-voice">Device voice</FieldLabel>
              <select
                id="device-voice"
                data-node="device-voice"
                className="h-11 w-full rounded-lg border border-line bg-bg px-3 text-sm text-fg"
                value={settings.deviceVoice}
                onChange={(event) => patchSettings({ deviceVoice: event.target.value })}
              >
                <option value="">System default</option>
                {voices.map((voice) => (
                  <option key={`${voice.name}-${voice.lang}`} value={voice.name}>
                    {voice.name}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <FieldLabel>Speed</FieldLabel>
              <div className="grid grid-cols-3 gap-2">
                {[
                  [0.92, "Slow"],
                  [1, "Normal"],
                  [1.08, "Fast"],
                ].map(([rate, label]) => (
                  <Choice
                    key={label as string}
                    node={`rate-${label}`}
                    active={settings.ttsRate === rate}
                    onClick={() => patchSettings({ ttsRate: rate as number })}
                  >
                    {label as string}
                  </Choice>
                ))}
              </div>
            </div>
            <ToggleRow
              id="speak-replies"
              label="Speak replies"
              detail="Live calls always speak. This also speaks chat replies."
              checked={settings.speakReplies}
              onCheckedChange={(speakReplies) => patchSettings({ speakReplies })}
            />
          </Panel>

          <Panel title="Skydive">
            <ToggleRow
              id="skydive-enabled"
              label="Remote Skydive"
              detail="Lists agents and keeps a live connection status. Chat still uses the model above."
              checked={settings.skydiveEnabled}
              onCheckedChange={(skydiveEnabled) => {
                patchSettings({ skydiveEnabled });
                if (!skydiveEnabled) {
                  setSkydive({ state: "embedded", detail: "Embedded runtime", checkedAt: Date.now(), latencyMs: null });
                } else {
                  setSkydive({ state: "idle", detail: "Not checked yet", checkedAt: null, latencyMs: null });
                }
              }}
            />
            <div>
              <FieldLabel htmlFor="sky-url">Endpoint</FieldLabel>
              <TextField
                id="sky-url"
                data-node="skydive-url"
                value={settings.skydiveBaseUrl}
                autoComplete="off"
                spellCheck={false}
                onChange={(event) => patchSettings({ skydiveBaseUrl: event.target.value })}
              />
            </div>
            <div>
              <FieldLabel htmlFor="sky-key">Skydive key</FieldLabel>
              <TextField
                id="sky-key"
                data-node="skydive-key"
                type={showSky ? "text" : "password"}
                value={settings.skydiveKey}
                autoComplete="off"
                spellCheck={false}
                placeholder="sky_live_…"
                onChange={(event) => patchSettings({ skydiveKey: event.target.value })}
              />
            </div>
            <div className="flex flex-wrap gap-2">
              <Button data-node="toggle-sky-key" size="sm" variant="soft" onClick={() => setShowSky((value) => !value)}>
                {showSky ? "Hide key" : "Show key"}
              </Button>
              <Button
                data-node="test-skydive"
                size="sm"
                variant="primary"
                onClick={() => {
                  if (!settings.skydiveEnabled) patchSettings({ skydiveEnabled: true });
                  setSkyNote("Checking…");
                  void refreshSkydive().then(setSkyNote);
                }}
              >
                Test Skydive
              </Button>
            </div>
            <p className="text-sm text-muted">
              {skydive.state} · {skydive.detail}
              {skydive.latencyMs != null ? ` · ${skydive.latencyMs}ms` : ""}
            </p>
            {skyNote ? <p className="text-sm text-muted">{skyNote}</p> : null}
            {agents.length > 0 ? (
              <div className="flex flex-col gap-2">
                {agents.map((agent) => (
                  <Choice
                    key={agent.id}
                    node={`agent-${agent.id}`}
                    active={settings.skydiveAgentId === agent.id}
                    onClick={() => patchSettings({ skydiveAgentId: agent.id })}
                  >
                    {agent.name}
                  </Choice>
                ))}
              </div>
            ) : null}
          </Panel>

          <Panel title="Access">
            <ToggleRow
              id="access-enabled"
              label="Accessibility"
              detail="Inspect this app’s controls and attach one to your next message."
              checked={settings.accessibilityEnabled}
              onCheckedChange={(accessibilityEnabled) => patchSettings({ accessibilityEnabled })}
            />
            <ol className="flex list-decimal flex-col gap-2 pl-4 text-sm text-muted">
              <li>Turn the switch on. It does not request phone permissions by itself.</li>
              <li>Use Map to read the current screen, or Select and tap a control.</li>
              <li>Say “open settings”, “code mode”, or “start call”.</li>
              <li>Full-phone control needs an Android AccessibilityService. This preview only acts inside Mikasa, so a fresh open cannot force-close the browser.</li>
            </ol>
          </Panel>

          <Panel title="Permissions">
            {(
              [
                ["microphone", "Microphone"],
                ["camera", "Camera"],
                ["notifications", "Notifications"],
              ] as const
            ).map(([key, label]) => (
              <div key={key} className="flex items-center justify-between gap-3">
                <div>
                  <p className="text-sm text-fg">{label}</p>
                  <p className="text-xs text-muted">{PERM_LABEL[permissions[key]]}</p>
                </div>
                <Button data-node={`allow-${key}`} size="sm" variant="soft" onClick={() => void allow(key)}>
                  Allow
                </Button>
              </div>
            ))}
          </Panel>

          <Panel title="Diagnostics">
            <div className="flex flex-wrap gap-2">
              <Button data-node="copy-logs" size="sm" variant="soft" onClick={() => void copyLogs()}>
                Copy
              </Button>
              <Button data-node="clear-logs" size="sm" variant="soft" onClick={clearLogs}>
                Clear logs
              </Button>
              <Button
                data-node="reset-app"
                size="sm"
                variant={armReset ? "primary" : "outline"}
                onClick={() => {
                  if (!armReset) {
                    setArmReset(true);
                    return;
                  }
                  resetAll();
                  void useMikasa.persist.clearStorage();
                }}
              >
                {armReset ? "Confirm reset" : "Reset app"}
              </Button>
            </div>
            {logs.length === 0 ? (
              <p className="text-sm text-muted">No diagnostics yet. Tests and failures land here. Keys are never written.</p>
            ) : (
              <ul className="flex max-h-64 flex-col gap-2 overflow-y-auto">
                {logs
                  .slice()
                  .reverse()
                  .map((item) => (
                    <li key={item.id} className="text-sm">
                      <span className={item.level === "error" ? "text-accent" : "text-muted"}>
                        {formatClock(item.at)} {item.level}
                      </span>
                      <span className="text-fg"> {item.message}</span>
                    </li>
                  ))}
              </ul>
            )}
          </Panel>
        </div>
      </div>
    </div>
  );
}
