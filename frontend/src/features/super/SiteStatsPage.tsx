import { useQuery } from "@tanstack/react-query";
import { Activity, Link as LinkIcon, MousePointerClick, UsersRound } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { superApi } from "../../api/super";
import { PERMISSION, type SiteStatsVO } from "../../api/types";
import { Button } from "../../components/ui/Button";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/ui/Card";
import { QueryState } from "../../components/ui/QueryState";
import { dateRangeByDays } from "../../lib/date";
import { toAbsoluteShortUrl } from "../../lib/shortUrl";
import { DistributionCharts } from "../analytics/DistributionCharts";
import { TrendChart } from "../analytics/TrendChart";
import { RequirePermission } from "./RequirePermission";

const RANGES = [1, 7, 30, 90];

export function SiteStatsPage() {
  return (
    <RequirePermission permission={PERMISSION.LINK_READ_ALL}>
      <SiteStatsContent />
    </RequirePermission>
  );
}

function SiteStatsContent() {
  const [days, setDays] = useState(7);
  const range = dateRangeByDays(days);
  const statsQuery = useQuery({
    queryKey: ["super-site-stats", range.startDate, range.endDate],
    queryFn: () => superApi.getSiteStats(range.startDate, range.endDate),
  });
  const stats = statsQuery.data;

  const cards = [
    { label: "访问量 PV", value: stats?.pv, icon: MousePointerClick },
    { label: "独立访客 UV", value: stats?.uv, icon: UsersRound },
    { label: "有访问的短链接", value: stats?.activeLinks, icon: LinkIcon },
    { label: "注册用户", value: stats?.userCount, icon: Activity },
  ];

  return (
    <div className="grid gap-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold text-slate-950">全站统计</h1>
          <p className="mt-1 text-sm text-slate-500">
            全站所有短链接的访问情况，包含匿名创建、已回收和已下架的链接
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          {RANGES.map((value) => (
            <Button
              key={value}
              variant={value === days ? "primary" : "secondary"}
              onClick={() => setDays(value)}
            >
              {value === 1 ? "今天" : `${value} 天`}
            </Button>
          ))}
        </div>
      </div>

      {!stats ? (
        <Card>
          <CardContent>
            <QueryState
              isLoading={statsQuery.isLoading}
              error={statsQuery.error}
              onRetry={() => void statsQuery.refetch()}
              emptyText="暂无数据"
            />
          </CardContent>
        </Card>
      ) : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            {cards.map((item) => (
              <Card key={item.label}>
                <CardContent className="flex items-center justify-between">
                  <div>
                    <div className="text-sm text-slate-500">{item.label}</div>
                    <div className="mt-2 text-2xl font-semibold text-slate-950">
                      {(item.value ?? 0).toLocaleString()}
                    </div>
                  </div>
                  <item.icon className="h-6 w-6 text-blue-600" />
                </CardContent>
              </Card>
            ))}
          </div>
          <TrendChart data={stats.daily} />
          <div className="grid gap-4 xl:grid-cols-2">
            <TopLinksCard stats={stats} />
            <HourChart hourStats={stats.hourStats} />
          </div>
          <DistributionCharts
            browserStats={stats.browserStats}
            osStats={stats.osStats}
            deviceStats={stats.deviceStats}
            networkStats={stats.networkStats}
            localeCnStats={stats.localeCnStats}
          />
        </>
      )}
    </div>
  );
}

function TopLinksCard({ stats }: { stats: SiteStatsVO }) {
  return (
    <Card>
      <CardHeader>
        <CardTitle>热门短链接</CardTitle>
      </CardHeader>
      <CardContent>
        {stats.topLinks.length ? (
          <table className="w-full text-left text-sm">
            <thead className="border-b border-slate-200 text-slate-500">
              <tr>
                <th className="py-2">短链接</th>
                <th className="py-2">所有者</th>
                <th className="py-2 text-right">PV</th>
                <th className="py-2 text-right">UV</th>
              </tr>
            </thead>
            <tbody>
              {stats.topLinks.map((link) => (
                <tr key={link.fullShortUrl} className="border-b border-slate-100">
                  <td className="py-2">
                    <Link
                      className="block max-w-[220px] truncate text-blue-700 hover:underline"
                      to={`/dashboard/super/stats/detail?fullShortUrl=${encodeURIComponent(link.fullShortUrl)}`}
                      title="查看这条短链接的统计"
                    >
                      {toAbsoluteShortUrl(link.fullShortUrl)}
                    </Link>
                  </td>
                  <td className="py-2 text-slate-600">
                    {link.username === "public" ? "匿名创建" : link.username || "已删除"}
                  </td>
                  <td className="py-2 text-right text-slate-950">{link.pv.toLocaleString()}</td>
                  <td className="py-2 text-right text-slate-600">{link.uv.toLocaleString()}</td>
                </tr>
              ))}
            </tbody>
          </table>
        ) : (
          <p className="text-sm text-slate-500">暂无数据</p>
        )}
      </CardContent>
    </Card>
  );
}

function HourChart({ hourStats }: { hourStats: number[] }) {
  const data = hourStats.map((pv, hour) => ({ hour: `${hour}时`, pv }));
  return (
    <Card>
      <CardHeader>
        <CardTitle>24 小时分布</CardTitle>
      </CardHeader>
      <CardContent>
        <div className="h-72">
          <ResponsiveContainer width="100%" height="100%" initialDimension={{ width: 480, height: 288 }}>
            <BarChart data={data}>
              <CartesianGrid strokeDasharray="3 3" vertical={false} />
              <XAxis dataKey="hour" interval={2} />
              <YAxis allowDecimals={false} />
              <Tooltip />
              <Bar dataKey="pv" name="PV" fill="#2563eb" />
            </BarChart>
          </ResponsiveContainer>
        </div>
      </CardContent>
    </Card>
  );
}
