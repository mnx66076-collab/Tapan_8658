import { createFileRoute } from "@tanstack/react-router";
import { MikasaApp } from "@/components/mikasa-app";

export const Route = createFileRoute("/")({
  component: MikasaApp,
});
