import type { SelectedNode } from "@/lib/types";

export type ScreenNode = { id: string; label: string };

export function readScreenNodes(): ScreenNode[] {
  if (typeof document === "undefined") return [];
  const nodes = Array.from(document.querySelectorAll<HTMLElement>("[data-node]"));
  return nodes.slice(0, 40).map((el) => {
    const id = el.dataset.node || "control";
    const label =
      el.getAttribute("aria-label") ||
      el.innerText?.replace(/\s+/g, " ").trim().slice(0, 72) ||
      id;
    return { id, label };
  });
}

export function buildScreenContext(selected: SelectedNode | null): string {
  const nodes = readScreenNodes();
  const lines = nodes.map((node, index) => `${index + 1}. ${node.id}: ${node.label}`);
  const picked = selected ? `Selected control: ${selected.id} — ${selected.label}` : "No control selected.";
  return [picked, lines.length ? "Visible controls:" : "No tagged controls.", ...lines].join("\n");
}
