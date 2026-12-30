type Rec = {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  start: () => void;
  abort: () => void;
  onresult: ((event: RecEvent) => void) | null;
  onerror: ((event: { error?: string }) => void) | null;
  onend: (() => void) | null;
};

type RecEvent = {
  resultIndex: number;
  results: ArrayLike<{ isFinal: boolean; 0: { transcript: string } }>;
};

type RecCtor = new () => Rec;

export type SpeechListener = {
  onInterim: (text: string) => void;
  onFinal: (text: string) => void;
  onEnd: () => void;
  onError: (message: string) => void;
};

function ctor(): RecCtor | null {
  if (typeof window === "undefined") return null;
  const host = window as unknown as {
    SpeechRecognition?: RecCtor;
    webkitSpeechRecognition?: RecCtor;
  };
  return host.SpeechRecognition || host.webkitSpeechRecognition || null;
}

export function speechSupported(): boolean {
  return ctor() !== null;
}

let current: Rec | null = null;
let stopRequested = false;

export function stopSpeech() {
  stopRequested = true;
  const rec = current;
  current = null;
  try {
    rec?.abort();
  } catch {
    /* already stopped */
  }
}

export function startSpeech(listener: SpeechListener, continuous: boolean): boolean {
  stopSpeech();
  const Speech = ctor();
  if (!Speech) {
    listener.onError("Voice input is not available in this browser.");
    return false;
  }
  const rec = new Speech();
  rec.lang = "en-IN";
  rec.continuous = continuous;
  rec.interimResults = true;
  rec.onresult = (event) => {
    let interim = "";
    let finalText = "";
    for (let index = event.resultIndex; index < event.results.length; index += 1) {
      const piece = event.results[index]?.[0]?.transcript ?? "";
      if (event.results[index]?.isFinal) finalText += piece;
      else interim += piece;
    }
    if (interim) listener.onInterim(interim.trim());
    if (finalText.trim()) listener.onFinal(finalText.trim());
  };
  rec.onerror = (event) => {
    const code = event.error || "unknown";
    if (code === "aborted" || code === "no-speech") return;
    const message =
      code === "not-allowed"
        ? "Microphone permission was denied."
        : code === "audio-capture"
          ? "No microphone was found."
          : code === "network"
            ? "Voice recognition needs a network connection."
            : "Voice input stopped.";
    listener.onError(message);
  };
  rec.onend = () => {
    if (current === rec) current = null;
    if (!stopRequested) listener.onEnd();
  };
  stopRequested = false;
  try {
    rec.start();
  } catch {
    listener.onError("Microphone is already in use.");
    return false;
  }
  current = rec;
  return true;
}

export function speechErrorIsFatal(message: string): boolean {
  return /denied|not available|already in use|No microphone/.test(message);
}
