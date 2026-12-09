import { MutationCache, QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useState } from "react";
import { ToastProvider, useToast } from "../components/ui/Toast";
import { ConfirmProvider } from "../components/ui/Confirm";
import { errorMessage } from "../lib/error";
import { AuthProvider } from "../store/auth";

declare module "@tanstack/react-query" {
  interface Register {
    mutationMeta: {
      /** 页面自己在表单里展示错误时设为 true，避免和全局提示重复 */
      silentError?: boolean;
    };
  }
}

function QueryProvider({ children }: { children: React.ReactNode }) {
  const { notify } = useToast();
  const [queryClient] = useState(
    () =>
      new QueryClient({
        // 所有写操作失败统一弹出提示，页面不用每个 mutation 各写一遍 onError
        mutationCache: new MutationCache({
          onError: (error, _variables, _context, mutation) => {
            if (mutation.meta?.silentError) return;
            notify(errorMessage(error), "error");
          },
        }),
        defaultOptions: {
          queries: {
            refetchOnWindowFocus: false,
            retry: 1,
          },
        },
      }),
  );

  return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
}

export function AppProviders({ children }: { children: React.ReactNode }) {
  return (
    <ToastProvider>
      <QueryProvider>
        <ConfirmProvider>
          <AuthProvider>{children}</AuthProvider>
        </ConfirmProvider>
      </QueryProvider>
    </ToastProvider>
  );
}
