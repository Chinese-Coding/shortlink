import { useQuery } from "@tanstack/react-query";
import { ArrowLeft } from "lucide-react";
import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { superApi } from "../../api/super";
import { PERMISSION } from "../../api/types";
import { Button, buttonClassName } from "../../components/ui/Button";
import { Card, CardContent } from "../../components/ui/Card";
import { EmptyState } from "../../components/ui/EmptyState";
import { QueryState } from "../../components/ui/QueryState";
import { dateRangeByDays } from "../../lib/date";
import { toAbsoluteShortUrl } from "../../lib/shortUrl";
import { AccessRecordsTable } from "../analytics/AccessRecordsTable";
import { DistributionCharts } from "../analytics/DistributionCharts";
import { StatsCards } from "../analytics/StatsCards";
import { TrendChart } from "../analytics/TrendChart";
import { RequirePermission } from "./RequirePermission";

const RANGES = [1, 7, 30, 90];

/** 超管查看任意短链接或分组的统计，入口在短链接审查和全站统计的热门链接 */
export function SuperStatsDetailPage() {
  return (
    <RequirePermission permission={PERMISSION.LINK_READ_ALL}>
      <SuperStatsDetailContent />
    </RequirePermission>
  );
}

function SuperStatsDetailContent() {
  const [searchParams] = useSearchParams();
  const fullShortUrl = searchParams.get("fullShortUrl") ?? "";
  const gid = searchParams.get("gid") ?? "";
  const username = searchParams.get("username") ?? "";
  const [days, setDays] = useState(7);
  const [recordsPage, setRecordsPage] = useState(1);
  const range = dateRangeByDays(days);
  const target = fullShortUrl ? "link" : gid ? "group" : null;

  const statsQuery = useQuery({
    queryKey: ["super-stats-detail", fullShortUrl, gid, range.startDate, range.endDate],
    enabled: target !== null,
    queryFn: () =>
      target === "link"
        ? superApi.getLinkStats(fullShortUrl, range.startDate, range.endDate)
        : superApi.getGroupStats(gid, range.startDate, range.endDate),
  });
  const recordsQuery = useQuery({
    queryKey: ["super-stats-records", fullShortUrl, gid, range.startDate, range.endDate, recordsPage],
    enabled: target !== null,
    queryFn: () =>
      target === "link"
        ? superApi.getLinkAccessRecords(fullShortUrl, range.startDate, range.endDate, recordsPage, 10)
        : superApi.getGroupAccessRecords(gid, range.startDate, range.endDate, recordsPage, 10),
  });

  const backTo = username
    ? `/dashboard/super/links?username=${encodeURIComponent(username)}`
    : "/dashboard/super/stats";
  const title = target === "link" ? toAbsoluteShortUrl(fullShortUrl) : `分组 ${gid}`;

  if (!target) return <EmptyState title="缺少要查看的短链接或分组" />;

  return (
    <div className="grid gap-6">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <Link to={backTo} className={buttonClassName("ghost", "-ml-3 mb-2 h-8")}>
            <ArrowLeft className="h-4 w-4" />
            {username ? "返回短链接审查" : "返回全站统计"}
          </Link>
          <h1 className="break-all text-2xl font-semibold text-slate-950">{title}</h1>
          <p className="mt-1 text-sm text-slate-500">
            {username ? `所有者：${username}` : "超级管理员视图，只读"}
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          {RANGES.map((value) => (
            <Button
              key={value}
              variant={value === days ? "primary" : "secondary"}
              onClick={() => {
                setDays(value);
                setRecordsPage(1);
              }}
            >
              {value === 1 ? "今天" : `${value} 天`}
            </Button>
          ))}
        </div>
      </div>
      {statsQuery.data ? (
        <>
          <StatsCards stats={statsQuery.data} />
          <TrendChart data={statsQuery.data.daily} />
          <DistributionCharts
            browserStats={statsQuery.data.browserStats}
            osStats={statsQuery.data.osStats}
            deviceStats={statsQuery.data.deviceStats}
            networkStats={statsQuery.data.networkStats}
            localeCnStats={statsQuery.data.localeCnStats}
            uvTypeStats={statsQuery.data.uvTypeStats}
            topIpStats={statsQuery.data.topIpStats}
          />
          <AccessRecordsTable page={recordsQuery.data} onPageChange={setRecordsPage} />
        </>
      ) : (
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
      )}
    </div>
  );
}
