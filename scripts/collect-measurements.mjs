#!/usr/bin/env node

import { mkdir, readFile, readdir, stat, writeFile } from 'node:fs/promises';
import { join, resolve } from 'node:path';

const args = new Map();
process.argv.slice(2).forEach(arg => {
  const [key, value] = arg.split('=');
  args.set(key, value ?? 'true');
});

const inputDir = resolve(args.get('--input') ?? 'build/measurements');
const outputDir = resolve(args.get('--output') ?? 'build/dashboard/data');
const commit = args.get('--commit') ?? process.env.GITHUB_SHA ?? 'local';

const METHOD_SEGMENT = '/Unit Test Scenarios/Method Tests/';
const COMPONENT_SEGMENT = '/Unit Test Scenarios/Component Tests/';
const referenceRoot = resolve('Measurement Data');
let referenceIndexPromise = null;

function classifyScenario(path) {
  if (path.includes(METHOD_SEGMENT)) {
    return 'method-tests';
  }
  if (path.includes(COMPONENT_SEGMENT)) {
    return 'component-tests';
  }
  return 'end-to-end';
}

function slugify(name) {
  return name
    .replace(/\.js$/, '')
    .replace(/[^a-zA-Z0-9]+/g, '-')
    .replace(/-+/g, '-')
    .replace(/^-|-$/g, '')
    .toLowerCase();
}

async function exists(path) {
  try {
    await stat(path);
    return true;
  } catch {
    return false;
  }
}

async function walk(dir) {
  const entries = await readdir(dir, { withFileTypes: true });
  const folders = [];
  for (const entry of entries) {
    if (!entry.isDirectory()) {
      continue;
    }
    const runDir = join(dir, entry.name);
    const metadataPath = join(runDir, 'metadata.json');
    if (await exists(metadataPath)) {
      folders.push(runDir);
      continue;
    }
    folders.push(...await walk(runDir));
  }
  return folders;
}

async function parseMetadata(runDir) {
  const metadataPath = join(runDir, 'metadata.json');
  const raw = await readFile(metadataPath, 'utf8');
  return JSON.parse(raw);
}

async function parseK6(runDir) {
  const k6Path = join(runDir, 'k6-summary.json');
  if (!(await exists(k6Path))) {
    return null;
  }
  const raw = await readFile(k6Path, 'utf8');
  return JSON.parse(raw);
}

async function parseJoularCore(runDir) {
  const csvPath = join(runDir, 'joularcore.csv');
  if (!(await exists(csvPath))) {
    return null;
  }
  const raw = await readFile(csvPath, 'utf8');
  const lines = raw.trim().split(/\r?\n/);
  if (lines.length <= 1) {
    return null;
  }
  let totalProcessWatts = 0;
  let sampleCount = 0;
  let joules = 0;
  let prevTs = null;
  let sawNonZeroPower = false;
  for (let i = 1; i < lines.length; i += 1) {
    const cols = lines[i].split(',');
    if (cols.length < 6) {
      continue;
    }
    const ts = Number(cols[0]);
    const processWatts = Number(cols[5]);
    if (!Number.isFinite(processWatts)) {
      continue;
    }
    if (processWatts > 0) {
      sawNonZeroPower = true;
    }
    totalProcessWatts += processWatts;
    sampleCount += 1;
    const delta = prevTs ? Math.max(1, ts - prevTs) : 1;
    joules += processWatts * delta;
    prevTs = ts;
  }
  if (!sawNonZeroPower) {
    return null;
  }
  const meanWatts = sampleCount > 0 ? totalProcessWatts / sampleCount : 0;
  return { meanWatts, joules };
}

function extractScenarioPath(metadata) {
  if (!metadata) {
    return null;
  }
  const filePath = metadata.scenarioFile ?? metadata.scenarioPath ?? '';
  const normalized = filePath.replace(/\\/g, '/');
  const idx = normalized.indexOf('/scenarios/');
  if (idx >= 0) {
    return normalized.slice(idx + 1); // remove leading slash
  }
  return metadata.scenarioName ? `scenarios/${metadata.scenarioName}` : normalized;
}

function safeNumber(value) {
  return Number.isFinite(value) ? value : null;
}

function extractK6Metric(k6, key, percentile) {
  if (!k6) {
    return null;
  }
  const metric = k6.metrics?.[key];
  if (!metric) {
    return null;
  }
  if (percentile) {
    return metric[percentile] ?? null;
  }
  return metric.value ?? metric.avg ?? null;
}

async function main() {
  const hasInput = await exists(inputDir);
  if (!hasInput) {
    console.error(`No measurement directory at ${inputDir}`);
    process.exit(1);
  }
  const runFolders = await walk(inputDir);
  const catalog = [];
  for (const folder of runFolders) {
    const metadata = await parseMetadata(folder);
    const k6 = await parseK6(folder);
    const power = await parseJoularCore(folder);
    const scenarioPath = extractScenarioPath(metadata) ?? 'unknown';
    const scenarioSlug = slugify(scenarioPath);
    const category = classifyScenario(scenarioPath);
    const record = {
      commit,
      scenario: scenarioSlug,
      scenarioPath,
      category,
      startedAt: metadata?.startedAt ?? null,
      finishedAt: metadata?.finishedAt ?? null,
      iterations: metadata?.iterations ?? null,
      repetitions: metadata?.testRepetitions ?? metadata?.testRepetitionCount ?? null,
      meanWatts: safeNumber(power?.meanWatts ?? metadata?.meanWatts),
      joules: safeNumber(power?.joules ?? metadata?.joules),
      k6P95: safeNumber(extractK6Metric(k6, 'http_req_duration', 'p(95)')),
      k6P90: safeNumber(extractK6Metric(k6, 'http_req_duration', 'p(90)')),
      checksPassed: k6?.metrics?.checks?.passes ?? null,
      checksFailed: k6?.metrics?.checks?.fails ?? null,
      status: metadata?.error ? 'failed' : 'passed',
      runFolder: folder.replace(resolve('.') + '/', '')
    };
    catalog.push(record);
  }
  await mkdir(outputDir, { recursive: true });
  const catalogPath = join(outputDir, 'catalog.json');
  const commitPath = join(outputDir, `${commit}.json`);
  await writeFile(catalogPath, JSON.stringify(catalog, null, 2));
  await writeFile(commitPath, JSON.stringify({ commit, measurements: catalog }, null, 2));
  console.log(`Wrote ${catalog.length} records to ${catalogPath}`);
}

main().catch(err => {
  console.error(err);
  process.exit(1);
});
