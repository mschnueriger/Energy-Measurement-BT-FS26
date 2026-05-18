#!/usr/bin/env node

import { cp, mkdir, rm, stat } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';

const here = fileURLToPath(import.meta.url);
const scriptsDir = dirname(here);
const dashboardRoot = resolve(scriptsDir, '..');
const repoRoot = resolve(dashboardRoot, '..');
const srcDir = resolve(dashboardRoot, 'src');
const distDir = resolve(dashboardRoot, 'dist');
const defaultDataDir = resolve(repoRoot, 'build', 'dashboard', 'data');
const dataDir = resolve(process.env.DASHBOARD_DATA_DIR ?? defaultDataDir);

async function pathExists(path) {
  try {
    await stat(path);
    return true;
  } catch {
    return false;
  }
}

async function main() {
  await rm(distDir, { recursive: true, force: true });
  await mkdir(distDir, { recursive: true });
  await cp(srcDir, distDir, { recursive: true });
  if (await pathExists(dataDir)) {
    await mkdir(resolve(distDir, 'data'), { recursive: true });
    await cp(dataDir, resolve(distDir, 'data'), { recursive: true });
    console.log(`Copied dashboard data from ${dataDir}`);
  } else {
    console.warn(`No dashboard data found at ${dataDir}; shipped site will show placeholder copy.`);
  }
}

main().catch(err => {
  console.error(err);
  process.exit(1);
});
