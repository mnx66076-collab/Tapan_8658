import { useEffect, useState } from "react";
import { runCommand, speakReply, submitTurn } from "@/lib/actions";
import { primeAudio } from "@/lib/audio";
import { matchCommand } from "@/lib/commands";
import { readPermission, requestMicrophone } from "@/lib/permissions";
import { speechErrorIsFatal, speechSupported, startSpeech, stopSpeech } from "@/lib/speech";
import { useMikasa } from "@/lib/store";
import { CallScreen } from "@/components/call-screen";
import { ChatScreen } from "@/components/chat-screen";
import { SettingsScreen } from "@/components/settings-screen";

export function MikasaApp() {
  const view = useMikasa((s) => s.view);
  const selectMode = useMikasa((s) => s.selectMode);
  const setSelectMode = useMikasa((s) => s.setSelectMode);
  const setSelected = useMikasa((s) => s.setSelected);
  const setPermission = useMikasa((s) => s.setPermission);
  const setNotice = useMikasa((s) => s.setNotice);
  const pushLog = useMikasa((s) => s.pushLog);
  const setView = useMikasa((s) => s.setView);
  const [listening, setListening] = useState(false);

  useEffect(() => {
    void useMikasa.persist.rehydrate().catch(() => undefined).then(() => {
      useMikasa.getState().setHydrated(true);
    });
    void (async () => {
      const microphone = await readPermission("microphone");
      const camera = await readPermission("camera");
      const notifications = await readPermission("notifications");
      const store = useMikasa.getState();
      if (microphone !== "unknown") store.setPermission("microphone", microphone);
      if (camera !== "unknown") store.setPermission("camera", camera);
      if (notifications !== "unknown") store.setPermission("notifications", notifications);
    })();
  }, []);

  useEffect(() => {
    if (!selectMode) return;
    const onClick = (event: MouseEvent) => {
      const target = event.target instanceof Element ? event.target.closest<HTMLElement>("[data-node]") : null;
      if (!target) return;
      event.preventDefault();
      event.stopPropagation();
      const id = target.dataset.node || "control";
      const label = target.getAttribute("aria-label") || target.innerText.replace(/\s+/g, " ").trim().slice(0, 72) || id;
      setSelected({ id, label });
      setSelectMode(false);
      setNotice(`Selected ${label}`);
    };
    window.addEventListener("click", onClick, true);
    return () => window.removeEventListener("click", onClick, true);
  }, [selectMode, setNotice, setSelectMode, setSelected]);

  async function openCall() {
    const result = await requestMicrophone();
    setPermission("microphone", result);
    if (result !== "granted") {
      const message = result === "unsupported" ? "This browser has no microphone." : "Microphone stays off until you allow it.";
      setNotice(message);
      pushLog("warn", message);
      return;
    }
    if (!speechSupported()) {
      setNotice("Voice input is not available in this browser. You can still type.");
      pushLog("warn", "Speech recognition unavailable");
      return;
    }
    primeAudio();
    stopSpeech();
    setListening(false);
    setView("call");
  }

  async function handleTranscript(text: string): Promise<boolean> {
    const command = matchCommand(text);
    if (!command) return false;
    await runCommand(command, openCall);
    return true;
  }

  function toggleMic() {
    if (listening) {
      stopSpeech();
      setListening(false);
      return;
    }
    void (async () => {
      const result = await requestMicrophone();
      setPermission("microphone", result);
      if (result !== "granted") {
        const message = result === "unsupported" ? "This browser has no microphone." : "Microphone stays off until you allow it.";
        setNotice(message);
        pushLog("warn", message);
        return;
      }
      primeAudio();
      const started = startSpeech(
        {
          onInterim: () => undefined,
          onFinal: (text) => {
            void (async () => {
              const handled = await handleTranscript(text);
              if (handled) return;
              const turn = await submitTurn(text, null);
              if (turn.ok && useMikasa.getState().settings.speakReplies) await speakReply(turn.text);
            })();
          },
          onEnd: () => setListening(false),
          onError: (message) => {
            setListening(false);
            setNotice(message);
            if (speechErrorIsFatal(message)) pushLog("warn", message);
          },
        },
        false,
      );
      setListening(started);
      if (!started) setNotice("Voice input is not available in this browser.");
    })();
  }

  return (
    <main className="mx-auto flex h-dvh max-w-lg flex-col bg-bg text-fg">
      {view === "settings" ? (
        <SettingsScreen />
      ) : view === "call" ? (
        <CallScreen onCommand={handleTranscript} />
      ) : (
        <ChatScreen listening={listening} onMic={toggleMic} onCall={() => void openCall()} />
      )}
    </main>
  );
}
