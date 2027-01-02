import React, { useCallback, useEffect, useState } from 'react';
import {
  Activity, Bot, CircleHelp, Clock3, Cpu, Database, RefreshCw, Users, UserRound, Zap,
} from 'lucide-react';
import { adminApi, chatApi, metricsApi } from '../services/api';
import type { MetricsSnapshot, RuntimeMetric } from '../services/api';
import type { AdminWorkspaceActivityDto, ChatModelOptions } from '../types';
import { useAuthStore } from '../store/authStore';

const AI_OPERATION_METRIC = /^(gen_ai\.client\.operation(?:\.duration)?|spring\.ai\..*(operation|duration).*)$/;

interface SnapshotSample {
  collectedAt: string;
  operations: number;
  tokens: number;
  httpRequests: number;
}

function measurement(metric: RuntimeMetric, statistic: string): number {
  return metric.measurements.find((value) => value.statistic === statistic)?.value ?? 0;
}

function sumMeasurements(metrics: RuntimeMetric[], statistic: string): number {
  return metrics.reduce((total, metric) => total + measurement(metric, statistic), 0);
}

function formatNumber(value: number, maximumFractionDigits = 0): string {
  return new Intl.NumberFormat(undefined, { maximumFractionDigits }).format(value);
}

function formatTokens(value: number): string {
  if (value >= 1_000_000) return `${formatNumber(value / 1_000_000, 2)}M`;
  if (value >= 1_000) return `${formatNumber(value / 1_000, 1)}K`;
  return formatNumber(value);
}

function displayModelName(metricModel: string, models?: ChatModelOptions['models']): string {
  const normalizedModel = metricModel.trim().toLowerCase();
  const configuredModel = models?.find((model) =>
    [model.id, model.model, model.name].some((alias) => alias.trim().toLowerCase() === normalizedModel)
  );
  return configuredModel?.name ?? metricModel;
}

function toSnapshotSample(snapshot: MetricsSnapshot): SnapshotSample {
  const metrics = snapshot.metrics;
  const aiMetrics = metrics.filter((metric) => metric.name.startsWith('gen_ai.') || metric.name.startsWith('spring.ai.'));
  const tokens = aiMetrics.filter((metric) => metric.name.includes('token.usage'));
  const totalTokens = sumMeasurements(tokens.filter((metric) => metric.tags['gen_ai.token.type'] === 'total'), 'COUNT');
  const categorizedTokens = sumMeasurements(tokens.filter((metric) => metric.tags['gen_ai.token.type'] !== 'total'), 'COUNT');
  return {
    collectedAt: snapshot.collectedAt,
    operations: sumMeasurements(aiMetrics.filter((metric) => AI_OPERATION_METRIC.test(metric.name)), 'COUNT'),
    tokens: totalTokens || categorizedTokens,
    httpRequests: sumMeasurements(metrics.filter((metric) => metric.name === 'http.server.requests'), 'COUNT'),
  };
}

const MetricsView: React.FC = () => {
  const isAdmin = useAuthStore((state) => state.user?.role === 'ADMIN');
  const [snapshot, setSnapshot] = useState<MetricsSnapshot | null>(null);
  const [modelOptions, setModelOptions] = useState<ChatModelOptions | null>(null);
  const [modelsError, setModelsError] = useState<string | null>(null);
  const [workspaceActivity, setWorkspaceActivity] = useState<AdminWorkspaceActivityDto | null>(null);
  const [history, setHistory] = useState<SnapshotSample[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [isLoadingWorkspaceActivity, setIsLoadingWorkspaceActivity] = useState(true);
  const [workspaceActivityError, setWorkspaceActivityError] = useState<string | null>(null);

  const refresh = useCallback(async (showLoading = true) => {
    if (showLoading) setIsLoading(true);
    try {
      const response = await metricsApi.getSnapshot();
      if (!response.success || !response.data) {
        throw new Error(response.message || 'Metrics response was empty');
      }
      setError(null);
      setSnapshot(response.data);
      const sample = toSnapshotSample(response.data);
      setHistory((previous) => [...previous, sample].slice(-24));
    } catch (requestError) {
      console.error('Failed to fetch AI metrics', requestError);
      setError('Could not load AI metrics. Check that the backend is running and try again.');
    } finally {
      setIsLoading(false);
    }
  }, []);

  const refreshWorkspaceActivity = useCallback(async (showLoading = true) => {
    if (showLoading) setIsLoadingWorkspaceActivity(true);
    try {
      const response = await adminApi.getWorkspaceActivity();
      if (!response.success || !response.data) {
        throw new Error(response.message || 'Workspace activity response was empty');
      }
      setWorkspaceActivity(response.data);
      setWorkspaceActivityError(null);
    } catch (requestError) {
      console.error('Failed to fetch workspace activity', requestError);
      setWorkspaceActivityError('Could not load user and guest activity. Check your admin access and try again.');
    } finally {
      setIsLoadingWorkspaceActivity(false);
    }
  }, []);

  useEffect(() => {
    void Promise.resolve().then(() => refresh(false));
    const interval = window.setInterval(() => void refresh(false), 30_000);
    return () => window.clearInterval(interval);
  }, [refresh]);

  useEffect(() => {
    let active = true;
    void chatApi.getModels()
      .then((response) => {
        if (!response.success || !response.data) {
          throw new Error(response.message || 'Chat model response was empty');
        }
        if (active) {
          setModelOptions(response.data);
          setModelsError(null);
        }
      })
      .catch((requestError) => {
        console.error('Failed to fetch configured chat models', requestError);
        if (active) setModelsError('Could not load configured chat models.');
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!isAdmin) return;
    void Promise.resolve().then(() => refreshWorkspaceActivity(false));
    const interval = window.setInterval(() => void refreshWorkspaceActivity(false), 30_000);
    return () => window.clearInterval(interval);
  }, [isAdmin, refreshWorkspaceActivity]);

  const metrics = snapshot?.metrics ?? [];
  const aiMetrics = metrics.filter((metric) => metric.name.startsWith('gen_ai.') || metric.name.startsWith('spring.ai.'));
  const operationMetrics = aiMetrics.filter((metric) => AI_OPERATION_METRIC.test(metric.name));
  const tokenMetrics = aiMetrics.filter((metric) => metric.name.includes('token.usage'));
  const httpMetrics = metrics.filter((metric) => metric.name === 'http.server.requests');
  const requestCount = sumMeasurements(operationMetrics, 'COUNT');
  const elapsedSeconds = sumMeasurements(operationMetrics, 'TOTAL_TIME');
  const tokenUsage = ['input', 'output', 'total'].map((type) => ({
    type,
    count: sumMeasurements(tokenMetrics.filter((metric) => metric.tags['gen_ai.token.type'] === type), 'COUNT'),
  })).filter((usage) => usage.count > 0);
  const totalTokenCount = tokenUsage.find((usage) => usage.type === 'total')?.count
    ?? tokenUsage.filter((usage) => usage.type !== 'total').reduce((total, usage) => total + usage.count, 0);
  const httpCount = sumMeasurements(httpMetrics, 'COUNT');
  const averageLatencyMs = requestCount > 0 ? elapsedSeconds / requestCount * 1000 : null;
  const activitySamples = history.map((sample, index) => {
    if (index === 0) return 0;
    const previous = history[index - 1];
    return sample.operations >= previous.operations
      ? sample.operations - previous.operations
      : sample.operations;
  });
  const maxActivity = Math.max(...activitySamples, 1);
  const chartPoints = activitySamples
    .map((value, index) => `${(index / Math.max(activitySamples.length - 1, 1)) * 100},${92 - (value / maxActivity) * 82}`)
    .join(' ');
  const chartArea = `0,100 ${chartPoints} 100,100`;

  const modelUsageByName = new Map<string, number>();
  for (const metric of operationMetrics) {
    const metricModel = metric.tags['gen_ai.request.model']
      ?? metric.tags['gen_ai.response.model']
      ?? metric.tags.model
      ?? metric.tags['spring.ai.model']
      ?? 'Unspecified model';
    const modelName = displayModelName(metricModel, modelOptions?.models);
    modelUsageByName.set(modelName, (modelUsageByName.get(modelName) ?? 0) + measurement(metric, 'COUNT'));
  }
  const configuredModelNames = new Set(modelOptions?.models.map((model) => model.name) ?? []);
  const modelUsage = [
    ...(modelOptions?.models.map((model) => [model.name, modelUsageByName.get(model.name) ?? 0] as [string, number]) ?? []),
    ...[...modelUsageByName.entries()].filter(([model]) => !configuredModelNames.has(model)),
  ].sort((a, b) => b[1] - a[1]);

  const tokenUsageByName = new Map<string, { input: number; output: number; total: number }>();
  modelOptions?.models.forEach((model) => {
    tokenUsageByName.set(model.name, { input: 0, output: 0, total: 0 });
  });
  for (const metric of tokenMetrics) {
    const metricModel = metric.tags['gen_ai.request.model']
      ?? metric.tags['gen_ai.response.model']
      ?? metric.tags.model
      ?? metric.tags['spring.ai.model']
      ?? 'Unspecified model';
    const modelName = displayModelName(metricModel, modelOptions?.models);
    const tokenType = metric.tags['gen_ai.token.type'];
    if (tokenType !== 'input' && tokenType !== 'output' && tokenType !== 'total') continue;
    const usage = tokenUsageByName.get(modelName) ?? { input: 0, output: 0, total: 0 };
    usage[tokenType] += measurement(metric, 'COUNT');
    tokenUsageByName.set(modelName, usage);
  }
  const modelTokenUsage = [...tokenUsageByName.entries()]
    .map(([model, usage]) => ({
      model,
      ...usage,
      total: usage.total || usage.input + usage.output,
    }))
    .sort((a, b) => b.total - a.total);

  return (
    <div className="h-full overflow-y-auto bg-[#0b1120]">
      <div className="mx-auto max-w-[1440px] space-y-5 p-4 sm:p-6 lg:p-8">
        <header className="flex justify-start">
          <div className="flex flex-wrap items-center justify-start gap-2">
            <span className={`inline-flex w-fit items-center gap-2 rounded-lg border px-3 py-2 text-xs font-medium ${error ? 'border-red-400/20 bg-red-400/[0.07] text-red-200' : 'border-emerald-400/20 bg-emerald-400/[0.07] text-emerald-200'}`}>
              <span className={`h-1.5 w-1.5 rounded-full ${error ? 'bg-red-400' : 'bg-emerald-400'}`} />
              <Activity className="h-3.5 w-3.5" />
              {error ? 'Backend unavailable' : 'Live AI metrics'}
            </span>
            <button
              type="button"
              onClick={() => void refresh()}
              disabled={isLoading}
              className="inline-flex shrink-0 items-center gap-2 rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-xs font-medium text-slate-200 transition-colors hover:border-slate-600 disabled:cursor-wait disabled:opacity-60"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${isLoading ? 'animate-spin' : ''}`} />
              Refresh
            </button>
          </div>
        </header>

        {error && (
          <div role="alert" className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-400/20 bg-red-400/[0.06] px-4 py-3 text-sm text-red-200">
            <span>{error}</span>
            <button type="button" onClick={() => void refresh()} className="font-medium underline underline-offset-4">Retry</button>
          </div>
        )}

        <section aria-label="Key metrics" className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
          <MetricCard label="AI operations" value={isLoading && !snapshot ? 'Loading…' : formatNumber(requestCount)} icon={Zap} tone="blue" />
          <MetricCard label="Tokens observed" value={tokenMetrics.length ? formatTokens(totalTokenCount) : '—'} icon={Cpu} tone="violet" />
          <MetricCard label="Avg. model latency" value={averageLatencyMs == null ? '—' : `${formatNumber(averageLatencyMs, 1)} ms`} icon={Clock3} tone="cyan" />
          <MetricCard label="HTTP requests" value={formatNumber(httpCount)} icon={Activity} tone="emerald" />
        </section>

        {isAdmin && (
          <section aria-label="User and guest activity" className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h3 className="text-sm font-semibold text-slate-100">User and guest activity</h3>
                <p className="mt-1 text-xs text-slate-500">Chat and document counts by registered user and active guest session</p>
              </div>
              <button
                type="button"
                onClick={() => void refreshWorkspaceActivity()}
                disabled={isLoadingWorkspaceActivity}
                className="inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-xs font-medium text-slate-200 transition-colors hover:border-slate-600 disabled:cursor-wait disabled:opacity-60"
              >
                <RefreshCw className={`h-3.5 w-3.5 ${isLoadingWorkspaceActivity ? 'animate-spin' : ''}`} />
                Refresh users
              </button>
            </div>

            {workspaceActivityError && (
              <div role="alert" className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-red-400/20 bg-red-400/[0.06] px-4 py-3 text-sm text-red-200">
                <span>{workspaceActivityError}</span>
                <button type="button" onClick={() => void refreshWorkspaceActivity()} className="font-medium underline underline-offset-4">Retry</button>
              </div>
            )}

            <div className="grid grid-cols-1 gap-4 xl:grid-cols-2">
              <WorkspaceActivityTable
                title="Registered users"
                icon={Users}
                emptyMessage="No registered users found."
                loading={isLoadingWorkspaceActivity && !workspaceActivity}
                rows={workspaceActivity?.users.map((user) => ({
                  id: String(user.id),
                  name: user.username,
                  chatCount: user.chatCount,
                  documentCount: user.documentCount,
                })) ?? []}
              />
              <WorkspaceActivityTable
                title="Guest sessions"
                icon={UserRound}
                emptyMessage="No active guest sessions."
                loading={isLoadingWorkspaceActivity && !workspaceActivity}
                rows={workspaceActivity?.guestSessions.map((session) => ({
                  id: session.sessionRef,
                  name: `Guest · ${session.sessionRef}`,
                  chatCount: session.chatCount,
                  documentCount: session.documentCount,
                })) ?? []}
              />
            </div>
            <p className="text-[11px] leading-relaxed text-slate-500">
              Guest sessions are temporary and expire after 30 minutes of inactivity or when the backend restarts.
            </p>
          </section>
        )}

        <section className="rounded-2xl border border-slate-800/90 bg-slate-900/55 p-4 sm:p-5">
          <div className="mb-5 flex flex-wrap items-start justify-between gap-3">
            <div>
              <h3 className="text-sm font-semibold text-slate-100">AI request activity</h3>
              <p className="mt-1 text-xs text-slate-500">New AI operations between live snapshots · last 24 readings</p>
            </div>
            <span className="inline-flex items-center gap-1.5 rounded-lg border border-slate-800 bg-slate-950/70 px-2.5 py-1.5 text-[11px] text-slate-400">
              <span className="h-2 w-2 rounded-full bg-blue-400" />
              AI operations
            </span>
          </div>
          {history.length > 1 ? (
            <div className="relative h-48">
              <div className="absolute inset-0 flex flex-col justify-between pb-6" aria-hidden="true">
                {[maxActivity, Math.round(maxActivity / 2), 0].map((tick, index) => (
                  <div key={`${tick}-${index}`} className="flex items-center gap-3">
                    <span className="w-8 text-right text-[10px] tabular-nums text-slate-600">{formatNumber(tick)}</span>
                    <div className="h-px flex-1 border-t border-dashed border-slate-800" />
                  </div>
                ))}
              </div>
              <svg className="absolute inset-x-11 bottom-7 top-1 h-[calc(100%-2rem)] w-[calc(100%-3rem)] overflow-visible" viewBox="0 0 100 100" preserveAspectRatio="none" role="img" aria-label="AI operation count between recent metric snapshots">
                <defs>
                  <linearGradient id="live-activity-area" x1="0" x2="0" y1="0" y2="1">
                    <stop offset="0%" stopColor="#60a5fa" stopOpacity=".24" />
                    <stop offset="100%" stopColor="#60a5fa" stopOpacity="0" />
                  </linearGradient>
                </defs>
                <polygon points={chartArea} fill="url(#live-activity-area)" />
                <polyline points={chartPoints} fill="none" stroke="#60a5fa" strokeWidth="1.5" vectorEffect="non-scaling-stroke" strokeLinejoin="round" strokeLinecap="round" />
              </svg>
              <div className="absolute bottom-0 left-11 right-0 flex justify-between text-[10px] text-slate-600">
                <span>{new Date(history[0].collectedAt).toLocaleTimeString()}</span>
                <span>{new Date(history[history.length - 1].collectedAt).toLocaleTimeString()}</span>
              </div>
            </div>
          ) : (
            <EmptyState
              loading={isLoading}
              message={aiMetrics.length
                ? 'Waiting for another Micrometer snapshot to calculate the activity trend.'
                : 'No AI operation timers found yet. Generate a chat request to begin collecting data.'}
            />
          )}
        </section>

        <section className="grid grid-cols-1 gap-4 xl:grid-cols-[minmax(0,1fr)_minmax(300px,0.9fr)]">
          <div className="rounded-2xl border border-slate-800/90 bg-slate-900/55 p-4 sm:p-5">
            <div className="mb-5 flex items-start justify-between gap-3">
              <div>
                <h3 className="text-sm font-semibold text-slate-100">AI model operations</h3>
                <p className="mt-1 text-xs text-slate-500">Configured models are listed even before their first call</p>
              </div>
              <CircleHelp className="h-4 w-4 text-slate-500" aria-label="Usage counts come from AI operation timers; unused configured models show zero" />
            </div>
            {modelUsage.length ? (
              <div className="space-y-4">
                {modelUsage.map(([model, count]) => {
                  const maxCount = Math.max(...modelUsage.map(([, requests]) => requests), 1);
                  return (
                    <div key={model}>
                      <div className="mb-2 flex items-center justify-between gap-3">
                        <span className="flex min-w-0 items-center gap-2 truncate text-xs font-medium text-slate-200">
                          <Bot className="h-3.5 w-3.5 shrink-0 text-blue-400" />{model}
                        </span>
                        <span className="shrink-0 text-xs tabular-nums text-slate-400">{formatNumber(count)} calls</span>
                      </div>
                      <div className="h-1.5 overflow-hidden rounded-full bg-slate-800">
                        <div className="h-full rounded-full bg-blue-400" style={{ width: `${count / maxCount * 100}%` }} />
                      </div>
                    </div>
                  );
                })}
              </div>
            ) : (
              <EmptyState
                loading={isLoading}
                message={modelsError ?? 'No configured models or AI operation timers are available.'}
              />
            )}
          </div>

          <div className="rounded-2xl border border-slate-800/90 bg-slate-900/55 p-4 sm:p-5">
            <div className="mb-5 flex items-start justify-between gap-3">
              <div>
                <h3 className="text-sm font-semibold text-slate-100">Token usage by model</h3>
                <p className="mt-1 text-xs text-slate-500">Input, output, and total tokens for each model</p>
              </div>
              <Database className="h-4 w-4 text-slate-500" />
            </div>
            {modelTokenUsage.length ? (
              <div className="overflow-x-auto">
                <table className="w-full min-w-[360px] text-left text-xs">
                  <thead className="text-[10px] uppercase tracking-wider text-slate-500">
                    <tr>
                      <th scope="col" className="py-2 pr-3 font-semibold">Model</th>
                      <th scope="col" className="px-2 py-2 text-right font-semibold">Input</th>
                      <th scope="col" className="px-2 py-2 text-right font-semibold">Output</th>
                      <th scope="col" className="py-2 pl-2 text-right font-semibold">Total</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800/70">
                    {modelTokenUsage.map((usage) => (
                      <tr key={usage.model} className="text-slate-300">
                        <th scope="row" className="max-w-40 truncate py-3 pr-3 font-medium text-slate-100" title={usage.model}>
                          {usage.model}
                        </th>
                        <td className="px-2 py-3 text-right tabular-nums">{formatNumber(usage.input)}</td>
                        <td className="px-2 py-3 text-right tabular-nums">{formatNumber(usage.output)}</td>
                        <td className="py-3 pl-2 text-right font-medium tabular-nums text-white">{formatNumber(usage.total)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <EmptyState loading={isLoading} message="No AI token usage metrics reported." />
            )}
          </div>
        </section>

        <p className="flex items-start gap-2 pb-2 text-xs leading-relaxed text-slate-500">
          <Cpu className="mt-0.5 h-3.5 w-3.5 shrink-0 text-blue-400/70" />
          Counters are held in memory since application start; the activity trend is collected while this dashboard is open.
        </p>
      </div>
    </div>
  );
};

interface MetricCardProps {
  label: string;
  value: string;
  icon: React.ElementType;
  tone: 'blue' | 'violet' | 'cyan' | 'emerald';
}

const tones = {
  blue: { icon: 'bg-blue-400/10 text-blue-300', glow: 'from-blue-500/[0.07]' },
  violet: { icon: 'bg-violet-400/10 text-violet-300', glow: 'from-violet-500/[0.07]' },
  cyan: { icon: 'bg-cyan-400/10 text-cyan-300', glow: 'from-cyan-500/[0.07]' },
  emerald: { icon: 'bg-emerald-400/10 text-emerald-300', glow: 'from-emerald-500/[0.07]' },
};

const MetricCard: React.FC<MetricCardProps> = ({ label, value, icon: Icon, tone }) => (
  <article className={`rounded-2xl border border-slate-800/90 bg-gradient-to-br ${tones[tone].glow} to-slate-900/60 p-4 sm:p-5`}>
    <div className="flex items-center justify-between">
      <span className="text-xs font-medium text-slate-400">{label}</span>
      <span className={`flex h-8 w-8 items-center justify-center rounded-xl ${tones[tone].icon}`}>
        <Icon className="h-4 w-4" />
      </span>
    </div>
    <p className="mt-4 text-2xl font-semibold tracking-tight text-white sm:text-[28px]">{value}</p>
    <p className="mt-1 text-[10px] text-slate-600">Since application start</p>
  </article>
);

interface WorkspaceActivityRow {
  id: string;
  name: string;
  chatCount: number;
  documentCount: number;
}

const WorkspaceActivityTable: React.FC<{
  title: string;
  icon: React.ElementType;
  emptyMessage: string;
  loading: boolean;
  rows: WorkspaceActivityRow[];
}> = ({ title, icon: Icon, emptyMessage, loading, rows }) => (
  <article className="overflow-hidden rounded-2xl border border-slate-800/90 bg-slate-900/55">
    <div className="flex items-center gap-2 border-b border-slate-800/90 px-4 py-3">
      <Icon className="h-4 w-4 text-blue-300" />
      <h4 className="text-sm font-semibold text-slate-100">{title}</h4>
      {!loading && <span className="text-xs tabular-nums text-slate-500">({rows.length})</span>}
    </div>
    {loading ? (
      <div className="p-4">
        <EmptyState loading message="Loading activity…" />
      </div>
    ) : rows.length ? (
      <div className="overflow-x-auto">
        <table className="w-full text-left text-xs">
          <thead className="bg-slate-950/50 text-[10px] uppercase tracking-wider text-slate-500">
            <tr>
              <th scope="col" className="px-4 py-2.5 font-semibold">User / session</th>
              <th scope="col" className="px-4 py-2.5 text-right font-semibold">Chats</th>
              <th scope="col" className="px-4 py-2.5 text-right font-semibold">Documents</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-800/70">
            {rows.map((row) => (
              <tr key={row.id} className="text-slate-300">
                <th scope="row" className="max-w-48 truncate px-4 py-3 font-medium text-slate-100" title={row.name}>
                  {row.name}
                </th>
                <td className="px-4 py-3 text-right tabular-nums">{formatNumber(row.chatCount)}</td>
                <td className="px-4 py-3 text-right tabular-nums">{formatNumber(row.documentCount)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    ) : (
      <div className="p-4">
        <EmptyState loading={false} message={emptyMessage} />
      </div>
    )}
  </article>
);

const EmptyState: React.FC<{ loading: boolean; message: string }> = ({ loading, message }) => (
  <div className="flex min-h-28 flex-col items-center justify-center rounded-xl border border-dashed border-slate-800 px-4 text-center">
    {loading ? <RefreshCw className="mb-2 h-4 w-4 animate-spin text-blue-400" /> : <Database className="mb-2 h-4 w-4 text-slate-600" />}
    <p className="max-w-md text-xs leading-relaxed text-slate-500">{loading ? 'Loading metrics…' : message}</p>
  </div>
);

export default MetricsView;
