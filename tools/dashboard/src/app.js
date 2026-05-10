const statusEl = document.getElementById('status');
const categoryFilter = document.getElementById('category-filter');
const scenarioSearch = document.getElementById('scenario-search');
const tableBody = document.getElementById('table-body');
const rowTemplate = document.getElementById('row-template');
const statCount = document.getElementById('stat-count');
const statWatts = document.getElementById('stat-watts');
const statLatency = document.getElementById('stat-latency');

let records = [];

async function loadData() {
  try {
    const response = await fetch('data/catalog.json', { cache: 'no-store' });
    if (!response.ok) {
      throw new Error(`Failed to load catalog (${response.status})`);
    }
    records = await response.json();
    statusEl.textContent = `Loaded ${records.length} measurements`;
    populateFilters(records);
    render();
  } catch (error) {
    console.error(error);
    statusEl.textContent = 'Unable to load measurement catalog';
  }
}

function populateFilters(data) {
  const categories = Array.from(new Set(data.map(record => record.category))).sort();
  for (const category of categories) {
    const option = document.createElement('option');
    option.value = category;
    option.textContent = category;
    categoryFilter.appendChild(option);
  }
}

function formatNumber(value, digits = 1) {
  if (typeof value !== 'number' || Number.isNaN(value)) {
    return '—';
  }
  return value.toFixed(digits);
}

function formatStatus(record) {
  if (record.status === 'failed') {
    return { label: 'Failed', className: 'failed' };
  }
  return { label: 'Passed', className: 'passed' };
}

function renderStats(filtered) {
  statCount.textContent = filtered.length.toString();
  const watts = filtered.filter(r => typeof r.meanWatts === 'number');
  const avgWatts = watts.reduce((sum, r) => sum + r.meanWatts, 0) / (watts.length || 1);
  statWatts.textContent = formatNumber(avgWatts, 2);
  const latency = filtered.filter(r => typeof r.k6P95 === 'number');
  const avgLatency = latency.reduce((sum, r) => sum + r.k6P95, 0) / (latency.length || 1);
  statLatency.textContent = formatNumber(avgLatency, 1);
}

function renderTable(filtered) {
  tableBody.textContent = '';
  filtered
    .sort((a, b) => (a.scenarioPath || '').localeCompare(b.scenarioPath || ''))
    .forEach(record => {
      const fragment = rowTemplate.content.cloneNode(true);
      fragment.querySelector('.scenario').textContent = record.scenarioPath ?? record.scenario;
      fragment.querySelector('.category').textContent = record.category;
      fragment.querySelector('.watts').textContent = formatNumber(record.meanWatts, 2);
      fragment.querySelector('.joules').textContent = formatNumber(record.joules, 1);
      fragment.querySelector('.p95').textContent = formatNumber(record.k6P95, 1);
      const statusInfo = formatStatus(record);
      const statusCell = fragment.querySelector('.status');
      statusCell.textContent = statusInfo.label;
      statusCell.classList.add(statusInfo.className);
      tableBody.appendChild(fragment);
    });
}

function applyFilters() {
  const term = scenarioSearch.value.trim().toLowerCase();
  const category = categoryFilter.value;
  return records.filter(record => {
    const matchesCategory = category === 'all' || record.category === category;
    const matchesSearch = term.length === 0 || (record.scenarioPath ?? '').toLowerCase().includes(term);
    return matchesCategory && matchesSearch;
  });
}

function render() {
  const filtered = applyFilters();
  renderStats(filtered);
  renderTable(filtered);
}

categoryFilter.addEventListener('change', render);
scenarioSearch.addEventListener('input', render);

loadData();
