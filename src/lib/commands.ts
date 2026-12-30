import type { AgentMode } from "@/lib/types";

export type Command =
  | { type: "settings" }
  | { type: "chat" }
  | { type: "back" }
  | { type: "call" }
  | { type: "end" }
  | { type: "clear" }
  | { type: "mode"; mode: AgentMode }
  | { type: "inspect" }
  | { type: "uninspect" }
  | { type: "map" }
  | { type: "repeat" };

const RULES: Array<[RegExp, Command]> = [
  [/^(open\s+)?settings$|^सेटिंग$/, { type: "settings" }],
  [/^(go\s+)?back$|^वापस$/, { type: "back" }],
  [/^(new|clear)\s+chat$/, { type: "clear" }],
  [/^(start\s+)?(live\s+)?call$|^कॉल$/, { type: "call" }],
  [/^(end|stop|hang up)( call)?$|^(कॉल )?बंद$/, { type: "end" }],
  [/^(talk|chat) mode$/, { type: "mode", mode: "talk" }],
  [/^code mode$/, { type: "mode", mode: "code" }],
  [/^(navigate|nav) mode$/, { type: "mode", mode: "navigate" }],
  [/^(inspect|select)$/, { type: "inspect" }],
  [/^(stop inspect|stop select)$/, { type: "uninspect" }],
  [/^(read screen|screen map|map)$/, { type: "map" }],
  [/^(repeat|read last|दोहराओ)$/, { type: "repeat" }],
  [/^(home|chat)$/, { type: "chat" }],
];

export function matchCommand(raw: string): Command | null {
  const text = raw
    .trim()
    .toLowerCase()
    .replace(/[?.!,]/g, "")
    .replace(/\s+/g, " ");
  if (!text || text.split(" ").length > 5) return null;
  for (const [rule, command] of RULES) {
    if (rule.test(text)) return command;
  }
  return null;
}
