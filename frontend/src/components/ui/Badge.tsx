import { cn } from "../../lib/cn";

type BadgeTone = "green" | "slate" | "red" | "amber" | "blue";

const tones: Record<BadgeTone, string> = {
  green: "bg-success-bg text-success",
  slate: "bg-subtle text-secondary",
  red: "bg-error-bg text-error",
  amber: "bg-warning-bg text-warning",
  blue: "bg-accent-bg text-accent-strong",
};

export function Badge({ tone = "slate", children }: { tone?: BadgeTone; children: React.ReactNode }) {
  return (
    <span className={cn("inline-flex rounded px-2 py-0.5 text-xs font-medium", tones[tone])}>{children}</span>
  );
}
