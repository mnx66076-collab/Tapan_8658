import { Mic, MicOff, PhoneOff } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { speakReply, submitTurn } from "@/lib/actions";
import { matchCommand } from "@/lib/commands";
import { speechErrorIsFatal, startSpeech, stopSpeech } from "@/lib/speech";
import { useMikasa } from "@/lib/store";
import { Button } from "@/components/ui";

export function CallScreen({ onCommand }: { onCommand: (text: string) => Promise<boolean> }) {
  const setView = useMikasa((s) => s.setView);
  const busy = useMikasa((s) => s.busy);
  const messages = useMikasa((s) => s.messages);
  const [phase, setPhase] = useState<"listening" | "thinking" | "speaking">("listening");
  const [line, setLine] = useState("Listening");
  const [muted, setMuted] = useState(false);
  const mutedRef = useRef(false);
  const phaseRef = useRef(phase);
  const alive = useRef(true);

  useEffect(() => {
    phaseRef.current = phase;
  }, [phase]);

  useEffect(() => {
    alive.current = true;
    const listen = () => {
      if (!alive.current || mutedRef.current) return;
      setPhase("listening");
      setLine("Listening");
      startSpeech(
        {
          onInterim: (text) => {
            if (alive.current) setLine(text);
          },
          onFinal: (text) => {
            void handleFinal(text);
          },
          onEnd: () => {
            if (!alive.current || mutedRef.current || phaseRef.current !== "listening") return;
            listen();
          },
          onError: (message) => {
            if (!alive.current) return;
            setLine(message);
            if (speechErrorIsFatal(message)) mutedRef.current = true;
          },
        },
        false,
      );
    };
    listen();
    return () => {
      alive.current = false;
      stopSpeech();
    };
    // The recognizer restarts itself; mounting once per call is intentional.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function handleFinal(text: string) {
    if (!alive.current) return;
    stopSpeech();
    setLine(text);
    const command = matchCommand(text);
    if (command) {
      if (command.type === "end" || command.type === "back" || command.type === "chat") {
        alive.current = false;
      }
      await onCommand(text);
      if (!alive.current || useMikasa.getState().view !== "call") return;
      setPhase("listening");
      restart();
      return;
    }
    setPhase("thinking");
    const result = await submitTurn(text, null);
    if (!alive.current || useMikasa.getState().view !== "call") return;
    if (result.ok) {
      setPhase("speaking");
      setLine(result.text);
      await speakReply(result.text);
    } else {
      setLine(result.error);
    }
    if (!alive.current || mutedRef.current || useMikasa.getState().view !== "call") return;
    setPhase("listening");
    restart();
  }

  function restart() {
    if (!alive.current || mutedRef.current) return;
    startSpeech(
      {
        onInterim: (text) => {
          if (alive.current) setLine(text);
        },
        onFinal: (text) => {
          void handleFinal(text);
        },
        onEnd: () => {
          if (!alive.current || mutedRef.current || phaseRef.current !== "listening") return;
          restart();
        },
        onError: (message) => {
          if (!alive.current) return;
          setLine(message);
          if (speechErrorIsFatal(message)) setMuted(true);
        },
      },
      false,
    );
  }

  function end() {
    alive.current = false;
    stopSpeech();
    setView("chat");
  }

  function toggleMute() {
    const next = !muted;
    setMuted(next);
    mutedRef.current = next;
    if (next) {
      stopSpeech();
      setLine("Muted");
      return;
    }
    setPhase("listening");
    restart();
  }

  const lastReply = [...messages].reverse().find((message) => message.role === "assistant");
  const phaseLabel = muted ? "Muted" : phase === "thinking" || busy ? "Thinking" : phase === "speaking" ? "Speaking" : "Listening";

  return (
    <div className="flex min-h-0 flex-1 flex-col px-6">
      <header className="safe-top flex items-center justify-between pt-4">
        <p className="text-sm text-muted">Live call</p>
        <p className="text-sm text-muted">{phaseLabel}</p>
      </header>
      <div className="flex flex-1 flex-col items-center justify-center gap-8 text-center">
        <img src="/favicon.svg" alt="" className="size-24 rounded-2xl" />
        <div className={phase === "listening" && !muted ? "wave flex h-12 items-end gap-1" : "bars flex h-12 items-end gap-1"}>
          <span />
          <span />
          <span />
          <span />
          <span />
        </div>
        <p className="max-w-xs text-lg text-fg">{line}</p>
        {lastReply && phase !== "listening" ? <p className="max-w-xs text-sm text-muted">{lastReply.text}</p> : null}
      </div>
      <div className="safe-bottom flex items-center justify-center gap-3 pb-4">
        <Button data-node="mute-call" aria-label={muted ? "Unmute" : "Mute"} size="icon" variant="soft" onClick={toggleMute}>
          {muted ? <MicOff /> : <Mic />}
        </Button>
        <Button data-node="end-call" variant="primary" size="md" onClick={end}>
          <PhoneOff className="size-4" />
          End
        </Button>
      </div>
    </div>
  );
}
