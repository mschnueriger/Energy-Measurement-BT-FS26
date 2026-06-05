#!/usr/bin/env node

import process from 'node:process';
import { appendFileSync } from 'node:fs';

const [owner, repo] = (process.env.GITHUB_REPOSITORY || '').split('/');
const token = process.env.GITHUB_TOKEN;
const apiUrl = process.env.GITHUB_API_URL || 'https://api.github.com';
const baselineBranch = process.env.BASELINE_BRANCH || 'main';
const workflowId = process.env.WORKFLOW_ID || 'energy-measurements.yml';
const outputPath = process.env.GITHUB_OUTPUT;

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

const url = new URL(`${apiUrl}/repos/${owner}/${repo}/actions/workflows/${workflowId}/runs`);
url.searchParams.set('branch', baselineBranch);
url.searchParams.set('status', 'success');
url.searchParams.set('per_page', '1');

const response = await fetch(url, {
  headers: {
    Accept: 'application/vnd.github+json',
    Authorization: `Bearer ${token}`,
    'User-Agent': 'energy-measurements-workflow'
  }
});

if (!response.ok) {
  const body = await response.text();
  console.error(`Failed to list workflow runs: ${response.status} ${response.statusText}`);
  console.error(body);
  process.exit(1);
}

const data = await response.json();
const run = data.workflow_runs?.[0];

if (!run) {
  console.warn(`No successful baseline run found on ${baselineBranch}. Comparator will fall back to empty baseline.`);
  appendFileSync(outputPath, 'run_id=\n');
} else {
  console.log(`Using baseline run ${run.id} (${run.head_sha}) from ${baselineBranch}`);
  appendFileSync(outputPath, `run_id=${String(run.id)}\n`);
}
