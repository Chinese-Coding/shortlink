import { forwardRef } from "react";
import { cn } from "../../lib/cn";

export const Input = forwardRef<HTMLInputElement, React.InputHTMLAttributes<HTMLInputElement>>(
  ({ className, ...props }, ref) => (
    <input
      ref={ref}
      className={cn(
        "h-10 w-full rounded-md border border-divider bg-surface px-3 text-sm text-heading outline-none transition placeholder:text-faint focus:border-blue-500 focus:ring-2 focus:ring-accent-ring disabled:bg-canvas",
        className,
      )}
      {...props}
    />
  ),
);

Input.displayName = "Input";
