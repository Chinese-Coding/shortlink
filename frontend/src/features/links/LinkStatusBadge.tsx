import { LINK_STATUS } from "../../api/types";
import { Badge } from "../../components/ui/Badge";

export function LinkStatusBadge({ status }: { status?: number }) {
  if (status === LINK_STATUS.TAKEN_DOWN) return <Badge tone="red">管理员下架</Badge>;
  if (status === LINK_STATUS.RECYCLED) return <Badge tone="amber">回收站</Badge>;
  return <Badge tone="green">启用</Badge>;
}
