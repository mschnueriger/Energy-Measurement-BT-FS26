#!/usr/bin/env node

import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';

const args = new Map(
  process.argv.slice(2).map(arg => {
    const [key, value] = arg.split('=');
    return [key, value ?? ''];
  })
);

const currentPath = resolve(args.get('--current') ?? 'build/dashboard/data/catalog.json');
const baselinePath = resolve(args.get('--baseline') ?? 'build/baseline/catalog.json');
const thresholdsPath = resolve(args.get('--thresholds') ?? 'energy-thresholds.json');
const outputJson = resolve(args.get('--output-json') ?? 'build/dashboard/data/energy-diff.json');
const outputMarkdown = resolve(args.get('--output-md') ?? 'build/dashboard/data/energy-diff.md');

const metrics = ['meanWatts', 'joules', 'k6P95'];

function loadJson(path) {
  if (!existsSync(path)) {
    return null;
  }
  return JSON.parse(readFileSync(path, 'utf8'));
}

function slugify(input) {
  if (!input) return '';
  return input
    .replace(/\.js$/, '')
    .replace(/[^a-zA-Z0-9]+/g, '-')
    .replace(/-+/g, '-')
    .replace(/^-|-$/g, '')
    .toLowerCase();
}

function resolveCategory(entry) {
  return entry?.category ?? 'unknown';
}

function mergeThresholds(config, slug, category) {
  const defaults = (config?.defaults ?? {})[category] ?? {};
  const override = (config?.overrides ?? {})[slug] ?? {};
  const merged = {};
  for (const metric of metrics) {
    merged[metric] = {
      percent: override?.[metric]?.percent ?? defaults?.[metric]?.percent ?? null,
      absolute: override?.[metric]?.absolute ?? defaults?.[metric]?.absolute ?? null
    };
  }
  return merged;
}

function computeDelta(current, baseline) {
  if (typeof current !== 'number' || typeof baseline !== 'number') {
    return { delta: null, percent: null };
  }
  const delta = current - baseline;
  const percent = baseline !== 0 ? (delta / baseline) * 100 : null;
  return { delta, percent };
}

function evaluateMetric(metricName, values, limits) {
  const { current, baseline } = values;
  const { delta, percent } = computeDelta(current, baseline);
  if (delta === null) {
    return {
      current,
      baseline,
      delta,
      percentDelta: percent,
      breached: false
    };
  }
  let breached = false;
  if (delta > 0) {
    if (typeof limits?.absolute === 'number' && delta > limits.absolute) {
      breached = true;
    }
    if (typeof limits?.percent === 'number' && percent !== null && percent > limits.percent) {
      breached = true;
    }
  }
  return {
    current,
    baseline,
    delta,
    percentDelta: percent,
    breached
  };
}

function fmt(value, digits = 2, unit = '') {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return 'n/a';
  }
  const rounded = Number(value).toFixed(digits);
  return unit ? `${rounded} ${unit}` : rounded;
}

function fmtDelta(metric) {
  if (metric.delta === null) return 'n/a';
  const sign = metric.delta > 0 ? '+' : '';
  const percent = metric.percentDelta === null || Number.isNaN(metric.percentDelta)
    ? ''
    : ` (${metric.percentDelta > 0 ? '+' : ''}${metric.percentDelta.toFixed(1)}%)`;
  return `${sign}${metric.delta.toFixed(2)}${percent}`;
}

function ensureDir(path) {
  const dir = dirname(path);
  if (!existsSync(dir)) {
    mkdirSync(dir, { recursive: true });
  }
}

const currentCatalog = loadJson(currentPath) ?? [];
const baselineCatalog = loadJson(baselinePath) ?? [];
const thresholdsConfig = loadJson(thresholdsPath) ?? {};

const currentMap = new Map(currentCatalog.map(entry => [entry.scenario ?? slugify(entry.scenarioPath), entry]));
const baselineMap = new Map(baselineCatalog.map(entry => [entry.scenario ?? slugify(entry.scenarioPath), entry]));

const unionSlugs = new Set([...currentMap.keys(), ...baselineMap.keys()].filter(Boolean));

const statusEmoji = {
  pass: '✅',
  warn: '⚠️',
  fail: '❌'
};

const diff = [];

for (const slug of unionSlugs) {
  const current = currentMap.get(slug) ?? null;
  const baseline = baselineMap.get(slug) ?? null;
  const category = resolveCategory(current) || resolveCategory(baseline);
  const limits = mergeThresholds(thresholdsConfig, slug, category);
  const metricsEvaluation = {};
  let status = 'pass';
  let reason = '';

  if (!baseline) {
    status = 'warn';
    reason = 'baseline-missing';
  } else if (!current) {
    status = 'warn';
    reason = 'current-missing';
  }

  for (const metricName of metrics) {
    const values = {
      current: current?.[metricName] ?? null,
      baseline: baseline?.[metricName] ?? null
    };
    const metricResult = evaluateMetric(metricName, values, limits[metricName]);
    metricsEvaluation[metricName] = metricResult;
    if (status === 'pass' && metricResult.breached) {
      status = 'fail';
      reason = `${metricName}-regression`;
    }
  }

  diff.push({
    scenario: slug,
    category,
    status,
    reason,
    metrics: metricsEvaluation
  });
}

diff.sort((a, b) => a.scenario.localeCompare(b.scenario));

ensureDir(outputJson);
ensureDir(outputMarkdown);
writeFileSync(outputJson, JSON.stringify(diff, null, 2));

function metricsEvaluationRow(metric, unit) {
  return {
    baseline: fmt(metric?.baseline, 2, unit),
    current: fmt(metric?.current, 2, unit),
    delta: metric ? fmtDelta(metric) : 'n/a'
  };
}

const rows = diff.map(entry => {
  const watts = metricsEvaluationRow(entry.metrics.meanWatts, 'W');
  const joules = metricsEvaluationRow(entry.metrics.joules, 'J');
  const latency = metricsEvaluationRow(entry.metrics.k6P95, 'ms');
  return `| ${entry.scenario} | ${watts.baseline} | ${watts.current} | ${watts.delta} | ${joules.delta} | ${latency.delta} | ${statusEmoji[entry.status] || entry.status} |`;
});

const markdownSections = [];
markdownSections.push('### Energy diff vs baseline');
markdownSections.push('');
markdownSections.push('| Scenario | Baseline | Current | Δ Power | Δ Joules | Δ k6 P95 | Status |');
markdownSections.push('| --- | --- | --- | --- | --- | --- | --- |');
markdownSections.push(...rows);

writeFileSync(outputMarkdown, markdownSections.join('\n'));

console.log(`Compared ${diff.length} scenarios. Results written to ${outputJson}`);
