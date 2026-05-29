#!/usr/bin/env node

import { execSync } from 'node:child_process';
import { resolve } from 'node:path';

const args = new Map();
process.argv.slice(2).forEach(arg => {
  const [key, value] = arg.split('=');
  args.set(key, value ?? '');
});

const globPattern = args.get('--glob') || '';

const METHOD_GLOB = 'scenarios/Unit Test Scenarios/Method Tests/';
const COMPONENT_GLOB = 'scenarios/Unit Test Scenarios/Component Tests/';

function globToRegex(pattern) {
  const escaped = pattern
    .replace(/[.+^${}()|[\]\\]/g, '\\$&')
    .replace(/\*\*/g, '::DOUBLE_STAR::')
    .replace(/\*/g, '[^/]*')
    .replace(/::DOUBLE_STAR::/g, '.*');
  return new RegExp(`^${escaped}$`, 'i');
}

const filterRegex = globPattern ? globToRegex(globPattern) : null;

function slugify(input) {
  return input
    .replace(/scenarios\//, '')
    .replace(/\.js$/, '')
    .replace(/[^a-zA-Z0-9]+/g, '-')
    .replace(/-+/g, '-')
    .replace(/^-|-$/g, '')
    .toLowerCase();
}

function classify(path) {
  if (path.includes(METHOD_GLOB)) {
    return { iterations: 50, repetitions: 3, category: 'method-tests' };
  }
  if (path.includes(COMPONENT_GLOB)) {
    return { iterations: 20, repetitions: 3, category: 'component-tests' };
  }
  return { iterations: 0, repetitions: 2, category: 'end-to-end' };
}

function listScenarioFiles() {
  const output = execSync(`git ls-files -- "scenarios/**/*.js"`, {
    encoding: 'utf8',
    cwd: resolve(process.cwd())
  });
  return output
    .split('\n')
    .map(line => line.trim())
    .filter(line => line.length > 0)
    .filter(line => !line.toLowerCase().includes('archive'))
    .filter(line => (filterRegex ? filterRegex.test(line) : true))
    .sort();
}

const scenarios = listScenarioFiles().map(path => {
  const { iterations, repetitions, category } = classify(path);
  return {
    path,
    iterations,
    repetitions,
    category,
    slug: slugify(path)
  };
});

process.stdout.write(JSON.stringify(scenarios));
