import {
  CartesianGrid,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import type { LinkStatsDailyVO } from "../../api/types";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/ui/Card";
import { EmptyState } from "../../components/ui/EmptyState";

export function TrendChart({ data = [] }: { data?: LinkStatsDailyVO[] }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>访问趋势</CardTitle>
      </CardHeader>
      <CardContent>
        {data.length ? (
          <div className="h-72">
            <ResponsiveContainer width="100%" height="100%" initialDimension={{ width: 640, height: 288 }}>
              <LineChart data={data}>
                <CartesianGrid stroke="var(--color-divider)" strokeDasharray="3 3" />
                <XAxis stroke="var(--color-muted)" dataKey="date" />
                <YAxis stroke="var(--color-muted)" allowDecimals={false} />
                <Tooltip contentStyle={{ backgroundColor: "var(--color-surface)", borderColor: "var(--color-divider)" }} />
                <Line type="monotone" dataKey="pv" name="PV" stroke="var(--chart-1)" strokeWidth={2} />
                <Line type="monotone" dataKey="uv" name="UV" stroke="var(--chart-2)" strokeWidth={2} />
                <Line type="monotone" dataKey="uip" name="UIP" stroke="var(--chart-3)" strokeWidth={2} />
              </LineChart>
            </ResponsiveContainer>
          </div>
        ) : (
          <EmptyState title="暂无趋势数据" />
        )}
      </CardContent>
    </Card>
  );
}
