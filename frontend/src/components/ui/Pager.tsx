import { Button } from "./Button";

export function Pager({
  page,
  pages,
  total,
  onChange,
}: {
  page: number;
  pages?: number;
  total?: number;
  onChange: (page: number) => void;
}) {
  return (
    <div className="mt-4 flex items-center justify-between text-sm text-slate-500">
      <span>共 {total ?? 0} 条</span>
      <div className="flex gap-2">
        <Button variant="secondary" disabled={page <= 1} onClick={() => onChange(page - 1)}>
          上一页
        </Button>
        <Button variant="secondary" disabled={page >= (pages || 1)} onClick={() => onChange(page + 1)}>
          下一页
        </Button>
      </div>
    </div>
  );
}
