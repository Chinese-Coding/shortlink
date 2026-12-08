import { LINK_STATUS } from "../../api/types";
import { Badge } from "../../components/ui/Badge";

/** banned 表示所有者已被禁用：链接状态不变，但已经无法跳转 */
export function LinkStatusBadge({ status, banned }: { status?: number; banned?: boolean }) {
  return (
    <span className="inline-flex flex-wrap gap-1">
      {status === LINK_STATUS.TAKEN_DOWN ? (
        <Badge tone="red">管理员下架</Badge>
      ) : status === LINK_STATUS.RECYCLED ? (
        <Badge tone="amber">回收站</Badge>
      ) : banned ? null : (
        <Badge tone="green">启用</Badge>
      )}
      {banned ? <Badge tone="red">所有者已禁用</Badge> : null}
    </span>
  );
}
