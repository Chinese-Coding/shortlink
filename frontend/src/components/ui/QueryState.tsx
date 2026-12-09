import { errorMessage } from "../../lib/error";
import { Button } from "./Button";
import { EmptyState } from "./EmptyState";

/** 列表的加载、失败、空数据三种状态，失败时可以重试，不再和“暂无数据”混在一起 */
export function QueryState({
  isLoading,
  error,
  onRetry,
  emptyText,
}: {
  isLoading: boolean;
  error: unknown;
  onRetry: () => void;
  emptyText: string;
}) {
  if (isLoading) return <EmptyState title="正在加载..." />;
  if (error) {
    return (
      <EmptyState
        title={`加载失败：${errorMessage(error, "网络请求失败")}`}
        action={
          <Button variant="secondary" onClick={onRetry}>
            重试
          </Button>
        }
      />
    );
  }
  return <EmptyState title={emptyText} />;
}
