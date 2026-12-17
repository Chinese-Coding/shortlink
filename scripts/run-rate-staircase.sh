#!/usr/bin/env bash
# 固定请求率阶梯压测：逐档调用 run-benchmark.sh，并在每档运行期间采样容器资源与统计 Stream 积压。
# 用法：SHORT_URI=abc123 OUTPUT_ROOT=benchmark/results/2026-12-07-rate ./scripts/run-rate-staircase.sh create|redirect
set -euo pipefail

MODE="${1:?用法: $0 create|redirect}"
OUTPUT_ROOT="${OUTPUT_ROOT:-benchmark/results/$(date +%Y-%m-%d)-rate}"
THREADS="${THREADS:-100}"
DURATION_SECONDS="${DURATION_SECONDS:-30}"
RAMP_SECONDS="${RAMP_SECONDS:-10}"
COOLDOWN_SECONDS="${COOLDOWN_SECONDS:-10}"
REDIS_PASSWORD="${REDIS_PASSWORD:-YourStrongPassword}"
CONTAINERS=(shortlink-app shortlink-postgresql shortlink-redis)
STREAM_KEY="short-link:stats-stream"
STREAM_GROUP="short-link:stats-stream:only-group"

if [[ "${MODE}" == "create" ]]; then
  RATES="${RATES:-25 50 100 200 400 500 550}"
else
  RATES="${RATES:-100 250 500 750 900 1000 1100}"
fi

redis_cli() {
  docker exec shortlink-redis redis-cli --no-auth-warning -a "${REDIS_PASSWORD}" "$@"
}

# 每秒一行：时间戳,名称,CPU,内存,...（三个容器）
sample_resources() {
  local out="$1"
  while true; do
    local line
    line="$(docker stats --no-stream --format '{{.Name}},{{.CPUPerc}},{{.MemUsage}}' "${CONTAINERS[@]}" | paste -sd, -)"
    echo "$(date +%s),${line}" >>"${out}"
  done
}

# 每秒一行：时间戳,Stream 长度,消费组 pending 数,消费组 lag（已入队未投递的消息数）
sample_stream() {
  local out="$1"
  while true; do
    local len pending lag
    len="$(redis_cli XLEN "${STREAM_KEY}" 2>/dev/null || echo 0)"
    pending="$(redis_cli XPENDING "${STREAM_KEY}" "${STREAM_GROUP}" 2>/dev/null | head -1 || echo 0)"
    lag="$(redis_cli XINFO GROUPS "${STREAM_KEY}" 2>/dev/null | paste - - | awk '$1=="lag"{print $2}' || echo 0)"
    echo "$(date +%s),${len:-0},${pending:-0},${lag:-0}" >>"${out}"
    sleep 1
  done
}

mkdir -p "${OUTPUT_ROOT}"
for rate in ${RATES}; do
  run_id="rate-${MODE}-${rate}"
  run_dir="${OUTPUT_ROOT}/${run_id}"
  rm -rf "${run_dir}"
  mkdir -p "${run_dir}"
  echo "==> ${MODE} @ ${rate} req/s"
  sample_resources "${run_dir}/resources.csv" &
  res_pid=$!
  sample_stream "${run_dir}/stream.csv" &
  stream_pid=$!
  RUN_ID="${run_id}" RESULT_ROOT="${OUTPUT_ROOT}" THREADS="${THREADS}" TARGET_RPS="${rate}" \
    DURATION_SECONDS="${DURATION_SECONDS}" RAMP_SECONDS="${RAMP_SECONDS}" \
    ./scripts/run-benchmark.sh "${MODE}" >"${run_dir}/jmeter.log" 2>&1 || echo "第 ${rate} 档 JMeter 执行失败，见 ${run_dir}/jmeter.log"
  kill "${res_pid}" "${stream_pid}" 2>/dev/null || true
  wait "${res_pid}" "${stream_pid}" 2>/dev/null || true
  # 档位之间留出冷却时间，让令牌桶和统计消费回到空闲状态
  sleep "${COOLDOWN_SECONDS}"
done
echo "阶梯压测完成：${OUTPUT_ROOT}"
