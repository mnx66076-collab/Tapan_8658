import { synthesizeSpeech } from "@/lib/ai.functions";
import type { TtsProvider } from "@/lib/types";

let player: HTMLAudioElement | null = null;

function getPlayer(): HTMLAudioElement | null {
  if (typeof window === "undefined") return null;
  if (!player) player = new Audio();
  return player;
}

export function primeAudio() {
  const audio = getPlayer();
  if (!audio) return;
  audio.src = "data:audio/wav;base64,UklGRiQAAABXQVZFZm10IBAAAAABAAEAQB8AAEAfAAABAAgAZGF0YQAAAAA=";
  void audio.play().then(() => audio.pause()).catch(() => undefined);
}

export function stopSpeaking() {
  const audio = getPlayer();
  if (audio) {
    audio.pause();
    audio.removeAttribute("src");
  }
  if (typeof window !== "undefined" && window.speechSynthesis) {
    window.speechSynthesis.cancel();
  }
}

function pickDeviceVoice(name: string): SpeechSynthesisVoice | null {
  if (typeof window === "undefined" || !window.speechSynthesis) return null;
  const voices = window.speechSynthesis.getVoices();
  if (name) {
    const exact = voices.find((voice) => voice.name === name);
    if (exact) return exact;
  }
  return (
    voices.find((voice) => /google/i.test(voice.name) && /en-IN|hi-IN|en-US/i.test(voice.lang)) ||
    voices.find((voice) => /google/i.test(voice.name)) ||
    voices.find((voice) => voice.lang.toLowerCase().startsWith("en")) ||
    voices[0] ||
    null
  );
}

export function deviceVoices(): SpeechSynthesisVoice[] {
  if (typeof window === "undefined" || !window.speechSynthesis) return [];
  return window.speechSynthesis.getVoices();
}

function speakDevice(text: string, voiceName: string, rate: number): Promise<void> {
  return new Promise((resolve, reject) => {
    if (typeof window === "undefined" || !window.speechSynthesis) {
      reject(new Error("Device speech is unavailable."));
      return;
    }
    window.speechSynthesis.cancel();
    const utterance = new SpeechSynthesisUtterance(text.slice(0, 800));
    utterance.rate = rate;
    const voice = pickDeviceVoice(voiceName);
    if (voice) utterance.voice = voice;
    utterance.onend = () => resolve();
    utterance.onerror = () => reject(new Error("Device speech failed."));
    window.speechSynthesis.speak(utterance);
  });
}

function playBase64(mime: string, audioBase64: string): Promise<void> {
  const audio = getPlayer();
  if (!audio) return Promise.reject(new Error("Playback is unavailable."));
  return new Promise((resolve, reject) => {
    audio.onended = () => resolve();
    audio.onerror = () => reject(new Error("Playback failed."));
    audio.src = `data:${mime};base64,${audioBase64}`;
    void audio.play().catch(() => reject(new Error("Playback was blocked.")));
  });
}

export async function speakText(options: {
  text: string;
  provider: TtsProvider;
  voice: string;
  deviceVoice: string;
  rate: number;
}): Promise<"cloud" | "device"> {
  const text = options.text.trim().slice(0, 500);
  if (!text) return "device";
  if (options.provider !== "device") {
    try {
      const result = await synthesizeSpeech({ data: { text, voice: options.voice || "eve" } });
      if (result.ok) {
        await playBase64(result.mime, result.audioBase64);
        return "cloud";
      }
      if (options.provider === "cloud") throw new Error(result.error);
    } catch (error) {
      if (options.provider === "cloud") throw error instanceof Error ? error : new Error("Cloud voice failed.");
    }
  }
  await speakDevice(text, options.deviceVoice, options.rate);
  return "device";
}
