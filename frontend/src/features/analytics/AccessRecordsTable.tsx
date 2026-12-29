import type { LinkStatsAccessRecordVO, PageResult } from "../../api/types";
import { Button } from "../../components/ui/Button";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/ui/Card";
import { EmptyState } from "../../components/ui/EmptyState";

type AccessRecordsTableProps = {
  page?: PageResult<LinkStatsAccessRecordVO>;
  onPageChange: (page: number) => void;
};

export function AccessRecordsTable({ page, onPageChange }: AccessRecordsTableProps) {
  const records = page?.records ?? [];

  return (
    <Card>
      <CardHeader>
        <CardTitle>访问记录</CardTitle>
      </CardHeader>
      <CardContent>
        {records.length ? (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[840px] text-left text-sm">
              <thead className="border-b border-divider text-muted">
                <tr>
                  <th className="py-3">时间</th>
                  <th className="py-3">IP</th>
                  <th className="py-3">地区</th>
                  <th className="py-3">设备</th>
                  <th className="py-3">浏览器</th>
                  <th className="py-3">访客</th>
                </tr>
              </thead>
              <tbody>
                {records.map((record, index) => (
                  <tr key={`${record.ip}-${record.createTime}-${index}`} className="border-b border-subtle">
                    <td className="py-3 text-secondary">{record.createTime}</td>
                    <td className="py-3 text-secondary">{record.ip}</td>
                    <td className="py-3 text-secondary">{record.locale}</td>
                    <td className="py-3 text-secondary">{record.device}</td>
                    <td className="py-3 text-secondary">{record.browser}</td>
                    <td className="py-3 text-secondary">{record.uvType}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <EmptyState title="暂无访问记录" />
        )}
        {page && page.pages > 1 ? (
          <div className="mt-4 flex items-center justify-between text-sm text-muted">
            <span>
              第 {page.current} / {page.pages} 页，共 {page.total} 条
            </span>
            <div className="flex gap-2">
              <Button
                variant="secondary"
                disabled={page.current <= 1}
                onClick={() => onPageChange(page.current - 1)}
              >
                上一页
              </Button>
              <Button
                variant="secondary"
                disabled={page.current >= page.pages}
                onClick={() => onPageChange(page.current + 1)}
              >
                下一页
              </Button>
            </div>
          </div>
        ) : null}
      </CardContent>
    </Card>
  );
}
