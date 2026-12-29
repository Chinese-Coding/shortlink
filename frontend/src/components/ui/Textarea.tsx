import { forwardRef } from "react";
import { cn } from "../../lib/cn";

export const Textarea = forwardRef<
  HTMLTextAreaElement,
  React.TextareaHTMLAttributes<HTMLTextAreaElement>
>(({ className, ...props }, ref) => (
  <textarea
    ref={ref}
    className={cn(
      "min-h-24 w-full resize-y rounded-md border border-divider bg-surface px-3 py-2 text-sm text-heading outline-none transition placeholder:text-faint focus:border-blue-500 focus:ring-2 focus:ring-accent-ring disabled:bg-canvas",
      className,
    )}
    {...props}
  />
));

Textarea.displayName = "Textarea";
