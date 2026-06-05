#!/usr/bin/env node

import process from 'node:process';
import { appendFileSync } from 'node:fs';

const [owner, repo] = (process.env.GITHUB_REPOSITORY || '').split('/');
const token = process.env.GITHUB_TOKEN;
const apiUrl = process.env.GITHUB_API_URL || 'https://api.github.com';
const outputPath = process.env.GITHUB_OUTPUT;
const runId = Number(process.env.BASELINE_RUN_ID || '0');

if (!owner || !repo) {
  console.error('GITHUB_REPOSITORY must be set as owner/repo.');
  process.exit(1);
}

if (!token) {
  console.error('GITHUB_TOKEN must be set.');
  process.exit(1);
}

if (!outputPath) {
  console.error('GITHUB_OUTPUT must be set.');
  process.exit(1);
}

if (!Number.isFinite(runId) || runId <= 0) {
  console.error('BASELINE_RUN_ID must be a positive number.');
  process.exit(1);
}

const url = new URL(`${apiUrl}/repos/${owner}/${repo}/actions/runs/${runId}/artifacts`);
url.searchParams.set('per_page', '100');

const response = await fetch(url, {
  headers: {
    Accept: 'application/vnd.github+json',
    Authorization: `Bearer ${token}`,
    'User-Agent': 'energy-measurements-workflow'
  }
});

if (!response.ok) {
  const body = await response.text();
  console.error(`Failed to list workflow artifacts: ${response.status} ${response.statusText}`);
  console.error(body);
  process.exit(1);
}

const data = await response.json();
const match = data.artifacts?.find(artifact => artifact.name === 'dashboard-data');

if (!match) {
  appendFileSync(outputPath, 'has_dashboard=false\n');
  appendFileSync(outputPath, 'artifact_id=\n');
} else {
  appendFileSync(outputPath, 'has_dashboard=true\n');
  appendFileSync(outputPath, `artifact_id=${String(match.id)}\n`);
}
