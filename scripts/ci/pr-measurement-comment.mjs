#!/usr/bin/env node

import { existsSync, readFileSync, writeFileSync } from 'node:fs';

const args = new Map(
  process.argv.slice(2).map(arg => {
    const [key, value] = arg.split('=');
    return [key, value ?? ''];
  })
);

const catalogPath = args.get('--catalog') || 'build/dashboard/data/catalog.json';
const outputPath = args.get('--output') || 'pr-comment.md';
const limit = Number(args.get('--limit') || '15');
const commit = args.get('--commit') || process.env.GITHUB_SHA || 'unknown';

const fmt = (value, unit = '') => {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return 'n/a';
  }
  const num = typeof value === 'number' ? value : Number(value);
  if (!Number.isFinite(num)) {
    return 'n/a';
  }
  const rounded = Math.round(num * 10) / 10;
  return unit ? `${rounded} ${unit}` : `${rounded}`;
};

let body = '### ⚡ Energy measurements\n\nNo catalog data was generated for this run.';

if (existsSync(catalogPath)) {
  const catalog = JSON.parse(readFileSync(catalogPath, 'utf8'));
  if (Array.isArray(catalog) && catalog.length > 0) {
    const aggregate = new Map();
    for (const entry of catalog) {
      const key = entry.scenario || entry.scenarioPath || 'unknown';
      if (!aggregate.has(key)) {
        aggregate.set(key, {
          scenario: key,
          watts: [],
          joules: [],
          p95: [],
          count: 0,
          failing: 0
        });
      }
      const bucket = aggregate.get(key);
      bucket.count += 1;
      if (entry.status !== 'passed') {
        bucket.failing += 1;
      }
      const maybePush = (arr, value) => {
        if (value === null || value === undefined) {
          return;
        }
        const num = Number(value);
        if (Number.isFinite(num)) {
          arr.push(num);
        }
      };
      maybePush(bucket.watts, entry.meanWatts);
      maybePush(bucket.joules, entry.joules);
      maybePush(bucket.p95, entry.k6P95);
    }
    const avg = values => {
      if (!values.length) {
        return null;
      }
      return values.reduce((sum, v) => sum + v, 0) / values.length;
    };
    const summary = Array.from(aggregate.values())
      .map(item => ({
        scenario: item.scenario,
        meanWatts: avg(item.watts),
        joules: avg(item.joules),
        k6P95: avg(item.p95),
        failing: item.failing,
        total: item.count
      }))
      .sort((a, b) => a.scenario.localeCompare(b.scenario));
    const totalScenarios = summary.length;
    const failingScenarios = summary.filter(item => item.failing > 0).length;
    const rows = summary.slice(0, limit).map(entry => {
      const status = entry.failing > 0 ? '❌' : '✅';
      const watts = fmt(entry.meanWatts, 'W');
      const joules = fmt(entry.joules, 'J');
      const p95 = fmt(entry.k6P95, 'ms');
      return `| ${entry.scenario} | ${watts} | ${joules} | ${p95} | ${status} |`;
    }).join('\n');
    body = [
      '### ⚡ Energy measurements',
      '',
      `Commit: \`${commit}\``,
      `Scenarios: **${totalScenarios}** · Failing: **${failingScenarios}**`,
      '',
      '| Scenario | Mean power | Joules | k6 P95 | Status |',
      '| --- | --- | --- | --- | --- |',
      rows,
      '',
      totalScenarios > limit ? `_Showing first ${limit} scenarios. See dashboard artifacts for full details._` : ''
    ].filter(Boolean).join('\n');
  }
}

writeFileSync(outputPath, body);
