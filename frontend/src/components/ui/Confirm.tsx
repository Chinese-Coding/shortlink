import { createContext, useCallback, useContext, useRef, useState } from "react";
import { Button } from "./Button";
import { Dialog } from "./Dialog";
import { Textarea } from "./Textarea";

type ConfirmOptions = {
  title: string;
  message: React.ReactNode;
  confirmText?: string;
  danger?: boolean;
  /** 需要填写原因时传入占位文字，确认后返回填写的内容 */
  reasonPlaceholder?: string;
};

/** 取消返回 null，确认返回填写的原因（没有原因输入框时为空字符串） */
type ConfirmFn = (options: ConfirmOptions) => Promise<string | null>;

const ConfirmContext = createContext<ConfirmFn | null>(null);

export function ConfirmProvider({ children }: { children: React.ReactNode }) {
  const [options, setOptions] = useState<ConfirmOptions | null>(null);
  const [reason, setReason] = useState("");
  const resolver = useRef<((value: string | null) => void) | null>(null);

  const confirm = useCallback<ConfirmFn>((next) => {
    // 上一个确认框还没关时按取消处理，避免 Promise 永远不返回
    resolver.current?.(null);
    setReason("");
    setOptions(next);
    return new Promise((resolve) => {
      resolver.current = resolve;
    });
  }, []);

  function close(value: string | null) {
    resolver.current?.(value);
    resolver.current = null;
    setOptions(null);
  }

  return (
    <ConfirmContext.Provider value={confirm}>
      {children}
      <Dialog open={Boolean(options)} title={options?.title ?? ""} onClose={() => close(null)}>
        <div className="grid gap-4">
          <div className="text-sm text-slate-600">{options?.message}</div>
          {options?.reasonPlaceholder ? (
            <Textarea
              value={reason}
              onChange={(event) => setReason(event.target.value)}
              placeholder={options.reasonPlaceholder}
              maxLength={500}
            />
          ) : null}
          <div className="flex justify-end gap-2">
            <Button variant="secondary" onClick={() => close(null)}>
              取消
            </Button>
            <Button variant={options?.danger ? "danger" : "primary"} onClick={() => close(reason.trim())}>
              {options?.confirmText ?? "确认"}
            </Button>
          </div>
        </div>
      </Dialog>
    </ConfirmContext.Provider>
  );
}

export function useConfirm() {
  const context = useContext(ConfirmContext);
  if (!context) throw new Error("useConfirm must be used within ConfirmProvider");
  return context;
}
