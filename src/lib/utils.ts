import { clsx, type ClassValue } from "clsx";
import { twMerge } from "tailwind-merge";

export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}

export function newId(): string {
  if (typeof crypto !== "undefined" && "randomUUID" in crypto) return crypto.randomUUID();
  return `id-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

export function sanitizeLog(message: string): string {
  return message
    .replace(/sky_live_[a-zA-Z0-9_-]+/g, "sky_live_…")
    .replace(/sk-[a-zA-Z0-9_-]{8,}/g, "sk-…")
    .replace(/Bearer\s+\S+/gi, "Bearer …")
    .slice(0, 240);
}

export function formatClock(ts: number): string {
  try {
    return new Intl.DateTimeFormat(undefined, { hour: "numeric", minute: "2-digit" }).format(ts);
  } catch {
    return "";
  }
}
