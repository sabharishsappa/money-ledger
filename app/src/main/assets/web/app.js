/* MoneyLedger web: a desktop view of the ledger stored on the phone.
   Plain JavaScript, no build step: the phone serves these files as they are. */
'use strict';

const DAY = 86400000;
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
const MONTHS_LONG = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
const WEEKDAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const TYPE_LABEL = { INCOME: 'Income', EXPENSE: 'Expense', TRANSFER: 'Transfer' };

const state = {
  appName: 'MoneyLedger',
  boot: null,
  view: 'transactions',
  year: 0,
  month: 0,
  query: '',
  typeFilter: 'ALL',
  txData: null,
  reportType: 'EXPENSE',
  reports: null,
  monthly: null,
  openCategories: new Set(),
  collapsed: new Set(),
  online: true,
  loading: false,
  range: 'month',          // month | year | all | custom
  customFrom: null,
  customTo: null,
  filterAccount: '',
  filterCategory: '',
  filterTag: '',
  filterLedger: '',
  backTo: null,
  txView: 'daily',         // daily | calendar | monthly | note
  noteOpen: new Set(),           // { view, label } after opening entries from another page
  catType: 'EXPENSE',
  budgets: null,
  statement: null,         // { accountId, data }
  editMode: false,
  reportTab: 'stats',      // stats | insights | networth | income | expense | details
  reportTx: null,
  netWorth: null,
  netWorthMode: 'monthly',
  netWorthIndex: null,
  analyticsOpen: new Set(),
  detailTags: new Set(),
  detailType: 'ALL',
  detailGroup: 'month',
  detailNewest: true,
  detailOpen: new Set(),
  txNewest: pref('ml-tx-order', 'new') !== 'old',
  reportSort: pref('ml-report-sort', 'amount'),
};

const VIEWS = ['transactions', 'accounts', 'categories', 'budgets', 'reports', 'data'];

/* ---------------------------------------------------------------- Saved choices (this browser only) */

// Which details show on each entry. Saved in this browser; the phone keeps its own.
const FIELD_DEFS = [
  ['avatar', 'Icon'],
  ['type', 'Type label'],
  ['tagging', 'Tagging'],
  ['account', 'Account'],
  ['subgroup', 'Sub-group'],
  ['ledger', 'Ledger'],
  ['note2', 'Note 2'],
  ['description', 'Description'],
  ['repeat', 'Repeat'],
  ['fee', 'Transfer fee'],
  ['date', 'Date on entry lists'],
  ['balance', 'Running balance (report)'],
];
const FIELD_DEFAULTS = { avatar: true, type: true, tagging: true, account: true, subgroup: true, ledger: true, note2: false, description: false, repeat: true, fee: true, date: true, balance: true };

function loadFields() {
  try { return { ...FIELD_DEFAULTS, ...JSON.parse(localStorage.getItem('ml-fields') || '{}') }; } catch (_) { return { ...FIELD_DEFAULTS }; }
}
let fields = loadFields();
const show = (key) => fields[key] !== false;

// Order of rows in reports: largest amount first, smallest first, A to Z, or the order set on the
// Accounts and Income & Expenses pages ("Your order").
const REPORT_SORTS = [['amount', 'Largest first'], ['amount-asc', 'Smallest first'], ['name', 'A to Z'], ['custom', 'Your order']];
function pref(key, fallback) { return localStorage.getItem(key) || fallback; }

/* ---------------------------------------------------------------- Utilities */

const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));

function esc(value) {
  return String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function safeColor(hex, fallback = '#8C7BFF') {
  return /^#[0-9a-fA-F]{6}$/.test(hex || '') ? hex : fallback;
}

let numberFormat = new Intl.NumberFormat('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
// A real minus sign lines up with the digits; a hyphen looks like a dash.
function money(n) { return numberFormat.format(Number(n) || 0).replace('-', '\u2212'); }
function plural(n, one, many = one + 's') { return `${n} ${n === 1 ? one : many}`; }
function compact(n) {
  const abs = Math.abs(n);
  if (state.boot && state.boot.settings.currencyCode === 'INR') {
    if (abs >= 1e7) return (n / 1e7).toFixed(2) + ' Cr';
    if (abs >= 1e5) return (n / 1e5).toFixed(2) + ' L';
  } else if (abs >= 1e6) return (n / 1e6).toFixed(2) + 'M';
  if (abs >= 1e3) return (n / 1e3).toFixed(1) + 'K';
  return Math.round(n).toString();
}

const edDate = (ed) => new Date(ed * DAY);
const edToInput = (ed) => edDate(ed).toISOString().slice(0, 10);
function inputToEd(value) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value || '');
  if (!m) return null;
  return Math.round(Date.UTC(+m[1], +m[2] - 1, +m[3]) / DAY);
}
const monthBounds = (y, m) => [Math.round(Date.UTC(y, m, 1) / DAY), Math.round(Date.UTC(y, m + 1, 0) / DAY)];

const icon = {
  list: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M5 4h11a3 3 0 0 1 3 3v13H8a3 3 0 0 1-3-3z"/><path d="M9 4v9l2.5-2 2.5 2V4"/></svg>',
  wallet: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="5" width="18" height="14" rx="3"/><path d="M15 12h6v4h-6a2 2 0 0 1 0-4z"/></svg>',
  chart: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="18" height="18" rx="4"/><path d="M8 16v-4M12 16V8M16 16v-6"/></svg>',
  plus: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"><path d="M12 5v14M5 12h14"/></svg>',
  search: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>',
  left: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="m15 6-6 6 6 6"/></svg>',
  right: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="m9 6 6 6-6 6"/></svg>',
  chevron: '<svg class="chev" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="m6 9 6 6 6-6"/></svg>',
  swap: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M7 7h12l-3-3M17 17H5l3 3"/></svg>',
  refresh: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 11a8 8 0 1 0-2.3 5.7"/><path d="M20 4v7h-7"/></svg>',
  moon: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"/></svg>',
  logout: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 4h3a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-3M10 17l-5-5 5-5M5 12h11"/></svg>',
  close: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M6 6l12 12M18 6 6 18"/></svg>',
  logo: '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M5 18V6l7 7 7-7v12"/></svg>',
  tag: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 12V4h8l10 10-8 8z"/><circle cx="7.5" cy="8.5" r="1.5"/></svg>',
  target: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="5"/><circle cx="12" cy="12" r="1.2" fill="currentColor"/></svg>',
  data: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><ellipse cx="12" cy="6" rx="8" ry="3"/><path d="M4 6v6c0 1.7 3.6 3 8 3s8-1.3 8-3V6M4 12v6c0 1.7 3.6 3 8 3s8-1.3 8-3v-6"/></svg>',
  edit: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 20h4L19 9l-4-4L4 16z"/><path d="m13.5 6.5 4 4"/></svg>',
  copy: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="8" y="8" width="12" height="12" rx="2"/><path d="M16 8V6a2 2 0 0 0-2-2H6a2 2 0 0 0-2 2v8a2 2 0 0 0 2 2h2"/></svg>',
  download: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 4v11M7 10l5 5 5-5M5 20h14"/></svg>',
  sliders: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><path d="M4 7h10M18 7h2M4 17h4M12 17h8"/><circle cx="16" cy="7" r="2"/><circle cx="10" cy="17" r="2"/></svg>',
  up: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="m6 15 6-6 6 6"/></svg>',
  down: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="m6 9 6 6 6-6"/></svg>',
  move: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 12h13M13 7l5 5-5 5"/><path d="M20 4v16"/></svg>',
  empty: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h16M4 12h10M4 17h7"/></svg>',
};

/* ---------------------------------------------------------------- API */

class AuthError extends Error {}

async function api(path, options = {}) {
  const init = { credentials: 'same-origin', headers: { 'X-Lan-Request': '1' }, ...options };
  if (options.body !== undefined) {
    init.headers['Content-Type'] = 'application/json';
    init.body = JSON.stringify(options.body);
  }
  let res;
  try {
    res = await fetch('/api' + path, init);
  } catch (e) {
    setOnline(false);
    throw new Error("Can't reach the phone. Check it is on the same Wi-Fi and Wi-Fi Manager is still open.");
  }
  setOnline(true);
  let data = null;
  try { data = await res.json(); } catch (_) { /* empty body */ }
  if (res.status === 401 && path !== '/login') throw new AuthError((data && data.error) || 'Please sign in');
  if (!res.ok) throw new Error((data && data.error) || 'Request failed (' + res.status + ')');
  return data;
}

function setOnline(online) {
  if (state.online === online) return;
  state.online = online;
  const dot = $('.live-dot');
  const label = $('.live-label');
  if (dot) dot.classList.toggle('off', !online);
  if (label) label.textContent = online ? 'Connected to phone' : 'Phone not reachable';
}

/* ---------------------------------------------------------------- Toast */

let toastTimer = 0;
function toast(message, isError = false) {
  const el = $('#toast');
  el.textContent = message;
  el.classList.toggle('error', isError);
  el.classList.add('show');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.remove('show'), isError ? 4200 : 2400);
}

function handleError(err) {
  if (err instanceof AuthError) { renderLogin(); return; }
  toast(err.message || String(err), true);
}

/* ---------------------------------------------------------------- Theme */

function applyTheme(theme) {
  const resolved = theme || (window.matchMedia('(prefers-color-scheme: light)').matches ? 'light' : 'dark');
  document.documentElement.dataset.theme = resolved;
}
function toggleTheme() {
  const next = document.documentElement.dataset.theme === 'light' ? 'dark' : 'light';
  localStorage.setItem('ml-theme', next);
  applyTheme(next);
}

/* ---------------------------------------------------------------- Login */

function renderLogin(message = '') {
  closeDrawer(true);
  $('#app').innerHTML = `
    <div class="login">
      <form class="login-card" id="login-form" autocomplete="off">
        <div class="logo">${icon.logo}</div>
        <h1>${esc(state.appName)}</h1>
        <p>Enter the PIN shown in <strong>Settings → Wi-Fi Manager</strong> on your phone.</p>
        <input class="pin-input" id="pin" inputmode="numeric" pattern="[0-9]*" maxlength="12" placeholder="••••••" aria-label="PIN" autofocus>
        <div class="login-error" id="login-error">${esc(message)}</div>
        <button class="btn btn-primary" type="submit">Open my ledger</button>
      </form>
    </div>`;
  const pin = $('#pin');
  pin.focus();
  pin.addEventListener('input', () => { pin.value = pin.value.replace(/\D/g, ''); });
  $('#login-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const button = $('#login-form button');
    button.disabled = true;
    try {
      await api('/login', { method: 'POST', body: { pin: pin.value } });
      await startApp();
    } catch (err) {
      $('#login-error').textContent = err.message;
      pin.select();
    } finally {
      button.disabled = false;
    }
  });
}

/* ---------------------------------------------------------------- Shell */

function renderShell() {
  $('#app').innerHTML = `
    <div class="shell">
      <nav class="sidebar" aria-label="Main">
        <div class="brand">
          <div class="logo">${icon.logo}</div>
          <div>
            <div class="brand-name">${esc(state.appName)}</div>
            <div class="brand-sub"><span class="live-dot"></span><span class="live-label">Connected to phone</span></div>
          </div>
        </div>
        <button class="nav-item" data-view="transactions">${icon.list}<span>Transactions</span><kbd>1</kbd></button>
        <button class="nav-item" data-view="accounts">${icon.wallet}<span>Accounts</span><kbd>2</kbd></button>
        <button class="nav-item" data-view="categories">${icon.tag}<span>Income &amp; Expenses</span><kbd>3</kbd></button>
        <button class="nav-item" data-view="budgets">${icon.target}<span>Budgets</span><kbd>4</kbd></button>
        <button class="nav-item" data-view="reports">${icon.chart}<span>Reports</span><kbd>5</kbd></button>
        <button class="nav-item" data-view="data">${icon.data}<span>Settings</span><kbd>6</kbd></button>
        <div class="sidebar-foot">
          <button class="nav-item" id="theme-btn">${icon.moon}<span>Light / dark</span></button>
          <button class="nav-item" id="logout-btn">${icon.logout}<span>Sign out</span></button>
        </div>
      </nav>
      <main class="main" id="main"></main>
    </div>`;
  $$('.nav-item[data-view]').forEach((b) => b.addEventListener('click', () => go(b.dataset.view)));
  $('#theme-btn').addEventListener('click', toggleTheme);
  $('#logout-btn').addEventListener('click', async () => {
    try { await api('/logout', { method: 'POST' }); } catch (_) { /* ignore */ }
    renderLogin();
  });
}

// Each page remembers how far it was scrolled, so switching away and back keeps your place.
const pageScroll = {};

function go(view, keepBack = false) {
  if (state.view && $('#main') && !state.statement) pageScroll[state.view] = window.scrollY;
  if (view !== state.view) state.statement = null;
  if (!keepBack) state.backTo = null;
  state.view = view;
  history.replaceState(null, '', '#' + view);
  $$('.nav-item[data-view]').forEach((b) => b.classList.toggle('active', b.dataset.view === view));
  state.pendingEnter = 'enter';
  renderView(true).then(() => { if (state.view === view) window.scrollTo(0, pageScroll[view] || 0); });
}

async function renderView(showSkeleton) {
  const main = $('#main');
  if (!main) return;
  if (showSkeleton) main.innerHTML = skeleton();
  try {
    switch (state.view) {
      case 'accounts':
        if (state.statement) { await loadStatement(); renderStatement(); } else renderAccounts();
        break;
      case 'categories': renderCategories(); break;
      case 'budgets': await loadBudgets(); renderBudgets(); break;
      case 'reports': await loadReports(); renderReports(); break;
      case 'data': renderData(); break;
      default: await loadTransactions(); renderTransactions();
    }
    if (state.pendingEnter) { playEntrance(); state.pendingEnter = null; }
  } catch (err) {
    handleError(err);
  }
}

/* ---------------------------------------------------------------- Motion */

// Entrance motion runs only when a page is opened or the month changes, never on the
// 20-second refresh, a filter change or typing, so the page stays calm and quick.
const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
let enterTimer = 0;
function playEntrance() {
  const main = $('#main');
  if (!main || reduceMotion.matches) return;
  main.classList.remove('enter');
  void main.offsetWidth; // restart the CSS animations
  main.classList.add('enter');
  clearTimeout(enterTimer);
  enterTimer = setTimeout(() => main.classList.remove('enter'), 1300);
  countUp(main);
}

// Headline amounts roll up from zero, like a banking app. Only plain money figures are animated.
const MONEY_TEXT = /^([\u2212-]?)([\d,]+\.\d{2})$/;
function countUp(root) {
  const els = $$('.hero-value, .stat-value', root).filter((el) => el.childElementCount === 0 && MONEY_TEXT.test(el.textContent.trim()));
  if (!els.length) return;
  const targets = els.map((el) => {
    const [, sign, digits] = el.textContent.trim().match(MONEY_TEXT);
    return { el, final: el.textContent, value: Number(digits.replace(/,/g, '')) * (sign ? -1 : 1) };
  });
  const start = performance.now();
  const duration = 750;
  const ease = (t) => 1 - Math.pow(1 - t, 3);
  function frame(now) {
    const t = Math.min(1, (now - start) / duration);
    targets.forEach((x) => {
      if (!x.el.isConnected) return;
      x.el.textContent = t >= 1 ? x.final : money(x.value * ease(t));
    });
    if (t < 1) requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
}

function skeleton() {
  return `<div class="page">
    <div class="skeleton" style="height:70px;width:320px;margin-bottom:22px"></div>
    <div class="skeleton" style="height:58px;margin-bottom:22px"></div>
    <div class="skeleton" style="height:420px"></div></div>`;
}

function monthStrip() {
  const items = [];
  for (let offset = -3; offset <= 3; offset++) {
    const d = new Date(Date.UTC(state.year, state.month + offset, 1));
    const y = d.getUTCFullYear();
    const m = d.getUTCMonth();
    const active = offset === 0;
    items.push(`<button class="month-pill ${active ? 'active' : ''}" data-y="${y}" data-m="${m}">
      ${MONTHS[m]} <span class="yr">'${String(y).slice(2)}</span></button>`);
  }
  return `<div class="months">
    <button class="icon-btn" data-step="-1" aria-label="Previous month">${icon.left}</button>
    <div class="month-track">${items.join('')}</div>
    <button class="icon-btn" data-step="1" aria-label="Next month">${icon.right}</button>
  </div>`;
}

function bindMonthStrip(root) {
  $$('.month-pill', root).forEach((b) => b.addEventListener('click', () => setMonth(+b.dataset.y, +b.dataset.m)));
  $$('[data-step]', root).forEach((b) => b.addEventListener('click', () => stepMonth(+b.dataset.step)));
}

function stepMonth(step) {
  const d = new Date(Date.UTC(state.year, state.month + step, 1));
  setMonth(d.getUTCFullYear(), d.getUTCMonth());
}

function setMonth(y, m) {
  const yearChanged = y !== state.year;
  state.year = y;
  state.month = m;
  if (yearChanged) state.monthly = null;
  state.pendingEnter = 'month';
  renderView(false);
}

/* ---------------------------------------------------------------- Opening entries from other pages */

// Attributes that make an element open the matching entries on the Transactions page.
function drill({ cat = '', ledger = '', acc = '', from, to, label = '' }) {
  return `data-drill="1" data-dcat="${esc(cat)}" data-dledger="${esc(ledger)}" data-dacc="${esc(acc)}" data-dfrom="${from}" data-dto="${to}" data-dlabel="${esc(label)}" title="Open these entries"`;
}

function showEntries({ cat = '', ledger = '', acc = '', from, to }) {
  const back = { accounts: 'Accounts', categories: 'Income & Expenses', budgets: 'Budgets', reports: 'Reports', data: 'Settings' }[state.view];
  state.backTo = back ? { view: state.view, label: back } : null;
  state.filterCategory = cat; state.filterLedger = ledger; state.filterAccount = acc;
  state.filterTag = ''; state.query = ''; state.typeFilter = 'ALL';
  const a = edDate(from); const z = edDate(to);
  const [mFrom, mTo] = monthBounds(a.getUTCFullYear(), a.getUTCMonth());
  if (from === mFrom && to === mTo) { state.range = 'month'; state.year = a.getUTCFullYear(); state.month = a.getUTCMonth(); }
  else if (a.getUTCMonth() === 0 && a.getUTCDate() === 1 && z.getUTCMonth() === 11 && z.getUTCDate() === 31 && a.getUTCFullYear() === z.getUTCFullYear()) { state.range = 'year'; state.year = a.getUTCFullYear(); }
  else if (from <= 0) state.range = 'all';
  else { state.range = 'custom'; state.customFrom = from; state.customTo = to; }
  state.monthly = null;
  go('transactions', true);
}

document.addEventListener('click', (e) => {
  const el = e.target.closest && e.target.closest('[data-drill]');
  if (!el || !$('#main') || !$('#main').contains(el)) return;
  e.preventDefault();
  e.stopPropagation();
  showEntries({ cat: el.dataset.dcat, ledger: el.dataset.dledger, acc: el.dataset.dacc, from: +el.dataset.dfrom, to: +el.dataset.dto });
}, true);

/* ---------------------------------------------------------------- Transactions */

function currentRange() {
  const today = state.boot.today;
  if (state.range === 'year') return [Math.round(Date.UTC(state.year, 0, 1) / DAY), Math.round(Date.UTC(state.year, 11, 31) / DAY)];
  if (state.range === 'all') return [0, today + 3660];
  if (state.range === 'custom') return [state.customFrom ?? today - 30, state.customTo ?? today];
  return monthBounds(state.year, state.month);
}

function rangeLabel() {
  const [from, to] = currentRange();
  if (state.range === 'year') return String(state.year);
  if (state.range === 'all') return 'All time';
  if (state.range === 'custom') return `${shortDate(from)} – ${shortDate(to)}`;
  return `${MONTHS[state.month]} ${state.year}`;
}

function shortDate(ed) {
  const d = edDate(ed);
  return `${d.getUTCDate()} ${MONTHS[d.getUTCMonth()]} ${d.getUTCFullYear()}`;
}

async function loadTransactions() {
  const [from, to] = currentRange();
  state.txData = await api(`/transactions?from=${from}&to=${to}`);
}

function visibleTransactions() {
  const q = state.query.trim().toLowerCase();
  return state.txData.items.filter((t) => {
    if (state.typeFilter === 'FAV' && !t.favorite) return false;
    if (['INCOME', 'EXPENSE', 'TRANSFER'].includes(state.typeFilter) && t.type !== state.typeFilter) return false;
    if (state.filterAccount && t.accountId !== state.filterAccount && t.toAccountId !== state.filterAccount) return false;
    if (state.filterCategory && t.categoryId !== state.filterCategory) return false;
    if (state.filterLedger && (t.subcategory || '').toLowerCase() !== state.filterLedger.toLowerCase()) return false;
    if (state.filterTag && t.tagging !== state.filterTag && t.toTagging !== state.filterTag) return false;
    if (!q) return true;
    return [t.note, t.note2, t.description, t.subcategory, t.tagging, t.toTagging, t.accountName, t.toAccountName, t.categoryName, money(t.amount)]
      .some((v) => v && String(v).toLowerCase().includes(q));
  });
}

// Every filter on the web is a dropdown: a short label, then the choice.
function choiceSelect(id, label, value, opts, defaultValue) {
  return `<label class="select-chip ${value !== defaultValue ? 'active' : ''}"><span>${label}</span><select id="${id}">
    ${opts.map(([k, l]) => `<option value="${esc(k)}" ${k === value ? 'selected' : ''}>${esc(l)}</option>`).join('')}</select></label>`;
}

function onChoice(root, id, fn) {
  const el = $('#' + id, root);
  if (el) el.addEventListener('change', (e) => fn(e.target.value));
}

function filterSelect(id, label, value, options) {
  return `<label class="select-chip ${value ? 'active' : ''}"><span>${label}</span><select id="${id}">
    <option value="">All</option>${options}</select></label>`;
}

function allAccountOptions(selected) {
  return state.boot.accounts.mainGroups.flatMap((mg) => mg.subGroups.map((sg) =>
    `<optgroup label="${esc(mg.name + ' › ' + sg.name)}">${sg.ledgers.map((l) => `<option value="${esc(l.id)}" ${l.id === selected ? 'selected' : ''}>${esc(l.name)}</option>`).join('')}</optgroup>`)).join('');
}

function allCategoryOptions(selected) {
  return ['expense', 'income'].map((k) => (state.boot.categories[k] || []).map((mg) =>
    `<optgroup label="${k === 'income' ? 'Income' : 'Expenses'} › ${esc(mg.name)}">${mg.subGroups.map((sg) => `<option value="${esc(sg.id)}" ${sg.id === selected ? 'selected' : ''}>${esc(sg.name)}</option>`).join('')}</optgroup>`).join('')).join('');
}

function rangeControls() {
  const opts = [['month', 'Month'], ['year', 'Year'], ['all', 'All time'], ['custom', 'Custom']];
  const [from, to] = currentRange();
  return `<div class="range-bar">
    ${choiceSelect('r-range', 'Period', state.range, opts, 'month')}
    ${state.range === 'custom' ? `<label class="date-chip">From <input type="date" id="r-from" value="${edToInput(from)}"></label><label class="date-chip">To <input type="date" id="r-to" value="${edToInput(to)}"></label>` : ''}
    ${state.range === 'year' ? `<div class="year-step"><button class="icon-btn sm" data-ystep="-1">${icon.left}</button><strong>${state.year}</strong><button class="icon-btn sm" data-ystep="1">${icon.right}</button></div>` : ''}
  </div>`;
}

function bindRangeControls(root, rerender) {
  onChoice(root, 'r-range', (v) => {
    state.range = v;
    if (state.range === 'custom' && state.customFrom == null) { const [f, t] = monthBounds(state.year, state.month); state.customFrom = f; state.customTo = t; }
    rerender();
  });
  $$('[data-ystep]', root).forEach((b) => b.addEventListener('click', () => { state.year += +b.dataset.ystep; state.monthly = null; rerender(); }));
  const f = $('#r-from', root); const t = $('#r-to', root);
  const apply = () => {
    const a = inputToEd(f.value); const z = inputToEd(t.value);
    if (a == null || z == null) return;
    state.customFrom = Math.min(a, z); state.customTo = Math.max(a, z); rerender();
  };
  if (f) f.addEventListener('change', apply);
  if (t) t.addEventListener('change', apply);
}

function txTitle(t) {
  return t.note || t.subcategory || t.categoryName || (t.type === 'TRANSFER' ? 'Transfer' : TYPE_LABEL[t.type]);
}

function tagPills(t) {
  if (!show('tagging')) return '';
  const from = t.tagging || ''; const to = t.toTagging || '';
  if (t.type === 'TRANSFER' && to && to.toLowerCase() !== from.toLowerCase()) {
    return `<span class="pill tag">${esc(from || 'Untagged')} → ${esc(to)}</span>`;
  }
  return from ? `<span class="pill tag">${esc(from)}</span>` : '';
}

function txRow(t, withDate = false) {
  const color = safeColor(t.categoryColor, t.type === 'INCOME' ? '#2FC7B2' : '#8C7BFF');
  const avatar = !show('avatar') ? '' : t.type === 'TRANSFER'
    ? `<div class="avatar" style="background:var(--surface-3);color:var(--text-2)">${icon.swap}</div>`
    : `<div class="avatar" style="background:color-mix(in srgb, ${color} 18%, transparent);color:${color}">${esc((t.categoryName || txTitle(t)).trim().charAt(0).toUpperCase() || '•')}</div>`;
  const where = [];
  if (t.type === 'TRANSFER') {
    if (show('account')) where.push(t.accountId === t.toAccountId ? `${esc(t.accountName)} · between taggings` : `${esc(t.accountName)} → ${esc(t.toAccountName)}`);
  } else {
    if (show('account')) where.push(esc(t.accountName));
    const sub = show('subgroup') && t.categoryName ? esc(t.categoryName) : '';
    const led = show('ledger') && t.subcategory && t.subcategory !== txTitle(t) ? esc(t.subcategory) : '';
    const both = [sub, led].filter(Boolean).join(' / ');
    if (both) where.push(both);
  }
  const route = `${withDate && show('date') ? `${shortDate(t.epochDay)}${where.length ? ' · ' : ''}` : ''}${where.join(' · ')}`;
  const extra = [show('note2') ? t.note2 : '', show('description') ? t.description : ''].filter((x) => x && String(x).trim());
  const typeClass = t.type.toLowerCase();
  return `<button class="tx row-grid ${avatar ? '' : 'no-avatar'}" data-id="${esc(t.id)}">
    ${avatar}
    <div class="tx-main">
      <div class="tx-title">${esc(txTitle(t))}${t.favorite ? '<span class="star" title="Favourite">★</span>' : ''}</div>
      <div class="tx-meta">
        ${show('type') ? `<span class="pill ${typeClass}">${TYPE_LABEL[t.type]}</span>` : ''}
        ${tagPills(t)}
        ${t.repeat && show('repeat') ? `<span class="pill repeat">${esc(t.repeat)}</span>` : ''}
        ${route ? `<span class="route">${route}</span>` : ''}
      </div>
      ${extra.length ? `<div class="tx-extra">${extra.map(esc).join(' · ')}</div>` : ''}
    </div>
    <div class="tx-amount num ${t.type === 'TRANSFER' ? 'transfer' : typeClass}">${money(t.amount)}${t.fee > 0 && show('fee') ? `<small>fee ${money(t.fee)}</small>` : ''}</div>
  </button>`;
}

/** The "Fields" panel: pick what each entry shows. */
function fieldsForm() {
  openModal({
    title: 'Fields to show',
    intro: 'Pick the details each entry shows on this computer. Note 1 and the amount always show.',
    fields: FIELD_DEFS.map(([k, label]) => ({ id: 'fld-' + k, label, type: 'checkbox', value: show(k) })),
    actions: [{ label: 'Reset to default', run: async () => { localStorage.removeItem('ml-fields'); fields = loadFields(); closeModal(); toast('Fields reset'); await renderView(false); } }],
    submit: async (v) => {
      const next = {};
      FIELD_DEFS.forEach(([k]) => { next[k] = !!v['fld-' + k]; });
      localStorage.setItem('ml-fields', JSON.stringify(next));
      fields = loadFields();
      closeModal();
      toast('Fields saved');
      await renderView(false);
    },
  });
}

/* ---------------------------------------------------------------- Order in reports */

// Where each item sits on the Accounts and Income & Expenses pages, for "Your order".
function structureOrder() {
  const o = { acc: new Map(), accName: new Map(), sub: new Map(), subName: new Map(), cat: new Map(), catName: new Map(), ledger: new Map() };
  let i = 0;
  state.boot.accounts.mainGroups.forEach((mg) => mg.subGroups.forEach((sg) => {
    o.sub.set(sg.id, i); o.subName.set(sg.name.toLowerCase(), i); i++;
    sg.ledgers.forEach((l) => { o.acc.set(l.id, i); o.accName.set(l.name.toLowerCase(), i); i++; });
  }));
  i = 0;
  ['expense', 'income'].forEach((k) => (state.boot.categories[k] || []).forEach((mg) => mg.subGroups.forEach((sg) => {
    o.cat.set(sg.id, i); o.catName.set(sg.name.toLowerCase(), i); i++;
    sg.ledgers.forEach((l, j) => o.ledger.set(`${sg.id}|${l.toLowerCase()}`, j));
  })));
  return o;
}

/** Sorts report rows by the order picked in the report's Order menu. */
function sortRows(list, { amount, name, order }) {
  const byName = (a, b) => String(name(a) || '').localeCompare(String(name(b) || ''), undefined, { sensitivity: 'base' });
  const at = (x) => { const v = order ? order(x) : undefined; return v == null ? 1e9 : v; };
  const cmp = {
    'amount-asc': (a, b) => amount(a) - amount(b) || byName(a, b),
    name: byName,
    custom: (a, b) => at(a) - at(b) || byName(a, b),
  }[state.reportSort] || ((a, b) => amount(b) - amount(a) || byName(a, b));
  return list.slice().sort(cmp);
}

function reportSortSelect() {
  return choiceSelect('rep-sort', 'Sort rows', state.reportSort, REPORT_SORTS, 'amount');
}

let searchTimer = 0;
function renderTransactions() {
  const d = state.txData;
  // The phone sends entries newest date first and, within a day, in the order they were added
  // (editing an entry never moves it). "Oldest first" simply reads that list backwards.
  const list = state.txNewest ? visibleTransactions() : visibleTransactions().reverse();
  const byDay = new Map();
  list.forEach((t) => { if (!byDay.has(t.epochDay)) byDay.set(t.epochDay, []); byDay.get(t.epochDay).push(t); });
  const today = state.boot.today;

  const days = Array.from(byDay.entries()).map(([ed, items], i) => {
    const date = edDate(ed);
    const label = ed === today ? `Today · ${WEEKDAYS[date.getUTCDay()]}` : ed === today - 1 ? `Yesterday · ${WEEKDAYS[date.getUTCDay()]}` : WEEKDAYS[date.getUTCDay()];
    return `<section class="day" id="day-${ed}" style="animation-delay:${Math.min(i, 8) * 25}ms">
      <div class="day-head row-grid">
        <div class="day-num num">${String(date.getUTCDate()).padStart(2, '0')}</div>
        <div><div class="day-title">${label}</div><div class="day-sub">${MONTHS[date.getUTCMonth()]} ${date.getUTCFullYear()} · ${items.length} ${items.length === 1 ? 'entry' : 'entries'}</div></div>
      </div>
      <div class="tx-list">${items.map((t) => txRow(t)).join('')}</div>
    </section>`;
  }).join('');

  const filtered = !!(state.filterAccount || state.filterCategory || state.filterLedger || state.filterTag || state.typeFilter !== 'ALL' || state.query);
  const shownIncome = filtered ? list.filter((t) => t.type === 'INCOME').reduce((sum, t) => sum + t.amount, 0) : d.income;
  const shownExpense = filtered ? list.filter((t) => t.type === 'EXPENSE').reduce((sum, t) => sum + t.amount, 0) : d.expense;
  const net = filtered ? shownIncome - shownExpense : d.net;
  const topSpend = topCategories(d.items);
  const filters = [['ALL', 'All'], ['EXPENSE', 'Expenses'], ['INCOME', 'Income'], ['TRANSFER', 'Transfers'], ['FAV', 'Favourites']];

  $('#main').innerHTML = `<div class="page">
    <div class="page-head">
      <div>
        <div class="eyebrow">${rangeLabel()} · ${d.count} ${d.count === 1 ? 'entry' : 'entries'}</div>
        <h1 class="page-title">Transactions</h1>
      </div>
      <div class="page-actions">
        <label class="search">${icon.search}<input id="search" type="search" placeholder="Search notes, accounts, amounts" title="Search notes, accounts and amounts" value="${esc(state.query)}"><kbd>/</kbd></label>
        <button class="icon-btn" id="fields-btn" title="Fields to show">${icon.sliders}</button>
        <a class="icon-btn" href="/api/export/transactions.csv?from=${currentRange()[0]}&to=${currentRange()[1]}" download title="Download these dates as CSV">${icon.download}</a>
        <button class="icon-btn" id="refresh" title="Refresh from phone">${icon.refresh}</button>
        <button class="btn btn-primary" id="new-entry">${icon.plus}New entry</button>
      </div>
    </div>
    <div class="toolbar"><div class="toolbar-left">${rangeControls()}${choiceSelect('f-type', 'Type', state.typeFilter, filters, 'ALL')}</div><div class="tx-views">${choiceSelect('tx-order', 'Order', state.txNewest ? 'new' : 'old', [['new', 'Newest first'], ['old', 'Oldest first']], 'new')}${choiceSelect('tx-view', 'View', state.txView, [['daily', 'Daily'], ['calendar', 'Calendar'], ['monthly', 'Monthly'], ['note', 'Note']], 'daily')}</div></div>
    ${state.range === 'month' ? monthStrip() : ''}
    <div class="split">
      <div>
        ${state.backTo ? `<div class="chips filter-row"><button class="chip-btn back-chip" id="go-back">${icon.left}Back to ${esc(state.backTo.label)}</button></div>` : ''}
        <div class="chips filter-row selects">
          ${filterSelect('f-acc', 'Account', state.filterAccount, allAccountOptions(state.filterAccount))}
          ${filterSelect('f-cat', 'Sub-group', state.filterCategory, allCategoryOptions(state.filterCategory))}
          ${filterSelect('f-tg', 'Tagging', state.filterTag, state.boot.taggings.map((t) => `<option ${t === state.filterTag ? 'selected' : ''}>${esc(t)}</option>`).join(''))}
          ${(state.filterAccount || state.filterCategory || state.filterLedger || state.filterTag || state.typeFilter !== 'ALL' || state.query) ? '<button class="chip-btn clear-chip" title="Clear all filters" id="clear-filters">Clear</button>' : ''}
          ${state.filterLedger ? `<button class="chip-btn active" id="clear-ledger" title="Show every ledger">Ledger: ${esc(state.filterLedger)} ✕</button>` : ''}
        </div>
        <div id="days">${state.txView !== 'daily' && list.length ? txAltView(list) : days || emptyState(state.query || state.typeFilter !== 'ALL' ? 'No entries match' : 'No entries in this period', state.query || state.typeFilter !== 'ALL' ? 'Try another search or filter.' : 'Add one here or on the phone. It shows up in both places.')}</div>
      </div>
      <aside class="aside">
        <div class="hero">
          <div class="hero-top"><div class="hero-label">Net for ${rangeLabel()}${filtered ? ' · filtered' : ''}</div>${Math.abs(net) >= 0.005 ? `<span class="badge">${net > 0 ? 'Surplus' : 'Deficit'}</span>` : ''}</div>
          <div class="hero-value num">${money(net)}</div>
          <div class="hero-split">
            <div><span><i class="dot income"></i>Income</span><strong class="num">${money(shownIncome)}</strong></div>
            <div><span><i class="dot expense"></i>Expenses</span><strong class="num">${money(shownExpense)}</strong></div>
          </div>
        </div>
        <div class="card card-pad">
          <h3 class="card-title">Top spending</h3>
          ${topSpend.length ? topSpend.map((c) => `<div class="mini-row ${c.id ? 'link-row' : ''}" ${c.id ? `data-topcat="${esc(c.id)}" title="Show only ${esc(c.name)}"` : ''}><i class="dot" style="background:${safeColor(c.color)}"></i><span class="name">${esc(c.name)}</span><span class="num">${money(c.amount)}</span></div>`).join('') : '<div class="faint">No expenses in this period.</div>'}
        </div>
        <div class="card card-pad">
          <h3 class="card-title">Shortcuts</h3>
          <div class="shortcuts"><kbd>N</kbd><span>New entry</span><kbd>/</kbd><span>Search</span><kbd>← →</kbd><span>Previous / next month</span><kbd>1 – 6</kbd><span>Switch page</span><kbd>C</kbd><span>Copy the open entry</span><kbd>Ctrl ↵</kbd><span>Save entry</span></div>
        </div>
      </aside>
    </div>
  </div>`;

  const main = $('#main');
  bindMonthStrip(main);
  bindRangeControls(main, () => renderView(false));
  [['#f-acc', 'filterAccount'], ['#f-cat', 'filterCategory'], ['#f-tg', 'filterTag']].forEach(([sel, key]) => {
    $(sel, main).addEventListener('change', (e) => { state[key] = e.target.value; if (key === 'filterCategory') state.filterLedger = ''; renderTransactions(); });
  });
  const clear = $('#clear-filters', main);
  if (clear) clear.addEventListener('click', () => { state.filterAccount = ''; state.filterCategory = ''; state.filterLedger = ''; state.filterTag = ''; state.typeFilter = 'ALL'; state.query = ''; renderTransactions(); });
  const clearLedger = $('#clear-ledger', main);
  if (clearLedger) clearLedger.addEventListener('click', () => { state.filterLedger = ''; renderTransactions(); });
  $$('[data-topcat]', main).forEach((r) => r.addEventListener('click', () => { state.filterCategory = r.dataset.topcat; state.filterLedger = ''; renderTransactions(); }));
  onChoice(main, 'tx-view', (v) => { state.txView = v; renderTransactions(); });
  onChoice(main, 'tx-order', (v) => { state.txNewest = v === 'new'; localStorage.setItem('ml-tx-order', v); renderTransactions(); });
  $('#fields-btn', main).addEventListener('click', fieldsForm);
  $$('[data-calday]', main).forEach((c) => c.addEventListener('click', () => {
    state.txView = 'daily'; renderTransactions();
    const el = document.getElementById('day-' + c.dataset.calday);
    if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }));
  $$('[data-monthpick]', main).forEach((r) => r.addEventListener('click', () => {
    const [y, m] = r.dataset.monthpick.split('-').map(Number);
    state.range = 'month'; state.txView = 'daily'; setMonth(y, m);
  }));
  $$('[data-note]', main).forEach((h) => h.addEventListener('click', () => {
    const k = h.dataset.note;
    if (state.noteOpen.has(k)) state.noteOpen.delete(k); else state.noteOpen.add(k);
    renderTransactions();
  }));
  const back = $('#go-back', main);
  if (back) back.addEventListener('click', () => go(state.backTo.view));
  $('#new-entry').addEventListener('click', () => openDrawer(null));
  $('#refresh').addEventListener('click', () => refresh(true));
  const search = $('#search');
  // Wait for a short pause in typing before redrawing, so long months stay smooth to search.
  search.addEventListener('input', () => {
    state.query = search.value;
    clearTimeout(searchTimer);
    searchTimer = setTimeout(() => {
      const box = $('#search');
      const pos = box ? box.selectionStart : state.query.length;
      renderTransactions();
      const again = $('#search');
      again.focus();
      again.setSelectionRange(pos, pos);
    }, 120);
  });
  onChoice(main, 'f-type', (v) => { state.typeFilter = v; renderTransactions(); });
  $$('.tx', main).forEach((row) => row.addEventListener('click', () => {
    const tx = state.txData.items.find((t) => t.id === row.dataset.id);
    if (tx) openDrawer(tx);
  }));
}

// Calendar, Monthly and Note views, like the phone's Transactions tabs.
function txAltView(list) {
  const sumType = (items, type) => items.filter((t) => t.type === type).reduce((sum, t) => sum + t.amount, 0);
  if (state.txView === 'calendar') {
    if (state.range !== 'month') return `<div class="card card-pad faint">The calendar shows one month. Pick <strong>Month</strong> above.</div>`;
    const [from, to] = monthBounds(state.year, state.month);
    const byDay = new Map();
    list.forEach((t) => { if (!byDay.has(t.epochDay)) byDay.set(t.epochDay, []); byDay.get(t.epochDay).push(t); });
    const startDow = edDate(from).getUTCDay();
    const cells = [];
    for (let i = 0; i < startDow; i++) cells.push('<div class="cal-cell blank"></div>');
    for (let ed = from; ed <= to; ed++) {
      const items = byDay.get(ed) || [];
      const inc = sumType(items, 'INCOME'); const exp = sumType(items, 'EXPENSE');
      cells.push(`<div class="cal-cell ${items.length ? 'has' : ''} ${ed === state.boot.today ? 'today' : ''}" ${items.length ? `data-calday="${ed}" title="${items.length} ${items.length === 1 ? 'entry' : 'entries'}"` : ''}>
        <span class="cal-day">${edDate(ed).getUTCDate()}</span>
        ${inc ? `<span class="num income">${compact(inc)}</span>` : ''}${exp ? `<span class="num expense">${compact(exp)}</span>` : ''}</div>`);
    }
    return `<div class="card cal"><div class="cal-head">${WEEKDAYS.map((d) => `<span>${d}</span>`).join('')}</div><div class="cal-grid">${cells.join('')}</div></div>`;
  }
  if (state.txView === 'monthly') {
    const byMonth = new Map();
    list.forEach((t) => { const d = edDate(t.epochDay); const k = `${d.getUTCFullYear()}-${d.getUTCMonth()}`; if (!byMonth.has(k)) byMonth.set(k, []); byMonth.get(k).push(t); });
    const rows = Array.from(byMonth.entries()).map(([k, items]) => {
      const [y, m] = k.split('-').map(Number);
      const inc = sumType(items, 'INCOME'); const exp = sumType(items, 'EXPENSE');
      return `<button class="nw-row month-row" data-monthpick="${k}"><span>${MONTHS_LONG[m]} ${y}</span><span class="faint">${items.length} ${items.length === 1 ? 'entry' : 'entries'}</span>
        <span class="num income">${money(inc)}</span><span class="num expense">${money(exp)}</span><span class="num strong">${money(inc - exp)}</span></button>`;
    }).join('');
    return `<div class="card nw-table"><div class="nw-row head month-row"><span>Month</span><span>Entries</span><span>Income</span><span>Expenses</span><span>Net</span></div>${rows}</div>`;
  }
  // Note: entries with the same Note 1 together.
  const byNote = new Map();
  list.forEach((t) => { const label = (t.note || '').trim() || '(no note)'; const k = label.toLowerCase(); if (!byNote.has(k)) byNote.set(k, { label, items: [] }); byNote.get(k).items.push(t); });
  return Array.from(byNote.entries()).sort((a, b) => b[1].items.length - a[1].items.length || a[1].label.localeCompare(b[1].label)).map(([k, g]) => {
    const open = state.noteOpen.has(k);
    const inc = sumType(g.items, 'INCOME'); const exp = sumType(g.items, 'EXPENSE');
    return `<div class="card dt-group"><button class="dt-head" data-note="${esc(k)}"><span class="caret ${open ? 'open' : ''}">${icon.right}</span><strong>${esc(g.label)}</strong><span class="faint">${g.items.length} ${g.items.length === 1 ? 'entry' : 'entries'}</span><span class="spacer"></span>
      ${inc ? `<span class="num income">+${money(inc)}</span>` : ''}${exp ? `<span class="num expense">−${money(exp)}</span>` : ''}</button>
      ${open ? `<div class="tx-list flush">${g.items.map((t) => txRow(t, true)).join('')}</div>` : ''}</div>`;
  }).join('');
}

function topCategories(items) {
  const map = new Map();
  items.filter((t) => t.type === 'EXPENSE').forEach((t) => {
    const key = t.categoryId || '-';
    const e = map.get(key) || { id: t.categoryId || '', name: t.categoryName || 'Uncategorised', color: t.categoryColor, amount: 0 };
    e.amount += t.amount;
    map.set(key, e);
  });
  return Array.from(map.values()).sort((a, b) => b.amount - a.amount).slice(0, 5);
}

function emptyState(title, text) {
  return `<div class="card empty"><div class="empty-icon">${icon.empty}</div><h3>${esc(title)}</h3><div>${esc(text)}</div></div>`;
}

/* ---------------------------------------------------------------- Accounts */

function tagWise() {
  return state.boot.taggings.length > 0 && localStorage.getItem('ml-acc-tagwise') === '1';
}

function renderAccounts() {
  const a = state.boot.accounts;
  const head = a.headline || { assets: a.totalAssets, liabilities: a.totalLiabilities, netWorth: a.netWorth, others: [] };
  const edit = state.editMode;
  const amountClass = (n) => (n < 0 ? 'neg' : '');
  // Tag-wise view (same as the phone): the balance split into one column per tagging,
  // then Untagged (when any) and the total.
  const tagCols = state.boot.taggings.slice();
  const showUntagged = tagWise() && a.mainGroups.some((mg) => Math.abs(mg.untaggedTotal || 0) > 0.004);
  const splitCells = (tagMap, untagged, total, cls = '') => tagWise()
    ? `<span class="tag-split ${cls}">${tagCols.map((t) => { const v = (tagMap || {})[t] || 0; return `<span class="num ${amountClass(v)} ${Math.abs(v) < 0.005 ? 'zero' : ''}">${Math.abs(v) < 0.005 ? '–' : money(v)}</span>`; }).join('')}${showUntagged ? `<span class="num ${amountClass(untagged || 0)} ${Math.abs(untagged || 0) < 0.005 ? 'zero' : ''}">${Math.abs(untagged || 0) < 0.005 ? '–' : money(untagged)}</span>` : ''}<span class="num tot ${amountClass(total)}">${money(total)}</span></span>`
    : '';
  const tools = (kind, id) => edit ? `<span class="row-tools">${orderTools(kind, id)}<button class="tool" data-act="edit-${kind}" data-id="${esc(id)}" title="Edit">${icon.edit}</button></span>` : '';
  const trees = a.mainGroups.map((mg) => {
    const barColor = mg.nature === 'LIABILITY' ? 'var(--expense)' : 'var(--income)';
    const subs = mg.subGroups.map((sg) => {
      const collapsed = state.collapsed.has(sg.id);
      const ledgers = collapsed ? '' : sg.ledgers.map((l) => `
        <div class="lvl lvl-leaf clickable" data-statement="${esc(l.id)}" title="Open statement"><i class="node"></i>
          <span class="label">${esc(l.name)}${l.includeInNetWorth === false ? '<small>not in net worth</small>' : ''}</span>
          ${tagWise() ? `<span class="amt">${splitCells(l.tagBalances, l.untaggedBalance, l.balance)}${tools('ledger', l.id)}</span>` : `<span class="amt num ${amountClass(l.balance)}">${money(l.balance)}${tools('ledger', l.id)}</span>`}</div>`).join('');
      const addLedger = edit && !collapsed ? `<button class="lvl lvl-leaf add-row" data-act="add-ledger" data-id="${esc(sg.id)}"><i class="node add">+</i><span class="label">Add ledger</span><span></span></button>` : '';
      return `<div class="lvl lvl-sub ${collapsed ? 'collapsed' : ''}" data-sub="${esc(sg.id)}" aria-expanded="${!collapsed}">
          ${icon.chevron}<span class="label">${esc(sg.name)}<small>${sg.ledgers.length} ${sg.ledgers.length === 1 ? 'ledger' : 'ledgers'}</small></span>
          ${tagWise() ? `<span class="amt">${splitCells(sg.tagTotals, sg.untaggedTotal, sg.total)}${tools('sub', sg.id)}</span>` : `<span class="amt num ${amountClass(sg.total)}">${money(sg.total)}${tools('sub', sg.id)}</span>`}</div>${ledgers}${addLedger}`;
    }).join('');
    const addSub = edit ? `<button class="lvl lvl-sub add-row" data-act="add-sub" data-id="${esc(mg.id)}"><i class="node add">+</i><span class="label">Add sub-group</span><span></span></button>` : '';
    return `<section class="card tree-card">
      <div class="lvl lvl-main"><i class="bar" style="background:${barColor}"></i><span class="label">${esc(mg.name)}<small>${plural(mg.subGroups.length, 'sub-group')}</small></span>${tagWise() ? `<span class="amt">${splitCells(mg.tagTotals, mg.untaggedTotal, mg.total)}${tools('main', mg.id)}</span>` : `<span class="amt num ${amountClass(mg.total)}">${money(mg.total)}${tools('main', mg.id)}</span>`}</div>
      ${subs || (edit ? '' : '<div class="lvl lvl-leaf"><i class="node"></i><span class="label faint">No sub-groups yet</span><span></span></div>')}
      ${addSub}
    </section>`;
  }).join('');

  const arch = state.boot.archived;
  const archivedCount = arch.mainGroups.length + arch.subGroups.length + arch.ledgers.length;
  const archived = archivedCount ? `<section class="card card-pad" style="margin-top:18px">
      <h3 class="card-title">Archived (${archivedCount})</h3>
      ${[['main', 'Main group', arch.mainGroups], ['sub', 'Sub-group', arch.subGroups], ['ledger', 'Ledger', arch.ledgers]].map(([k, label, list]) => list.map((it) => `
        <div class="mini-row three"><span class="name">${esc(it.name)} <small class="faint">${label}</small></span>
          <span class="num faint">${it.balance != null ? money(it.balance) : ''}</span>
          <button class="chip-btn sm" data-restore="${k}" data-id="${esc(it.id)}">Restore</button></div>`).join('')).join('')}
    </section>` : '';

  $('#main').innerHTML = `<div class="page ${edit ? 'editing' : ''}" style="--tagcols:${tagCols.length + (showUntagged ? 1 : 0) + 1}">
    <div class="page-head">
      <div><div class="eyebrow">Balances today · click a ledger for its statement</div><h1 class="page-title">Accounts</h1></div>
      <div class="page-actions">
        <button class="icon-btn" id="refresh" title="Refresh from phone">${icon.refresh}</button>
        ${state.boot.taggings.length ? choiceSelect('acc-view', 'View', tagWise() ? 'tags' : 'plain', [['plain', 'Balances'], ['tags', 'Tag-wise']], 'plain') : ''}
        <button class="btn" id="toggle-all">Collapse all</button>
        ${edit ? `<button class="btn" id="add-main">${icon.plus}Main group</button>` : ''}
        <button class="btn ${edit ? 'btn-primary' : ''}" id="edit-mode">${edit ? 'Done' : icon.edit + 'Edit structure'}</button>
      </div>
    </div>
    <div class="totals">
      <div class="card stat"><div class="stat-label"><i class="dot income"></i>Assets</div><div class="stat-value num">${money(head.assets)}</div></div>
      <div class="card stat"><div class="stat-label"><i class="dot expense"></i>Liabilities</div><div class="stat-value num">${money(head.liabilities)}</div></div>
      <div class="card stat hero-stat"><div class="stat-label">Net worth</div><div class="stat-value num">${money(head.netWorth)}</div></div>
    </div>
    ${head.others && head.others.length ? `<p class="totals-note">Assets and Liabilities above count only those two groups. ${head.others.map((o) => `<strong>${esc(o.name)}</strong> <span class="num">${money(o.total)}</span>`).join(', ')} ${head.others.length === 1 ? 'is' : 'are'} listed below on ${head.others.length === 1 ? 'its' : 'their'} own.</p>` : ''}
    ${tagWise() ? `<div class="card tag-head"><span class="label">Tag-wise balances</span><span class="tag-split head">${tagCols.map((t) => `<span>${esc(t)}</span>`).join('')}${showUntagged ? '<span>Untagged</span>' : ''}<span>Total</span></span><span class="tools-pad ${edit ? 'on' : ''}"></span></div>
    <div class="card tag-head totals-row"><span class="label">All accounts</span>${splitCells(a.tagTotals, a.untaggedTotal, a.mainGroups.reduce((x, mg) => x + mg.total, 0))}<span class="tools-pad ${edit ? 'on' : ''}"></span></div>` : ''}
    <div class="tree ${tagWise() ? 'tag-wise' : ''}">${trees || emptyState('No accounts yet', 'Turn on Edit structure to add one.')}</div>
    ${archived}
  </div>`;

  const main = $('#main');
  const allSubIds = a.mainGroups.flatMap((mg) => mg.subGroups.map((x) => x.id));
  const anyOpen = allSubIds.some((id) => !state.collapsed.has(id));
  $('#toggle-all').textContent = anyOpen ? 'Collapse all' : 'Expand all';
  $('#toggle-all').addEventListener('click', () => {
    if (anyOpen) allSubIds.forEach((id) => state.collapsed.add(id)); else state.collapsed.clear();
    renderAccounts();
  });
  $('#refresh').addEventListener('click', () => refresh(true));
  onChoice(main, 'acc-view', (v) => { localStorage.setItem('ml-acc-tagwise', v === 'tags' ? '1' : '0'); renderAccounts(); });
  $('#edit-mode').addEventListener('click', () => { state.editMode = !state.editMode; renderAccounts(); });
  const addMain = $('#add-main');
  if (addMain) addMain.addEventListener('click', () => mainGroupForm(null));
  $$('[data-sub]', main).forEach((b) => b.addEventListener('click', (e) => {
    if (e.target.closest('.tool')) return;
    const id = b.dataset.sub;
    if (state.collapsed.has(id)) state.collapsed.delete(id); else state.collapsed.add(id);
    renderAccounts();
  }));
  $$('[data-statement]', main).forEach((b) => b.addEventListener('click', (e) => {
    if (e.target.closest('.tool')) return;
    openStatement(b.dataset.statement);
  }));
  $$('[data-act]', main).forEach((b) => b.addEventListener('click', (e) => {
    e.stopPropagation();
    const id = b.dataset.id;
    ({
      'edit-main': () => mainGroupForm(id),
      'edit-sub': () => subGroupForm(id, null),
      'edit-ledger': () => ledgerForm(id, null),
      'add-sub': () => subGroupForm(null, id),
      'add-ledger': () => ledgerForm(null, id),
    })[b.dataset.act]();
  }));
  bindOrderTools(main);
  $$('[data-restore]', main).forEach((b) => b.addEventListener('click', () => {
    const path = { main: 'main-groups', sub: 'sub-groups', ledger: 'ledgers' }[b.dataset.restore];
    mutate(`/structure/${path}/${encodeURIComponent(b.dataset.id)}`, 'PUT', { archived: false }, 'Restored');
  }));
}

function findMain(id) { return state.boot.accounts.mainGroups.find((m) => m.id === id); }
function findSub(id) {
  for (const mg of state.boot.accounts.mainGroups) { const sg = mg.subGroups.find((x) => x.id === id); if (sg) return { mg, sg }; }
  return null;
}
function findLedger(id) {
  for (const mg of state.boot.accounts.mainGroups) for (const sg of mg.subGroups) { const l = sg.ledgers.find((x) => x.id === id); if (l) return { mg, sg, l }; }
  return null;
}

// Up / down arrows that change where an item sits among its siblings (Edit structure mode).
function orderTools(kind, id) {
  return `<button class="tool" data-order="${kind}" data-dir="up" data-id="${esc(id)}" title="Move up">${icon.up}</button><button class="tool" data-order="${kind}" data-dir="down" data-id="${esc(id)}" title="Move down">${icon.down}</button>`;
}

function bindOrderTools(root) {
  $$('[data-order]', root).forEach((b) => b.addEventListener('click', async (e) => {
    e.stopPropagation();
    b.disabled = true;
    try {
      await api('/structure/order', { method: 'PUT', body: { kind: b.dataset.order, id: b.dataset.id, direction: b.dataset.dir } });
      await refresh(false);
    } catch (err) { handleError(err); b.disabled = false; }
  }));
}

/**
 * Moves an account ledger or sub-group into Income & Expenses, or an income / expense ledger or
 * sub-group into Accounts (or anywhere else). The phone converts the entries so balances stay right.
 */
function moveForm({ kind, id, ledger = '', name, level = 'LEDGER', fromAccounts }) {
  const accountMains = state.boot.accounts.mainGroups.map((m) => m.name);
  const pnl = [['Expenses', 'Expenses (P&L)'], ['Income', 'Income (P&L)']];
  const bs = accountMains.map((n) => [n, `${n} (Balance sheet)`]);
  const options = fromAccounts ? [...pnl, ...bs] : [...bs, ...pnl];
  const subsFor = (main) => {
    const key = (main || '').toLowerCase();
    if (key === 'expenses' || key === 'income') return categoryList(key === 'income' ? 'INCOME' : 'EXPENSE').flatMap((g) => g.subGroups.map((x) => x.name));
    const mg = state.boot.accounts.mainGroups.find((m) => m.name.toLowerCase() === key);
    return mg ? mg.subGroups.map((x) => x.name) : [];
  };
  const isLedger = level === 'LEDGER';
  const fieldsList = [
    { id: 'mainGroup', label: 'Move to', type: 'select', value: options[0][0], options },
    ...(isLedger ? [{ id: 'subGroup', label: 'Sub-group', value: '', list: subsFor(options[0][0]), hint: 'Pick one or type a new name. Leave it empty to make the ledger its own sub-group.' }] : []),
    { id: 'name', label: isLedger ? 'Ledger name' : 'Sub-group name', value: name, required: true },
  ];
  openModal({
    title: `Move "${name}"`,
    intro: fromAccounts
      ? 'Entries move with it. A transfer into this account becomes an expense paid from the other account; a transfer out of it becomes income received there.'
      : 'Entries move with it. An expense paid from an account becomes a transfer into this new account; income becomes a transfer out of it.',
    fields: fieldsList,
    saveLabel: 'Move',
    after: (form) => {
      const main = $('#m-mainGroup', form);
      const list = $('#m-subGroup-list', form);
      if (main && list) main.addEventListener('change', () => { list.innerHTML = subsFor(main.value).map((x) => `<option value="${esc(x)}">`).join(''); });
    },
    submit: async (v) => {
      const res = await api('/structure/reclassify', { method: 'POST', body: { kind, id, ledger, level, mainGroup: v.mainGroup, subGroup: v.subGroup || '', name: v.name } });
      closeModal();
      toast(res && res.summary ? res.summary : 'Moved');
      await refresh(false);
    },
  });
}

/** Runs a change on the phone, then reloads everything and shows [message]. */
async function mutate(path, method, body, message) {
  await api(path, { method, body });
  closeModal();
  toast(message);
  await refresh(false);
}

function mainGroupForm(id) {
  const mg = id ? findMain(id) : null;
  openModal({
    title: mg ? 'Edit main group' : 'New main group',
    fields: [
      { id: 'name', label: 'Name', value: mg ? mg.name : '', required: true },
      { id: 'nature', label: 'Type', type: 'select', value: mg ? mg.nature : 'ASSET', options: [['ASSET', 'Asset (money you have)'], ['LIABILITY', 'Liability (money you owe)']] },
    ],
    actions: mg ? [
      { label: 'Archive', run: () => mutate(`/structure/main-groups/${encodeURIComponent(id)}`, 'PUT', { archived: true }, 'Main group archived') },
      { label: 'Delete', danger: true, confirm: true, run: () => mutate(`/structure/main-groups/${encodeURIComponent(id)}`, 'DELETE', undefined, 'Main group deleted') },
    ] : [],
    submit: (v) => mg
      ? mutate(`/structure/main-groups/${encodeURIComponent(id)}`, 'PUT', v, 'Main group updated')
      : mutate('/structure/main-groups', 'POST', v, 'Main group added'),
  });
}

function subGroupForm(id, mainId) {
  const found = id ? findSub(id) : null;
  const mains = state.boot.accounts.mainGroups.map((m) => [m.id, m.name]);
  openModal({
    title: found ? 'Edit sub-group' : 'New sub-group',
    fields: [
      { id: 'name', label: 'Name', value: found ? found.sg.name : '', required: true },
      { id: 'mainGroupId', label: 'Main group', type: 'select', value: found ? found.mg.id : mainId, options: mains, hint: 'Moving it takes its ledgers along.' },
    ],
    actions: found ? [
      { label: 'Move to Income / Expenses', run: () => moveForm({ kind: 'sub', id, name: found.sg.name, level: 'SUB_GROUP', fromAccounts: true }) },
      { label: 'Archive', run: () => mutate(`/structure/sub-groups/${encodeURIComponent(id)}`, 'PUT', { archived: true }, 'Sub-group archived') },
      { label: 'Delete', danger: true, confirm: true, run: () => mutate(`/structure/sub-groups/${encodeURIComponent(id)}`, 'DELETE', undefined, 'Sub-group deleted') },
    ] : [],
    submit: (v) => found
      ? mutate(`/structure/sub-groups/${encodeURIComponent(id)}`, 'PUT', v, 'Sub-group updated')
      : mutate('/structure/sub-groups', 'POST', v, 'Sub-group added'),
  });
}

function ledgerForm(id, subId) {
  const found = id ? findLedger(id) : null;
  const subs = state.boot.accounts.mainGroups.flatMap((mg) => mg.subGroups.map((sg) => [sg.id, `${mg.name} › ${sg.name}`]));
  const l = found ? found.l : null;
  openModal({
    title: found ? 'Edit ledger' : 'New ledger',
    fields: [
      { id: 'name', label: 'Name', value: l ? l.name : '', required: true },
      { id: 'groupId', label: 'Sub-group', type: 'select', value: found ? found.sg.id : subId, options: subs },
      { id: 'openingBalance', label: 'Opening balance', value: l ? l.openingBalance : 0, inputmode: 'decimal', hint: 'Use a minus sign for money you owe, e.g. a card or loan.' },
      { id: 'note', label: 'Note', value: l ? l.note || '' : '' },
      { id: 'includeInNetWorth', label: 'Count in net worth', type: 'checkbox', value: l ? l.includeInNetWorth !== false : true },
    ],
    actions: found ? [
      { label: 'Statement', run: () => { closeModal(); openStatement(id); } },
      { label: 'Move to Income / Expenses', run: () => moveForm({ kind: 'ledger', id, name: l.name, fromAccounts: true }) },
      { label: 'Archive', run: () => mutate(`/structure/ledgers/${encodeURIComponent(id)}`, 'PUT', { archived: true }, 'Ledger archived') },
      { label: 'Delete', danger: true, confirm: true, disabled: l.entryCount > 0, title: l.entryCount > 0 ? `Has ${l.entryCount} entries; archive it instead` : '', run: () => mutate(`/structure/ledgers/${encodeURIComponent(id)}`, 'DELETE', undefined, 'Ledger deleted') },
    ] : [],
    submit: (v) => {
      v.openingBalance = parseFloat(String(v.openingBalance).replace(/,/g, '')) || 0;
      return found
        ? mutate(`/structure/ledgers/${encodeURIComponent(id)}`, 'PUT', v, 'Ledger updated')
        : mutate('/structure/ledgers', 'POST', v, 'Ledger added');
    },
  });
}

/* ---------------------------------------------------------------- Account statement */

function openStatement(accountId) {
  state.statement = { accountId, data: null };
  if (state.view !== 'accounts') { state.view = 'accounts'; $$('.nav-item[data-view]').forEach((b) => b.classList.toggle('active', b.dataset.view === 'accounts')); }
  renderView(true);
}

async function loadStatement() {
  const [from, to] = currentRange();
  state.statement.data = await api(`/accounts/${encodeURIComponent(state.statement.accountId)}/statement?from=${from}&to=${to}`);
}

function renderStatement() {
  const d = state.statement.data;
  // Grouped by date like the Transactions page. No + or − signs: red is money out, green is money in.
  const row = (t) => txRow(t).replace(/<div class="tx-amount[^"]*">[\s\S]*?<\/div>\s*<\/button>$/,
    `<div class="tx-amount num ${t.delta < 0 ? 'expense' : 'income'}">${money(Math.abs(t.delta))}<small class="${t.balance < 0 ? 'expense' : ''}">bal ${money(Math.abs(t.balance))}</small></div></button>`);
  const byDay = new Map();
  d.items.forEach((t) => { if (!byDay.has(t.epochDay)) byDay.set(t.epochDay, []); byDay.get(t.epochDay).push(t); });
  const today = state.boot.today;
  const rows = Array.from(byDay.entries()).map(([ed, items]) => {
    const date = edDate(ed);
    const label = ed === today ? `Today · ${WEEKDAYS[date.getUTCDay()]}` : ed === today - 1 ? `Yesterday · ${WEEKDAYS[date.getUTCDay()]}` : WEEKDAYS[date.getUTCDay()];
    const dayNet = items.reduce((a, t) => a + t.delta, 0);
    return `<section class="day">
      <div class="day-head row-grid">
        <div class="day-num num">${String(date.getUTCDate()).padStart(2, '0')}</div>
        <div><div class="day-title">${label}</div><div class="day-sub">${MONTHS[date.getUTCMonth()]} ${date.getUTCFullYear()} · ${plural(items.length, 'entry', 'entries')}</div></div>
        <div class="day-total num ${dayNet < 0 ? 'expense' : 'income'}">${money(Math.abs(dayNet))}</div>
      </div>
      <div class="tx-list">${items.map(row).join('')}</div>
    </section>`;
  }).join('');
  $('#main').innerHTML = `<div class="page">
    <div class="page-head">
      <div><div class="eyebrow"><a href="#accounts" id="back-accounts" class="crumb">Accounts</a> · statement · ${rangeLabel()}</div><h1 class="page-title">${esc(d.name)}</h1></div>
      <div class="page-actions">
        <button class="btn" id="edit-ledger">${icon.edit}Edit ledger</button>
        <button class="btn btn-primary" id="new-entry">${icon.plus}New entry</button>
      </div>
    </div>
    ${rangeControls()}
    ${state.range === 'month' ? monthStrip() : ''}
    <div class="totals four">
      <div class="card stat"><div class="stat-label">Opening</div><div class="stat-value num">${money(d.opening)}</div></div>
      <div class="card stat"><div class="stat-label"><i class="dot income"></i>Money in</div><div class="stat-value num income">${money(d.in)}</div></div>
      <div class="card stat"><div class="stat-label"><i class="dot expense"></i>Money out</div><div class="stat-value num expense">${money(d.out)}</div></div>
      <div class="card stat hero-stat"><div class="stat-label">Closing</div><div class="stat-value num">${money(d.closing)}</div></div>
    </div>
    ${rows || emptyState('No entries in this period', 'Pick another month or range.')}
  </div>`;
  const main = $('#main');
  bindMonthStrip(main);
  bindRangeControls(main, () => renderView(false));
  $('#back-accounts').addEventListener('click', (e) => { e.preventDefault(); state.statement = null; renderView(false); });
  $('#edit-ledger').addEventListener('click', () => ledgerForm(d.accountId, null));
  $('#new-entry').addEventListener('click', () => openDrawer(null, { accountId: d.accountId }));
  $$('.tx', main).forEach((row) => row.addEventListener('click', () => {
    const tx = d.items.find((t) => t.id === row.dataset.id);
    if (tx) openDrawer(tx);
  }));
}

/* ---------------------------------------------------------------- Income & expense structure */

function renderCategories() {
  const type = state.catType;
  const groups = categoryList(type);
  const isExpense = type === 'EXPENSE';
  const cards = groups.map((mg) => `<section class="card tree-card">
      <div class="lvl lvl-main"><i class="bar" style="background:${isExpense ? 'var(--expense)' : 'var(--income)'}"></i><span class="label">${esc(mg.name)}<small>${plural(mg.subGroups.length, 'sub-group')}</small></span><span></span></div>
      ${mg.subGroups.map((sg) => {
        const collapsed = state.collapsed.has('c:' + sg.id);
        return `<div class="lvl lvl-sub ${collapsed ? 'collapsed' : ''}" data-csub="${esc(sg.id)}">
          ${icon.chevron}<span class="label"><i class="dot" style="background:${safeColor(sg.color)};display:inline-block;margin-right:8px"></i>${esc(sg.name)}<small>${plural(sg.ledgers.length, 'ledger')} · ${plural(sg.entryCount, 'entry', 'entries')}</small></span>
          <span class="amt"><span class="row-tools">${orderTools('category', sg.id)}<button class="tool" data-cact="edit" data-id="${esc(sg.id)}" title="Edit sub-group">${icon.edit}</button></span></span></div>
          ${collapsed ? '' : sg.ledgers.map((l) => `<div class="lvl lvl-leaf"><i class="node"></i><span class="label ${sg.ledgerCounts[l] ? 'link-text' : ''}" ${sg.ledgerCounts[l] ? drill({ cat: sg.id, ledger: l, from: 0, to: state.boot.today + 3660 }) : ''}>${esc(l)}<small>${plural(sg.ledgerCounts[l] || 0, 'entry', 'entries')}</small></span>
            <span class="amt"><span class="row-tools"><button class="tool" data-lact="edit" data-id="${esc(sg.id)}" data-name="${esc(l)}" title="Rename or delete ledger">${icon.edit}</button></span></span></div>`).join('')}
          ${collapsed ? '' : `<button class="lvl lvl-leaf add-row" data-lact="add" data-id="${esc(sg.id)}"><i class="node add">+</i><span class="label">Add ledger</span><span></span></button>`}`;
      }).join('')}
      <button class="lvl lvl-sub add-row" data-cact="add" data-group="${esc(mg.name)}"><i class="node add">+</i><span class="label">Add sub-group</span><span></span></button>
    </section>`).join('');

  $('#main').innerHTML = `<div class="page">
    <div class="page-head">
      <div><div class="eyebrow">Main group › sub-group › ledger</div><h1 class="page-title">Income &amp; Expenses</h1></div>
      <div class="page-actions"><button class="btn btn-primary" id="add-cat">${icon.plus}Sub-group</button></div>
    </div>
    <div class="seg">
      <button class="expense-tab ${isExpense ? 'active' : ''}" data-ctype="EXPENSE">Expenses<strong>${categoryList('EXPENSE').reduce((s, g) => s + g.subGroups.length, 0)} sub-groups</strong></button>
      <button class="income-tab ${!isExpense ? 'active' : ''}" data-ctype="INCOME">Income<strong>${categoryList('INCOME').reduce((s, g) => s + g.subGroups.length, 0)} sub-groups</strong></button>
    </div>
    <div class="tree">${cards || emptyState('Nothing here yet', 'Add a sub-group to start.')}</div>
  </div>`;
  const main = $('#main');
  $$('[data-ctype]', main).forEach((b) => b.addEventListener('click', () => { state.catType = b.dataset.ctype; renderCategories(); }));
  $('#add-cat').addEventListener('click', () => categoryForm(null, ''));
  $$('[data-csub]', main).forEach((b) => b.addEventListener('click', (e) => {
    if (e.target.closest('.tool')) return;
    const k = 'c:' + b.dataset.csub;
    if (state.collapsed.has(k)) state.collapsed.delete(k); else state.collapsed.add(k);
    renderCategories();
  }));
  $$('[data-cact]', main).forEach((b) => b.addEventListener('click', (e) => {
    e.stopPropagation();
    if (b.dataset.cact === 'add') categoryForm(null, b.dataset.group); else categoryForm(b.dataset.id);
  }));
  bindOrderTools(main);
  $$('[data-lact]', main).forEach((b) => b.addEventListener('click', (e) => {
    e.stopPropagation();
    if (b.dataset.lact === 'add') categoryLedgerForm(b.dataset.id, null); else categoryLedgerForm(b.dataset.id, b.dataset.name);
  }));
}

function findCategory(id) {
  for (const k of ['expense', 'income']) for (const mg of state.boot.categories[k] || []) {
    const sg = mg.subGroups.find((x) => x.id === id); if (sg) return { type: k.toUpperCase(), mg, sg };
  }
  return null;
}

function categoryForm(id, group) {
  const found = id ? findCategory(id) : null;
  const sg = found ? found.sg : null;
  const groupNames = Array.from(new Set(['General', ...categoryList(state.catType).map((g) => g.name)]));
  openModal({
    title: sg ? 'Edit sub-group' : 'New sub-group',
    fields: [
      { id: 'name', label: 'Name', value: sg ? sg.name : '', required: true },
      { id: 'type', label: 'Type', type: 'select', value: found ? found.type : state.catType, options: [['EXPENSE', 'Expense'], ['INCOME', 'Income']], hint: sg && sg.entryCount ? `Changing it switches its ${sg.entryCount} entries too.` : '' },
      { id: 'mainGroup', label: 'Main group', value: sg ? sg.mainGroup : (group || 'General'), list: groupNames, hint: 'Pick one or type a new name.' },
      { id: 'color', label: 'Colour', type: 'color', value: sg ? safeColor(sg.color) : '#8C7BFF' },
    ],
    actions: sg ? [
      { label: 'Move to Accounts', run: () => moveForm({ kind: 'category', id, name: sg.name, level: 'SUB_GROUP', fromAccounts: false }) },
      { label: 'Delete', danger: true, confirm: true, disabled: sg.entryCount > 0 || sg.ledgers.length > 0, title: 'Only empty, unused sub-groups can be deleted', run: () => mutate(`/categories/${encodeURIComponent(id)}`, 'DELETE', undefined, 'Sub-group deleted') },
    ] : [],
    submit: (v) => sg ? mutate(`/categories/${encodeURIComponent(id)}`, 'PUT', v, 'Sub-group updated') : mutate('/categories', 'POST', v, 'Sub-group added'),
  });
}

function categoryLedgerForm(categoryId, name) {
  const found = findCategory(categoryId);
  if (!found) return;
  const used = name ? (found.sg.ledgerCounts[name] || 0) : 0;
  const base = `/categories/${encodeURIComponent(categoryId)}/ledgers`;
  openModal({
    title: name ? `Ledger in ${found.sg.name}` : `New ledger in ${found.sg.name}`,
    fields: [{ id: 'name', label: 'Name', value: name || '', required: true, hint: name && used ? `${used} entries will follow the new name.` : '' }],
    actions: name ? [
      { label: 'Move to Accounts', run: () => moveForm({ kind: 'category-ledger', id: categoryId, ledger: name, name, fromAccounts: false }) },
      { label: 'Delete', danger: true, confirm: true, disabled: used > 0, title: used ? 'This ledger has entries' : '', run: () => mutate(`${base}?name=${encodeURIComponent(name)}`, 'DELETE', undefined, 'Ledger deleted') },
    ] : [],
    submit: (v) => name ? mutate(base, 'PUT', { oldName: name, newName: v.name }, 'Ledger renamed') : mutate(base, 'POST', { name: v.name }, 'Ledger added'),
  });
}

/* ---------------------------------------------------------------- Budgets */

async function loadBudgets() {
  const [from, to] = monthBounds(state.year, state.month);
  state.budgets = await api(`/budgets?from=${from}&to=${to}`);
}

function budgetBar(spent, limit, color) {
  if (!limit) return '<span class="track"><i style="width:0"></i></span>';
  const pct = Math.min(100, (spent / limit) * 100);
  const over = spent > limit;
  return `<span class="track"><i style="width:${Math.max(pct, 1)}%;background:${over ? 'var(--expense)' : pct > 85 ? 'var(--tag)' : color}"></i></span>`;
}

function renderBudgets() {
  const b = state.budgets;
  const withLimit = b.items.filter((i) => i.limit || i.ledgers.some((l) => l.limit));
  const left = b.totalLimit - b.items.filter((i) => i.limit).reduce((s, i) => s + i.spent, 0);
  const [bFrom, bTo] = monthBounds(state.year, state.month);
  const row = (it) => {
    const color = safeColor(it.color);
    const open = state.openCategories.has('b:' + it.categoryId);
    const status = it.limit ? (it.spent > it.limit ? `<small class="expense">${money(it.spent - it.limit)} over</small>` : `<small>${money(it.limit - it.spent)} left</small>`) : '<small>No limit</small>';
    return `<div class="brk budget-row" data-bcat="${esc(it.categoryId)}">
        <span class="pct" style="background:color-mix(in srgb, ${color} 16%, transparent);color:${color}">${it.limit ? Math.round((it.spent / it.limit) * 100) + '%' : '—'}</span>
        <span style="min-width:0"><span class="brk-name">${esc(it.name)}<small>${esc(it.mainGroup)}</small></span>${budgetBar(it.spent, it.limit, color)}</span>
        <span class="brk-amt num">${money(it.spent)}${it.limit ? ' / ' + money(it.limit) : ''}${status}</span>
        <button class="tool" data-blimit="${esc(it.categoryId)}" title="Set limit">${icon.edit}</button>
      </div>
      ${open ? `<div class="brk-ledgers">${it.ledgers.map((l) => `<div class="mini-row three"><span class="name link-text" ${drill({ cat: it.categoryId, ledger: l.name, from: bFrom, to: bTo })}>${esc(l.name)}</span><span class="num">${money(l.spent)}${l.limit ? ' / ' + money(l.limit) : ''}</span><button class="tool" data-blimit="${esc(it.categoryId)}" data-ledger="${esc(l.name)}" title="Set ledger limit">${icon.edit}</button></div>`).join('') || '<div class="faint">No ledgers.</div>'}
        <div class="mini-row three link-row all-link" ${drill({ cat: it.categoryId, from: bFrom, to: bTo })}><span class="name">All ${esc(it.name)} entries this month</span><span></span><span class="go">${icon.right}</span></div></div>` : ''}`;
  };
  $('#main').innerHTML = `<div class="page">
    <div class="page-head">
      <div><div class="eyebrow">Monthly spending limits</div><h1 class="page-title">Budgets</h1></div>
    </div>
    ${monthStrip()}
    <div class="totals">
      <div class="card stat"><div class="stat-label">Budgeted</div><div class="stat-value num">${money(b.totalLimit)}</div></div>
      <div class="card stat"><div class="stat-label"><i class="dot expense"></i>Spent (all expenses)</div><div class="stat-value num">${money(b.totalSpent)}</div></div>
      <div class="card stat hero-stat"><div class="stat-label">${left >= 0 ? 'Left in budgeted groups' : 'Over budget'}</div><div class="stat-value num">${money(Math.abs(left))}</div></div>
    </div>
    <div class="card" style="overflow:hidden">
      <div class="lvl lvl-main"><i class="bar" style="background:var(--accent)"></i><span class="label">Expense sub-groups<small>${withLimit.length} with a limit · click a row for its ledgers</small></span><span></span></div>
      ${b.items.map(row).join('') || '<div class="empty">No expense sub-groups yet.</div>'}
    </div>
  </div>`;
  const main = $('#main');
  bindMonthStrip(main);
  $$('[data-bcat]', main).forEach((r) => r.addEventListener('click', (e) => {
    if (e.target.closest('.tool')) return;
    const k = 'b:' + r.dataset.bcat;
    if (state.openCategories.has(k)) state.openCategories.delete(k); else state.openCategories.add(k);
    renderBudgets();
  }));
  $$('[data-blimit]', main).forEach((btn) => btn.addEventListener('click', (e) => {
    e.stopPropagation();
    const it = b.items.find((x) => x.categoryId === btn.dataset.blimit);
    const ledger = btn.dataset.ledger || null;
    const current = ledger ? (it.ledgers.find((l) => l.name === ledger) || {}).limit : it.limit;
    openModal({
      title: ledger ? `Limit for ${ledger}` : `Limit for ${it.name}`,
      fields: [{ id: 'limit', label: 'Monthly limit', value: current || '', inputmode: 'decimal', hint: 'Leave empty or 0 to remove the limit.' }],
      submit: (v) => mutate('/budgets', 'PUT', { categoryId: it.categoryId, ledger, limit: parseFloat(String(v.limit).replace(/,/g, '')) || 0 }, 'Budget saved'),
    });
  }));
}

/* ---------------------------------------------------------------- Export & data */

function renderData() {
  const [from, to] = currentRange();
  const theme = localStorage.getItem('ml-theme') || 'system';
  const s = state.boot.settings;
  $('#main').innerHTML = `<div class="page">
    <div class="page-head"><div><div class="eyebrow">Appearance, export and taggings</div><h1 class="page-title">Settings</h1></div></div>
    <div class="settings-grid">
      <section class="card card-pad">
        <h3 class="card-title">Appearance</h3>
        <p class="muted">Pick how this page looks. The phone keeps its own setting.</p>
        <div class="theme-pick">${[['dark', 'Dark'], ['light', 'Light'], ['system', 'Match computer']].map(([k, l]) => `
          <button class="theme-opt ${theme === k ? 'on' : ''}" data-theme-pick="${k}"><span class="swatch ${k}"></span>${l}</button>`).join('')}</div>
      </section>
      <section class="card card-pad">
        <h3 class="card-title">Entries as a spreadsheet</h3>
        <p class="muted">A CSV file that opens in Excel or Google Sheets.</p>
        ${rangeControls()}
        <a class="btn btn-primary" href="/api/export/transactions.csv?from=${from}&to=${to}" download>${icon.download}Download CSV · ${rangeLabel()}</a>
      </section>
      <section class="card card-pad">
        <h3 class="card-title">Fields on entries</h3>
        <p class="muted">Choose what each entry shows on this computer: tagging, account, sub-group, ledger, notes and more.</p>
        <div class="field-chips">${FIELD_DEFS.filter(([k]) => show(k)).map(([, l]) => `<span class="pill soft">${esc(l.replace(/ \(.*\)$/, ''))}</span>`).join('')}</div>
        <button class="btn" id="settings-fields">${icon.sliders}Choose fields</button>
      </section>
      <section class="card card-pad">
        <h3 class="card-title">Taggings</h3>
        <p class="muted">Rename a tagging on every entry that uses it.</p>
        ${state.boot.taggings.length ? `<div class="tag-list">${state.boot.taggings.map((t) => `<div class="mini-row three"><span class="name"><span class="pill tag">${esc(t)}</span></span><span></span><button class="chip-btn sm" data-tag="${esc(t)}">Rename</button></div>`).join('')}</div>` : '<div class="faint">No taggings yet. Add one on an entry.</div>'}
      </section>
      <section class="card card-pad">
        <h3 class="card-title">Connection</h3>
        <div class="kv"><span>Status</span><strong><i class="live-dot"></i> Connected to the phone</strong></div>
        <div class="kv"><span>Currency</span><strong>${esc(s.currencyCode || '')} ${esc(s.currencySymbol || '')}</strong></div>
        <div class="kv"><span>Entries on the phone</span><strong class="num">${state.boot.transactionCount}</strong></div>
        <p class="muted" style="margin-top:12px">Your data stays on the phone. Backup, restore and repeat rules are on the phone too.</p>
        <button class="btn" id="settings-logout">${icon.logout || ''}Sign out of this browser</button>
      </section>
      <section class="card card-pad">
        <h3 class="card-title">Keyboard shortcuts</h3>
        <div class="shortcuts"><kbd>N</kbd><span>New entry</span><kbd>/</kbd><span>Search</span><kbd>← →</kbd><span>Previous / next month</span><kbd>1 – 6</kbd><span>Switch page</span><kbd>C</kbd><span>Copy the open entry</span><kbd>Ctrl ↵</kbd><span>Save entry</span><kbd>Esc</kbd><span>Close a panel</span></div>
      </section>
    </div>
  </div>`;
  const main = $('#main');
  bindRangeControls(main, renderData);
  $$('[data-theme-pick]', main).forEach((b) => b.addEventListener('click', () => {
    const k = b.dataset.themePick;
    if (k === 'system') localStorage.removeItem('ml-theme'); else localStorage.setItem('ml-theme', k);
    applyTheme(k === 'system' ? null : k);
    renderData();
  }));
  $('#settings-logout', main).addEventListener('click', () => $('#logout-btn').click());
  $('#settings-fields', main).addEventListener('click', fieldsForm);
  $$('[data-tag]', main).forEach((b) => b.addEventListener('click', () => {
    const old = b.dataset.tag;
    openModal({
      title: `Rename "${old}"`,
      fields: [{ id: 'name', label: 'New name', value: old, required: true }],
      submit: (v) => mutate('/taggings', 'PUT', { oldName: old, newName: v.name }, 'Tagging renamed'),
    });
  }));
}

/* ---------------------------------------------------------------- Modal form */

function openModal({ title, fields, submit, actions = [], intro = '', after = null, saveLabel = 'Save' }) {
  closeModal();
  const field = (f) => {
    const common = `id="m-${f.id}" name="${f.id}" ${f.required ? 'required' : ''}`;
    let input;
    if (f.type === 'select') input = `<select ${common}>${f.options.map(([v, l]) => `<option value="${esc(v)}" ${String(v) === String(f.value) ? 'selected' : ''}>${esc(l)}</option>`).join('')}</select>`;
    else if (f.type === 'checkbox') return `<label class="check field"><input type="checkbox" ${common} ${f.value ? 'checked' : ''}> ${esc(f.label)}</label>`;
    else if (f.type === 'color') input = `<input type="color" ${common} value="${esc(f.value)}">`;
    else input = `<input ${common} value="${esc(f.value ?? '')}" ${f.inputmode ? `inputmode="${f.inputmode}"` : ''} ${f.list ? `list="m-${f.id}-list"` : ''} autocomplete="off">${f.list ? `<datalist id="m-${f.id}-list">${f.list.map((x) => `<option value="${esc(x)}">`).join('')}</datalist>` : ''}`;
    return `<div class="field"><label for="m-${f.id}">${esc(f.label)}</label>${input}${f.hint ? `<small class="faint">${esc(f.hint)}</small>` : ''}</div>`;
  };
  document.body.insertAdjacentHTML('beforeend', `
    <div class="modal-scrim" id="modal">
      <form class="modal" role="dialog" aria-modal="true" aria-labelledby="modal-title" autocomplete="off">
        <div class="drawer-head" style="padding:0 0 10px"><h2 id="modal-title">${esc(title)}</h2><span style="flex:1"></span><button type="button" class="icon-btn" data-close aria-label="Close">${icon.close}</button></div>
        ${intro ? `<p class="modal-intro">${esc(intro)}</p>` : ''}
        <div class="modal-body ${fields.every((f) => f.type === 'checkbox') ? 'checks' : ''}">${fields.map(field).join('')}</div>
        <div class="form-error" id="modal-error"></div>
        ${actions.length ? `<div class="modal-actions">${actions.map((a, i) => `<button type="button" class="btn sm ${a.danger ? 'btn-danger' : ''}" data-action="${i}" ${a.disabled ? 'disabled' : ''} title="${esc(a.title || '')}">${esc(a.label)}</button>`).join('')}</div>` : ''}
        <div class="modal-foot">
          <button type="button" class="btn" data-close>Cancel</button>
          <button type="submit" class="btn btn-primary">${esc(saveLabel)}</button>
        </div>
      </form>
    </div>`);
  const modal = $('#modal');
  const form = $('form', modal);
  const err = $('#modal-error');
  requestAnimationFrame(() => modal.classList.add('open'));
  const first = $('input:not([type=checkbox]), select', form); if (first) { first.focus(); if (first.select) first.select(); }
  if (after) after(form);
  $$('[data-close]', modal).forEach((b) => b.addEventListener('click', closeModal));
  modal.addEventListener('mousedown', (e) => { if (e.target === modal) closeModal(); });
  const run = async (fn) => {
    $$('button', form).forEach((b) => { b.dataset.wasDisabled = b.disabled; b.disabled = true; });
    try { await fn(); } catch (e) {
      if (e instanceof AuthError) { closeModal(); handleError(e); return; }
      err.textContent = e.message;
      $$('button', form).forEach((b) => { b.disabled = b.dataset.wasDisabled === 'true'; });
    }
  };
  form.addEventListener('submit', (e) => {
    e.preventDefault();
    const values = {};
    fields.forEach((f) => { const el = $('#m-' + f.id); values[f.id] = f.type === 'checkbox' ? el.checked : el.value.trim(); });
    run(() => submit(values));
  });
  $$('[data-action]', form).forEach((b) => b.addEventListener('click', () => {
    const a = actions[+b.dataset.action];
    if (a.confirm && b.dataset.armed !== '1') { b.dataset.armed = '1'; b.textContent = 'Click again to ' + a.label.toLowerCase(); return; }
    run(() => a.run());
  }));
}

function closeModal() {
  const m = $('#modal');
  if (m) m.remove();
}

/* ---------------------------------------------------------------- Reports */

const REPORT_TABS = [
  ['stats', 'Stats'],
  ['insights', 'Monthly insights'],
  ['networth', 'Net worth'],
  ['income', 'Income analytics'],
  ['expense', 'Expense analytics'],
  ['details', 'Transactions details'],
];

function reportHead(eyebrow, extra = '') {
  return `<div class="page-head">
      <div><div class="eyebrow">${eyebrow}</div><h1 class="page-title">Reports</h1></div>
      <div class="page-actions">${extra}${['stats', 'networth', 'income', 'expense', 'details'].includes(state.reportTab) ? reportSortSelect() : ''}<button class="icon-btn" id="refresh" title="Refresh from phone">${icon.refresh}</button></div>
    </div>
    <div class="report-tabs" role="tablist">${REPORT_TABS.map(([k, l]) => `<button role="tab" data-report="${k}" class="${state.reportTab === k ? 'on' : ''}" aria-selected="${state.reportTab === k}">${l}</button>`).join('')}</div>`;
}

function bindReportHead(root) {
  $('#refresh', root).addEventListener('click', () => refresh(true));
  onChoice(root, 'rep-sort', (v) => { state.reportSort = v; localStorage.setItem('ml-report-sort', v); renderReports(); });
  $$('[data-report]', root).forEach((b) => b.addEventListener('click', () => {
    if (state.reportTab === b.dataset.report) return;
    state.reportTab = b.dataset.report;
    state.pendingEnter = 'enter';
    renderView(true);
  }));
}

async function loadReports() {
  const tab = state.reportTab;
  if (tab === 'networth') {
    state.netWorth = await api(`/reports/networth?mode=${state.netWorthMode}`);
    return;
  }
  if (tab === 'insights') {
    // The selected month plus the five before it, for the trend.
    const [from] = monthBounds(state.year, state.month - 5);
    const [, to] = monthBounds(state.year, state.month);
    state.reportTx = await api(`/transactions?from=${from}&to=${to}`);
    return;
  }
  if (tab === 'income' || tab === 'expense') {
    state.reportTx = await api(`/transactions?from=${Math.round(Date.UTC(state.year, 0, 1) / DAY)}&to=${Math.round(Date.UTC(state.year, 11, 31) / DAY)}`);
    return;
  }
  if (tab === 'details') {
    const [from, to] = currentRange();
    state.reportTx = await api(`/transactions?from=${from}&to=${to}`);
    return;
  }
  const [from, to] = monthBounds(state.year, state.month);
  const [expense, income, monthly] = await Promise.all([
    api(`/reports/categories?from=${from}&to=${to}&type=EXPENSE`),
    api(`/reports/categories?from=${from}&to=${to}&type=INCOME`),
    state.monthly && state.monthly.year === state.year ? Promise.resolve(state.monthly) : api(`/reports/monthly?year=${state.year}`),
  ]);
  state.reports = { EXPENSE: expense, INCOME: income };
  state.monthly = monthly;
}

function renderReports() {
  switch (state.reportTab) {
    case 'insights': renderInsights(); break;
    case 'networth': renderNetWorth(); break;
    case 'income': case 'expense': renderAnalytics(state.reportTab === 'income' ? 'INCOME' : 'EXPENSE'); break;
    case 'details': renderDetails(); break;
    default: renderStats();
  }
}

function openEntryById(id) {
  const tx = state.reportTx && state.reportTx.items.find((t) => t.id === id);
  if (tx) openDrawer(tx);
}

function pct(n) {
  if (!isFinite(n)) return '–';
  return `${n > 0 ? '+' : n < 0 ? '\u2212' : ''}${Math.abs(Math.round(n))}%`;
}

/* ---- Monthly insights ---- */

function renderInsights() {
  const items = state.reportTx.items;
  const monthKey = (ed) => { const d = edDate(ed); return d.getUTCFullYear() * 12 + d.getUTCMonth(); };
  const selKey = state.year * 12 + state.month;
  const sum = (list, type) => list.filter((t) => t.type === type).reduce((s, t) => s + t.amount, 0);
  const thisMonth = items.filter((t) => monthKey(t.epochDay) === selKey);
  const lastMonth = items.filter((t) => monthKey(t.epochDay) === selKey - 1);
  const income = sum(thisMonth, 'INCOME');
  const expense = sum(thisMonth, 'EXPENSE');
  const saved = income - expense;
  const rate = income > 0 ? (saved / income) * 100 : NaN;
  const prevExpense = sum(lastMonth, 'EXPENSE');
  const prevIncome = sum(lastMonth, 'INCOME');
  const [mFrom, mTo] = monthBounds(state.year, state.month);
  const today = state.boot.today;
  const daysInMonth = mTo - mFrom + 1;
  const isCurrent = today >= mFrom && today <= mTo;
  const daysGone = isCurrent ? today - mFrom + 1 : daysInMonth;
  const perDay = expense / Math.max(1, daysGone);
  const projected = isCurrent ? perDay * daysInMonth : expense;

  // Sub-group movers against last month.
  const bySub = (list) => {
    const m = new Map();
    list.filter((t) => t.type === 'EXPENSE').forEach((t) => {
      const k = t.categoryId || '';
      const e = m.get(k) || { id: k, name: t.categoryName || 'No sub-group', color: t.categoryColor, amount: 0 };
      e.amount += t.amount; m.set(k, e);
    });
    return m;
  };
  const now = bySub(thisMonth); const before = bySub(lastMonth);
  const keys = new Set([...now.keys(), ...before.keys()]);
  const movers = Array.from(keys).map((k) => {
    const a = now.get(k); const b = before.get(k);
    return { id: k, name: (a || b).name, color: (a || b).color, now: a ? a.amount : 0, before: b ? b.amount : 0 };
  }).map((x) => ({ ...x, change: x.now - x.before })).filter((x) => Math.abs(x.change) >= 0.005)
    .sort((x, y) => Math.abs(y.change) - Math.abs(x.change)).slice(0, 6);

  const ledgerTotals = new Map();
  thisMonth.filter((t) => t.type === 'EXPENSE').forEach((t) => {
    const k = `${t.categoryName || ''}|${t.subcategory || ''}`;
    const e = ledgerTotals.get(k) || { cat: t.categoryId || '', ledger: t.subcategory || '', name: t.subcategory || t.categoryName || 'No ledger', group: t.subcategory ? t.categoryName : '', color: t.categoryColor, amount: 0, count: 0 };
    e.amount += t.amount; e.count++; ledgerTotals.set(k, e);
  });
  const topLedgers = Array.from(ledgerTotals.values()).sort((a, b) => b.amount - a.amount).slice(0, 6);
  const biggest = thisMonth.filter((t) => t.type === 'EXPENSE').sort((a, b) => b.amount - a.amount).slice(0, 5);

  const months = [];
  for (let k = selKey - 5; k <= selKey; k++) {
    const list = items.filter((t) => monthKey(t.epochDay) === k);
    months.push({ key: k, inc: sum(list, 'INCOME'), exp: sum(list, 'EXPENSE') });
  }
  const maxBar = Math.max(1, ...months.map((m) => Math.max(m.inc, m.exp)));
  const avgSaved = months.reduce((s, m) => s + (m.inc - m.exp), 0) / months.length;

  const notes = [];
  if (income > 0) notes.push(saved >= 0 ? `You kept <strong>${Math.round(rate)}%</strong> of what came in.` : `Spending was <strong class="expense">${money(-saved)}</strong> more than income.`);
  if (prevExpense > 0) {
    const ch = ((expense - prevExpense) / prevExpense) * 100;
    notes.push(`Spending is <strong>${pct(ch)}</strong> against ${MONTHS_LONG[(state.month + 11) % 12]} (${money(prevExpense)}).`);
  }
  if (isCurrent && expense > 0) notes.push(`At ${money(perDay)} a day, this month ends near <strong>${money(projected)}</strong> of spending.`);
  if (movers[0]) notes.push(`${esc(movers[0].name)} moved the most: <strong class="${movers[0].change > 0 ? 'expense' : 'income'}">${movers[0].change > 0 ? '+' : '−'}${money(Math.abs(movers[0].change))}</strong>.`);

  const bar = (v, max) => `${Math.max(v > 0 ? 2 : 0, (v / max) * 100)}%`;
  $('#main').innerHTML = `<div class="page">
    ${reportHead(`Savings, pace and movers · ${MONTHS_LONG[state.month]} ${state.year}`)}
    ${monthStrip()}
    <div class="totals four">
      <div class="card stat"><div class="stat-label"><i class="dot income"></i>Income</div><div class="stat-value num income">${money(income)}</div><div class="stat-sub">${prevIncome ? pct(((income - prevIncome) / prevIncome) * 100) + ' vs last month' : '&nbsp;'}</div></div>
      <div class="card stat"><div class="stat-label"><i class="dot expense"></i>Expenses</div><div class="stat-value num expense">${money(expense)}</div><div class="stat-sub">${prevExpense ? pct(((expense - prevExpense) / prevExpense) * 100) + ' vs last month' : '&nbsp;'}</div></div>
      <div class="card stat"><div class="stat-label">Spent per day</div><div class="stat-value num">${money(perDay)}</div><div class="stat-sub">${isCurrent ? `on track for ${money(projected)}` : `over ${daysInMonth} days`}</div></div>
      <div class="card stat hero-stat"><div class="stat-label">Saved</div><div class="stat-value num">${money(saved)}</div><div class="stat-sub">${isFinite(rate) ? Math.round(rate) + '% savings rate' : 'no income yet'}</div></div>
    </div>
    ${thisMonth.length ? '' : emptyState(`No entries in ${MONTHS_LONG[state.month]}`, 'Pick another month, or add entries to see insights.')}
    ${notes.length ? `<div class="card card-pad insight-notes"><h3 class="card-title">Smart insights</h3><ul>${notes.map((n) => `<li>${n}</li>`).join('')}</ul><p class="faint">Transfers between your own accounts are not counted as income or spending.</p></div>` : ''}
    <div class="report-two">
      <div class="card card-pad">
        <h3 class="card-title">Biggest movers <small class="faint">vs last month</small></h3>
        ${movers.length ? movers.map((m) => `<div class="mini-row three ${m.id ? 'link-row' : ''}" ${m.id ? drill({ cat: m.id, from: mFrom, to: mTo }) : ''}><span class="name"><i class="dot" style="background:${safeColor(m.color)}"></i>${esc(m.name)}</span>
          <span class="num faint">${money(m.before)} → ${money(m.now)}</span>
          <span class="num ${m.change > 0 ? 'expense' : 'income'}">${m.change > 0 ? '+' : '−'}${money(Math.abs(m.change))}</span></div>`).join('') : '<div class="faint">Nothing to compare yet.</div>'}
      </div>
      <div class="card card-pad">
        <h3 class="card-title">Top ledgers</h3>
        ${topLedgers.length ? topLedgers.map((l) => `<div class="mini-row three ${l.cat ? 'link-row' : ''}" ${l.cat ? drill({ cat: l.cat, ledger: l.ledger, from: mFrom, to: mTo }) : ''}><span class="name"><i class="dot" style="background:${safeColor(l.color)}"></i>${esc(l.name)}${l.group ? `<small class="faint"> ${esc(l.group)}</small>` : ''}</span>
          <span class="faint">${l.count} ${l.count === 1 ? 'entry' : 'entries'}</span><span class="num">${money(l.amount)}</span></div>`).join('') : '<div class="faint">No spending this month.</div>'}
      </div>
      <div class="card card-pad">
        <h3 class="card-title">Largest expenses</h3>
        ${biggest.length ? biggest.map((t, i) => `<button class="mini-row three link-row" data-id="${esc(t.id)}"><span class="name"><span class="rank">${i + 1}</span>${esc(txTitle(t))}</span>
          <span class="faint">${shortDate(t.epochDay)} · ${esc(t.categoryName || '')}</span><span class="num expense">${money(t.amount)}</span></button>`).join('') : '<div class="faint">No spending this month.</div>'}
      </div>
      <div class="card card-pad">
        <h3 class="card-title">Six-month trend <small class="faint">avg saved ${money(avgSaved)}</small></h3>
        <div class="bars six">${months.map((m) => {
          const y = Math.floor(m.key / 12); const mo = m.key % 12;
          return `<div class="bar-col ${m.key === selKey ? 'active' : ''}" data-y="${y}" data-m="${mo}" title="${MONTHS_LONG[mo]} ${y}: income ${money(m.inc)}, expenses ${money(m.exp)}, saved ${money(m.inc - m.exp)}">
            <div class="bar-pair"><i class="in" style="height:${bar(m.inc, maxBar)}"></i><i class="out" style="height:${bar(m.exp, maxBar)}"></i></div><small>${MONTHS[mo]}</small></div>`;
        }).join('')}</div>
      </div>
    </div>
  </div>`;
  const main = $('#main');
  bindReportHead(main);
  bindMonthStrip(main);
  $$('.bar-col', main).forEach((b) => b.addEventListener('click', () => setMonth(+b.dataset.y, +b.dataset.m)));
  $$('.link-row', main).forEach((b) => b.addEventListener('click', () => openEntryById(b.dataset.id)));
}

/* ---- Net worth ---- */

function netWorthChart(points, selected) {
  const W = 900; const H = 240; const padL = 8; const padR = 8; const padT = 16; const padB = 10;
  if (!points.length) return '';
  const vals = points.flatMap((p) => [p.net, p.assets, p.liabilities]);
  let lo = Math.min(0, ...vals); let hi = Math.max(1, ...vals);
  const span = hi - lo || 1; lo -= span * 0.05; hi += span * 0.05;
  const n = points.length;
  const x = (i) => padL + (n === 1 ? (W - padL - padR) / 2 : (i / (n - 1)) * (W - padL - padR));
  const y = (v) => padT + (1 - (v - lo) / (hi - lo)) * (H - padT - padB);
  const line = (key) => points.map((p, i) => `${i ? 'L' : 'M'}${x(i).toFixed(1)},${y(p[key]).toFixed(1)}`).join('');
  const area = `${line('net')}L${x(n - 1).toFixed(1)},${y(lo).toFixed(1)}L${x(0).toFixed(1)},${y(lo).toFixed(1)}Z`;
  const every = Math.max(1, Math.ceil(n / 12));
  const labels = points.map((p, i) => (i % every === 0 || i === n - 1) ? `<span style="left:${((x(i) / W) * 100).toFixed(2)}%">${esc(periodLabel(p.period, true))}</span>` : '').join('');
  const hits = points.map((p, i) => {
    const left = i === 0 ? 0 : (x(i - 1) + x(i)) / 2; const right = i === n - 1 ? W : (x(i) + x(i + 1)) / 2;
    return `<rect class="nw-hit" data-i="${i}" x="${left.toFixed(1)}" y="0" width="${(right - left).toFixed(1)}" height="${H}"><title>${esc(periodLabel(p.period))}: net ${money(p.net)}</title></rect>`;
  }).join('');
  const zero = lo < 0 ? `<line class="nw-zero" x1="0" x2="${W}" y1="${y(0).toFixed(1)}" y2="${y(0).toFixed(1)}"/>` : '';
  return `<svg class="nw-chart" viewBox="0 0 ${W} ${H}" preserveAspectRatio="none" role="img" aria-label="Net worth over time">
    <defs><linearGradient id="nwfill" x1="0" x2="0" y1="0" y2="1"><stop offset="0" stop-color="var(--accent)" stop-opacity=".35"/><stop offset="1" stop-color="var(--accent)" stop-opacity="0"/></linearGradient></defs>
    ${zero}
    <path d="${area}" fill="url(#nwfill)"/>
    <path d="${line('assets')}" class="nw-line assets"/>
    <path d="${line('liabilities')}" class="nw-line liabilities"/>
    <path d="${line('net')}" class="nw-line net"/>
    <line class="nw-cursor" x1="${x(selected).toFixed(1)}" x2="${x(selected).toFixed(1)}" y1="${padT}" y2="${H - padB}"/>
    <circle class="nw-dot" cx="${x(selected).toFixed(1)}" cy="${y(points[selected].net).toFixed(1)}" r="5"/>
    ${hits}
  </svg><div class="nw-axis">${labels}</div>`;
}

function periodLabel(period, short = false) {
  const m = /^(\d{4})-(\d{2})$/.exec(period);
  if (!m) return period;
  return short ? `${MONTHS[+m[2] - 1]} '${m[1].slice(2)}` : `${MONTHS_LONG[+m[2] - 1]} ${m[1]}`;
}

function renderNetWorth() {
  const points = state.netWorth.points;
  if (state.netWorthIndex == null || state.netWorthIndex >= points.length) state.netWorthIndex = points.length - 1;
  const i = Math.max(0, state.netWorthIndex);
  const p = points[i];
  const prev = points[i - 1];
  const change = p && prev ? p.net - prev.net : null;
  const prevGroups = new Map((prev ? prev.groups : []).map((g) => [g.name, g.balance]));
  const nwOrd = structureOrder();
  const rows = points.slice().reverse().map((q) => {
    const idx = points.indexOf(q);
    const before = points[idx - 1];
    const ch = before ? q.net - before.net : null;
    return `<button class="nw-row ${idx === i ? 'active' : ''}" data-i="${idx}"><span>${esc(periodLabel(q.period))}</span>
      <span class="num income">${money(q.assets)}</span><span class="num expense">${money(q.liabilities)}</span>
      <span class="num strong">${money(q.net)}</span><span class="num ${ch == null ? 'faint' : ch >= 0 ? 'income' : 'expense'}">${ch == null ? '–' : (ch >= 0 ? '+' : '−') + money(Math.abs(ch))}</span></button>`;
  }).join('');
  $('#main').innerHTML = `<div class="page">
    ${reportHead('Assets minus liabilities at the end of each period', choiceSelect('nw-mode', 'Show', state.netWorthMode, [['monthly', 'Monthly'], ['yearly', 'Yearly']], 'monthly'))}
    ${p ? `<div class="totals four">
      <div class="card stat"><div class="stat-label"><i class="dot income"></i>Assets</div><div class="stat-value num">${money(p.assets)}</div><div class="stat-sub">${esc(periodLabel(p.period))}</div></div>
      <div class="card stat"><div class="stat-label"><i class="dot expense"></i>Liabilities</div><div class="stat-value num">${money(p.liabilities)}</div><div class="stat-sub">owed</div></div>
      <div class="card stat"><div class="stat-label">Change</div><div class="stat-value num ${change == null ? '' : change >= 0 ? 'income' : 'expense'}">${change == null ? '–' : (change >= 0 ? '+' : '−') + money(Math.abs(change))}</div><div class="stat-sub">${prev ? 'since ' + esc(periodLabel(prev.period)) : '&nbsp;'}</div></div>
      <div class="card stat hero-stat"><div class="stat-label">Net worth</div><div class="stat-value num">${money(p.net)}</div><div class="stat-sub">${esc(periodLabel(p.period))}</div></div>
    </div>
    <div class="card card-pad nw-card">
      <div class="legend"><span><i class="dot" style="background:var(--accent)"></i>Net worth</span><span><i class="dot income"></i>Assets</span><span><i class="dot expense"></i>Liabilities</span><span class="faint">Click the chart to pick a period</span></div>
      ${netWorthChart(points, i)}
    </div>
    <div class="report-two nw">
      <div class="card nw-table">
        <div class="nw-row head"><span>Period</span><span>Assets</span><span>Liabilities</span><span>Net worth</span><span>Change</span></div>
        <div class="nw-scroll">${rows}</div>
      </div>
      <div class="card card-pad">
        <h3 class="card-title">By sub-group <small class="faint">${esc(periodLabel(p.period))}</small></h3>
        ${p.groups.length ? sortRows(p.groups, { amount: (g) => Math.abs(g.balance), name: (g) => g.name, order: (g) => nwOrd.subName.get(g.name.toLowerCase()) }).map((g) => {
          const d = prevGroups.has(g.name) ? g.balance - prevGroups.get(g.name) : null;
          return `<div class="mini-row three link-row" data-goto="accounts" title="Open Accounts"><span class="name">${esc(g.name)}</span><span class="num ${d == null || Math.abs(d) < 0.005 ? 'faint' : d > 0 ? 'income' : 'expense'}">${d == null || Math.abs(d) < 0.005 ? '' : (d > 0 ? '+' : '−') + money(Math.abs(d))}</span><span class="num ${g.balance < 0 ? 'expense' : ''}">${money(g.balance)}</span></div>`;
        }).join('') : '<div class="faint">No accounts are counted in net worth.</div>'}
        <p class="faint" style="margin-top:10px">Only accounts set to count in net worth are included, the same as on the phone.</p>
      </div>
    </div>` : emptyState('No accounts yet', 'Add accounts on the Accounts page.')}
  </div>`;
  const main = $('#main');
  bindReportHead(main);
  onChoice(main, 'nw-mode', (v) => { state.netWorthMode = v; state.netWorthIndex = null; renderView(false); });
  $$('[data-goto]', main).forEach((b) => b.addEventListener('click', () => go(b.dataset.goto)));
  $$('.nw-hit, .nw-row[data-i]', main).forEach((b) => b.addEventListener('click', () => { state.netWorthIndex = +b.dataset.i; renderNetWorth(); }));
}

/* ---- Income / expense analytics ---- */

function renderAnalytics(type) {
  const isExpense = type === 'EXPENSE';
  const list = state.reportTx.items.filter((t) => t.type === type);
  const today = state.boot.today;
  const groups = new Map();
  const colTotals = new Array(12).fill(0);
  list.forEach((t) => {
    const m = edDate(t.epochDay).getUTCMonth();
    const k = t.categoryId || '';
    let g = groups.get(k);
    if (!g) { g = { id: k, name: t.categoryName || 'No sub-group', color: t.categoryColor, months: new Array(12).fill(0), total: 0, ledgers: new Map() }; groups.set(k, g); }
    g.months[m] += t.amount; g.total += t.amount; colTotals[m] += t.amount;
    const ln = t.subcategory || '(no ledger)';
    let l = g.ledgers.get(ln.toLowerCase());
    if (!l) { l = { name: ln, months: new Array(12).fill(0), total: 0 }; g.ledgers.set(ln.toLowerCase(), l); }
    l.months[m] += t.amount; l.total += t.amount;
  });
  const ord = structureOrder();
  const sorted = sortRows(Array.from(groups.values()), { amount: (g) => g.total, name: (g) => g.name, order: (g) => ord.cat.get(g.id) });
  const grand = colTotals.reduce((s, v) => s + v, 0);
  const top = Array.from(groups.values()).reduce((best, g) => (!best || g.total > best.total ? g : best), null);
  const currentYear = edDate(today).getUTCFullYear();
  const monthsElapsed = state.year < currentYear ? 12 : state.year > currentYear ? 0 : edDate(today).getUTCMonth() + 1;
  const avg = monthsElapsed ? grand / monthsElapsed : 0;
  const maxCell = Math.max(1, ...sorted.flatMap((g) => g.months));
  const tone = isExpense ? 'var(--expense)' : 'var(--income)';
  const [yFrom, yTo] = [Math.round(Date.UTC(state.year, 0, 1) / DAY), Math.round(Date.UTC(state.year, 11, 31) / DAY)];
  const cell = (v, m, catId, ledger = '', strong = false) => {
    const a = v > 0 ? Math.round(8 + (v / maxCell) * 40) : 0;
    const future = state.year > currentYear || (state.year === currentYear && m >= monthsElapsed);
    const [cf, ct] = monthBounds(state.year, m);
    return `<td class="num ${strong ? 'strong' : ''} ${v ? 'has' : ''} ${future && !v ? 'future' : ''}" ${catId && v ? drill({ cat: catId, ledger, from: cf, to: ct }) : ''}
      style="${a ? `background:color-mix(in srgb, ${tone} ${a}%, transparent)` : ''}">${v ? compact(v) : '–'}</td>`;
  };
  const rows = sorted.map((g) => {
    const open = state.analyticsOpen.has(g.id);
    const ledgerRows = open ? sortRows(Array.from(g.ledgers.values()), { amount: (l) => l.total, name: (l) => l.name, order: (l) => ord.ledger.get(`${g.id}|${l.name.toLowerCase()}`) }).map((l) => {
      const ln = l.name === '(no ledger)' ? '' : l.name;
      return `<tr class="sub"><th><span class="indent">${esc(l.name)}</span></th>${l.months.map((v, m) => cell(v, m, g.id, ln)).join('')}<td class="num has" ${g.id ? drill({ cat: g.id, ledger: ln, from: yFrom, to: yTo }) : ''}>${money(l.total)}</td></tr>`;
    }).join('') : '';
    return `<tr class="grp" data-open="${esc(g.id)}"><th><span class="caret ${open ? 'open' : ''}">${icon.right}</span><i class="dot" style="background:${safeColor(g.color)}"></i>${esc(g.name)}</th>
      ${g.months.map((v, m) => cell(v, m, g.id)).join('')}<td class="num strong has" ${g.id ? drill({ cat: g.id, from: yFrom, to: yTo }) : ''}>${money(g.total)}</td></tr>${ledgerRows}`;
  }).join('');
  $('#main').innerHTML = `<div class="page">
    ${reportHead(`${isExpense ? 'Expenses' : 'Income'} by sub-group and month · ${state.year}`, `<div class="year-step"><button class="icon-btn sm" data-ystep="-1" aria-label="Previous year">${icon.left}</button><strong>${state.year}</strong><button class="icon-btn sm" data-ystep="1" aria-label="Next year">${icon.right}</button></div>`)}
    <div class="totals">
      <div class="card stat"><div class="stat-label"><i class="dot ${isExpense ? 'expense' : 'income'}"></i>${isExpense ? 'Spent' : 'Earned'} in ${state.year}</div><div class="stat-value num ${isExpense ? 'expense' : 'income'}">${money(grand)}</div></div>
      <div class="card stat"><div class="stat-label">Monthly average</div><div class="stat-value num">${money(avg)}</div><div class="stat-sub">${monthsElapsed ? `over ${monthsElapsed} month${monthsElapsed === 1 ? '' : 's'}` : 'year not started'}</div></div>
      <div class="card stat hero-stat"><div class="stat-label">Biggest sub-group</div><div class="stat-value">${top ? esc(top.name) : '–'}</div><div class="stat-sub">${top ? money(top.total) : '&nbsp;'}</div></div>
    </div>
    ${sorted.length ? `<div class="card analytics-wrap"><table class="analytics">
      <thead><tr><th>Sub-group</th>${MONTHS.map((m) => `<th class="num">${m}</th>`).join('')}<th class="num">Total</th></tr></thead>
      <tbody>${rows}</tbody>
      <tfoot><tr><th>Total</th>${colTotals.map((v) => `<td class="num strong">${v ? compact(v) : '–'}</td>`).join('')}<td class="num strong">${money(grand)}</td></tr></tfoot>
    </table></div><p class="faint" style="margin-top:10px">Click a sub-group name to see its ledgers. Click any amount to open those entries.</p>`
      : emptyState(`No ${isExpense ? 'expenses' : 'income'} in ${state.year}`, 'Pick another year.')}
  </div>`;
  const main = $('#main');
  bindReportHead(main);
  $$('[data-ystep]', main).forEach((b) => b.addEventListener('click', () => { state.year += +b.dataset.ystep; state.monthly = null; renderView(false); }));
  $$('tr.grp', main).forEach((r) => r.addEventListener('click', () => {
    const id = r.dataset.open;
    if (state.analyticsOpen.has(id)) state.analyticsOpen.delete(id); else state.analyticsOpen.add(id);
    renderAnalytics(type);
  }));
}

/* ---- Transactions details ---- */

const DETAIL_GROUPS = [['month', 'Month'], ['date', 'Date'], ['tagging', 'Tagging'], ['subgroup', 'Sub-group'], ['ledger', 'Ledger'], ['account', 'Account'], ['none', 'No grouping']];

function detailKey(t, by) {
  switch (by) {
    case 'month': { const d = edDate(t.epochDay); return [d.getUTCFullYear() * 12 + d.getUTCMonth(), `${MONTHS_LONG[d.getUTCMonth()]} ${d.getUTCFullYear()}`]; }
    case 'date': return [t.epochDay, shortDate(t.epochDay)];
    case 'tagging': return [(t.legTag || '').toLowerCase(), t.legTag || 'Untagged'];
    case 'subgroup': return [t.type === 'TRANSFER' ? '~transfer' : (t.categoryName || ''), t.type === 'TRANSFER' ? 'Transfers' : (t.categoryName || 'No sub-group')];
    case 'ledger': return [t.type === 'TRANSFER' ? '~transfer' : (t.subcategory || t.categoryName || '').toLowerCase(), t.type === 'TRANSFER' ? 'Transfers' : (t.subcategory || t.categoryName || 'No ledger')];
    case 'account': return [t.legAccountName, t.legAccountName];
    default: return ['all', 'All entries'];
  }
}

// One line per account movement: income and expense are one line each, a transfer is two
// (the source account goes down by amount + fee, the destination goes up by amount).
// Each line carries its own side's tagging, so picking a tagging or an account gives that
// tagging's or account's running balance. Same rule as the phone report.
function accountLegs(t) {
  const base = { ...t };
  if (t.type === 'INCOME') return [{ ...base, legKey: t.id, legAccountId: t.accountId, legAccountName: t.accountName, legTag: t.tagging || '', v: t.amount }];
  if (t.type === 'EXPENSE') return [{ ...base, legKey: t.id, legAccountId: t.accountId, legAccountName: t.accountName, legTag: t.tagging || '', v: -t.amount }];
  return [
    { ...base, legKey: t.id + ':out', legAccountId: t.accountId, legAccountName: t.accountName, legTag: t.tagging || '', v: -(t.amount + (t.fee || 0)), legOther: t.toAccountName, legOut: true },
    { ...base, legKey: t.id + ':in', legAccountId: t.toAccountId, legAccountName: t.toAccountName, legTag: t.toTagging || '', v: t.amount, legOther: t.accountName, legOut: false },
  ];
}

function renderDetails() {
  const all = state.reportTx.items;
  const tags = Array.from(new Set(all.flatMap((t) => [t.tagging, t.toTagging]).filter(Boolean))).sort((a, b) => a.localeCompare(b));
  const picked = state.detailTags;
  const tagPick = picked.size ? Array.from(picked)[0] : '*';
  const accPick = state.detailAccount || '';
  const legs = all.filter((t) => state.detailType === 'ALL' || t.type === state.detailType).flatMap(accountLegs)
    .filter((l) => !picked.size || picked.has(l.legTag))
    .filter((l) => !accPick || l.legAccountId === accPick);
  const accOpts = Array.from(new Map(all.flatMap((t) => [[t.accountId, t.accountName], ...(t.toAccountId ? [[t.toAccountId, t.toAccountName]] : [])])).entries())
    .sort((x, y) => String(x[1]).localeCompare(String(y[1])));
  // Running total runs oldest to newest; the list can show either order.
  const chrono = legs.map((l, i) => [l, i]).sort((x, y) => x[0].epochDay - y[0].epochDay || x[1] - y[1]).map(([l]) => l);
  let run = 0;
  const running = new Map(chrono.map((l) => { run += l.v; return [l.legKey, run]; }));
  const ordered = state.detailNewest ? chrono.slice().reverse() : chrono;
  const by = state.detailGroup;
  const groups = new Map();
  ordered.forEach((l) => {
    const [k, label] = detailKey(l, by);
    if (!groups.has(k)) groups.set(k, { label, items: [], inc: 0, exp: 0 });
    const g = groups.get(k);
    g.items.push(l);
    if (l.v > 0) g.inc += l.v; else g.exp -= l.v;
  });
  let entries = Array.from(groups.entries());
  if (by === 'tagging' || by === 'subgroup' || by === 'ledger' || by === 'account') {
    const ord = structureOrder();
    const tagAt = new Map(state.boot.taggings.map((t, i) => [t.toLowerCase(), i]));
    const orderOf = ([, g]) => {
      const k = g.label.toLowerCase();
      if (by === 'account') return ord.accName.get(k);
      if (by === 'subgroup') return ord.catName.get(k);
      if (by === 'tagging') return tagAt.get(k);
      return undefined;
    };
    entries = sortRows(entries, { amount: ([, g]) => g.inc + g.exp, name: ([, g]) => g.label, order: orderOf });
  }
  const inc = chrono.reduce((s, l) => s + Math.max(0, l.v), 0);
  const exp = chrono.reduce((s, l) => s + Math.max(0, -l.v), 0);
  const showAcc = show('account');
  const showBal = show('balance');
  const dtCols = ['104px', 'minmax(0, 1fr)', ...(showAcc ? ['minmax(120px, 170px)'] : []), '128px', ...(showBal ? ['128px'] : [])].join(' ');
  const row = (l) => {
    const sub = l.type === 'TRANSFER'
      ? `${l.legOut ? 'To' : 'From'} ${esc(l.legOther || '')}${l.legOut && l.fee && show('fee') ? ` · fee ${money(l.fee)}` : ''}`
      : [show('subgroup') ? l.categoryName : '', show('ledger') ? l.subcategory : ''].filter(Boolean).map(esc).join(' / ');
    const extra = [show('note2') ? l.note2 : '', show('description') ? l.description : ''].filter((x) => x && String(x).trim()).map(esc).join(' · ');
    return `<button class="dt-row" data-id="${esc(l.id)}">
      <span class="faint">${shortDate(l.epochDay)}</span>
      <span class="dt-main"><span class="tx-title">${esc(l.note || txTitle(l))}</span><span class="dt-sub">${sub}${l.legTag && show('tagging') ? `<span class="pill tag">${esc(l.legTag)}</span>` : ''}</span>${extra ? `<span class="dt-sub">${extra}</span>` : ''}</span>
      ${showAcc ? `<span class="dt-acc">${esc(l.legAccountName || '')}</span>` : ''}
      <span class="num ${l.v >= 0 ? 'income' : 'expense'}">${money(Math.abs(l.v))}</span>
      ${showBal ? `<span class="num ${running.get(l.legKey) < 0 ? 'expense' : ''}">${money(Math.abs(running.get(l.legKey)))}</span>` : ''}
    </button>`;
  };
  const chronoAt = new Map(chrono.map((l, i) => [l.legKey, i]));
  const tail = 1 + (showBal ? 1 : 0);
  const body = entries.map(([k, g]) => {
    const open = by === 'none' || entries.length === 1 || state.detailOpen.has(String(k));
    const net = g.inc - g.exp;
    const last = g.items.reduce((a, l) => (!a || chronoAt.get(l.legKey) > chronoAt.get(a.legKey) ? l : a), null);
    const closing = last ? running.get(last.legKey) : 0;
    // The group line uses the same columns as its rows, so its total sits right above the Amount column.
    return `<div class="card dt-group" style="--dt-cols:${dtCols}">
      ${by === 'none' ? '' : `<button class="dt-head dt-grid" data-k="${esc(String(k))}"><span class="dt-label" style="grid-column:1 / -${tail + 1}"><span class="caret ${open ? 'open' : ''}">${icon.right}</span><strong>${esc(g.label)}</strong><span class="faint">${plural(g.items.length, 'line')}</span></span>
        <span class="num strong ${net < 0 ? 'expense' : 'income'}" title="In ${money(g.inc)} · out ${money(g.exp)}">${money(Math.abs(net))}</span>${showBal ? `<span class="num strong ${closing < 0 ? 'expense' : ''}" title="Running balance after the last line">${money(Math.abs(closing))}</span>` : ''}</button>`}
      ${open ? `<div class="dt-cols"><span>Date</span><span>Note 1</span>${showAcc ? '<span>Account</span>' : ''}<span class="num">Amount</span>${showBal ? '<span class="num">Cumulative</span>' : ''}</div>${g.items.map(row).join('')}` : ''}
    </div>`;
  }).join('');
  $('#main').innerHTML = `<div class="page">
    ${reportHead(`Every account movement with its running balance · ${rangeLabel()}`)}
    ${rangeControls()}
    ${state.range === 'month' ? monthStrip() : ''}
    <div class="chips dt-filters">
      ${choiceSelect('dt-type', 'Type', state.detailType, [['ALL', 'All'], ['EXPENSE', 'Expenses'], ['INCOME', 'Income'], ['TRANSFER', 'Transfers']], 'ALL')}
      ${choiceSelect('dt-tag', 'Tagging', tagPick, [['*', 'All'], ...tags.map((t) => [t, t]), ['', 'Untagged']], '*')}
      ${choiceSelect('dt-acc', 'Account', accPick, [['', 'All'], ...accOpts], '')}
      <label class="select-chip active"><span>Group by</span><select id="dt-group">${DETAIL_GROUPS.map(([k, l]) => `<option value="${k}" ${k === by ? 'selected' : ''}>${l}</option>`).join('')}</select></label>
      ${choiceSelect('dt-order', 'Dates', state.detailNewest ? 'new' : 'old', [['new', 'Newest first'], ['old', 'Oldest first']], 'new')}
      <button class="chip-btn" id="dt-fields">${icon.sliders}Fields</button>
      ${entries.length > 1 && by !== 'none' ? `<button class="chip-btn" id="dt-expand">${entries.every(([k]) => state.detailOpen.has(String(k))) ? 'Collapse all' : 'Expand all'}</button>` : ''}
    </div>
    <div class="totals">
      <div class="card stat"><div class="stat-label"><i class="dot income"></i>Money in</div><div class="stat-value num income">${money(inc)}</div></div>
      <div class="card stat"><div class="stat-label"><i class="dot expense"></i>Money out</div><div class="stat-value num expense">${money(exp)}</div></div>
      <div class="card stat hero-stat"><div class="stat-label">Net · ${plural(chrono.length, 'line')}</div><div class="stat-value num">${money(inc - exp)}</div></div>
    </div>
    ${body || emptyState('No entries match', 'Change the dates, type or taggings.')}
  </div>`;
  const main = $('#main');
  bindReportHead(main);
  bindRangeControls(main, () => renderView(false));
  bindMonthStrip(main);
  onChoice(main, 'dt-type', (v) => { state.detailType = v; renderDetails(); });
  onChoice(main, 'dt-tag', (v) => { picked.clear(); if (v !== '*') picked.add(v); renderDetails(); });
  onChoice(main, 'dt-acc', (v) => { state.detailAccount = v; renderDetails(); });
  $('#dt-group', main).addEventListener('change', (e) => { state.detailGroup = e.target.value; state.detailOpen.clear(); renderDetails(); });
  onChoice(main, 'dt-order', (v) => { state.detailNewest = v === 'new'; renderDetails(); });
  $('#dt-fields', main).addEventListener('click', fieldsForm);
  const ex = $('#dt-expand', main);
  if (ex) ex.addEventListener('click', () => {
    const allOpen = entries.every(([k]) => state.detailOpen.has(String(k)));
    state.detailOpen.clear();
    if (!allOpen) entries.forEach(([k]) => state.detailOpen.add(String(k)));
    renderDetails();
  });
  $$('.dt-head', main).forEach((b) => b.addEventListener('click', () => {
    const k = b.dataset.k;
    if (state.detailOpen.has(k)) state.detailOpen.delete(k); else state.detailOpen.add(k);
    renderDetails();
  }));
  $$('.dt-row', main).forEach((b) => b.addEventListener('click', () => openEntryById(b.dataset.id)));
}

function donut(items, total) {
  const size = 240; const r = 100; const inner = 64; const c = size / 2;
  if (!items.length || total <= 0) {
    return `<svg class="donut" width="${size}" height="${size}" viewBox="0 0 ${size} ${size}"><circle cx="${c}" cy="${c}" r="${(r + inner) / 2}" fill="none" stroke="var(--surface-3)" stroke-width="${r - inner}"/></svg>`;
  }
  const base = items.reduce((s, it) => s + Math.max(it.amount, 0), 0);
  let angle = -Math.PI / 2;
  const paths = items.map((it, i) => {
    if (!(it.amount > 0)) return ''; // a refund-only group has no slice
    const sweep = Math.max((it.amount / base) * Math.PI * 2, 0.0001);
    const a0 = angle; const a1 = angle + Math.min(sweep, Math.PI * 2 - 0.0001);
    angle += sweep;
    const large = a1 - a0 > Math.PI ? 1 : 0;
    const p = (rad, a) => `${(c + rad * Math.cos(a)).toFixed(2)} ${(c + rad * Math.sin(a)).toFixed(2)}`;
    const d = `M ${p(r, a0)} A ${r} ${r} 0 ${large} 1 ${p(r, a1)} L ${p(inner, a1)} A ${inner} ${inner} 0 ${large} 0 ${p(inner, a0)} Z`;
    return `<path d="${d}" fill="${safeColor(it.color)}" data-i="${i}" stroke="var(--surface)" stroke-width="2"><title>${esc(it.name)} · ${it.share}%</title></path>`;
  }).join('');
  return `<svg class="donut" width="${size}" height="${size}" viewBox="0 0 ${size} ${size}">${paths}</svg>`;
}

function renderStats() {
  const type = state.reportType;
  const rep = state.reports[type];
  const isExpense = type === 'EXPENSE';
  const ord = structureOrder();
  const items = sortRows(rep.items, { amount: (x) => x.amount, name: (x) => x.name, order: (x) => ord.cat.get(x.categoryId) });
  const maxMonth = Math.max(1, ...state.monthly.months.map((m) => Math.max(m.income, m.expense)));

  const rows = items.map((it, i) => {
    const color = safeColor(it.color);
    const open = state.openCategories.has(it.categoryId);
    const [sFrom, sTo] = monthBounds(state.year, state.month);
    const ledgerRows = sortRows(it.ledgers, { amount: (l) => l.amount, name: (l) => l.name, order: (l) => ord.ledger.get(`${it.categoryId}|${l.name.toLowerCase()}`) });
    const ledgers = open ? `<div class="brk-ledgers">${ledgerRows.map((l) => `<div class="mini-row three link-row" ${drill({ cat: it.categoryId, ledger: l.name === '(no ledger)' ? '' : l.name, from: sFrom, to: sTo })}><span class="name">${esc(l.name)}</span><span class="num">${money(l.amount)}</span><span class="go">${icon.right}</span></div>`).join('')}
      <div class="mini-row three link-row all-link" ${drill({ cat: it.categoryId, from: sFrom, to: sTo })}><span class="name">All ${esc(it.name)} entries</span><span></span><span class="go">${icon.right}</span></div></div>` : '';
    return `<button class="brk" data-cat="${esc(it.categoryId)}" data-i="${i}" aria-expanded="${open}">
        <span class="pct" style="background:color-mix(in srgb, ${color} 16%, transparent);color:${color}">${Math.round(it.share)}%</span>
        <span style="min-width:0"><span class="brk-name">${esc(it.name)}${it.mainGroup ? `<small>${esc(it.mainGroup)}</small>` : ''}</span>
          <span class="track"><i style="width:${Math.max(it.share, 1)}%;background:${color};animation-delay:${i * 40}ms"></i></span></span>
        <span class="brk-amt num">${money(it.amount)}<small>${it.count} ${it.count === 1 ? 'entry' : 'entries'}</small></span>
      </button>${ledgers}`;
  }).join('');

  const bars = state.monthly.months.map((m) => `
    <div class="bar-col ${m.month === state.month ? 'active' : ''}" data-m="${m.month}" title="${MONTHS_LONG[m.month]}: income ${money(m.income)}, expenses ${money(m.expense)}">
      <div class="bar-pair"><i class="in" style="height:${(m.income / maxMonth) * 100}%"></i><i class="out" style="height:${(m.expense / maxMonth) * 100}%"></i></div>
      <small>${MONTHS[m.month]}</small>
    </div>`).join('');
  const yearIncome = state.monthly.months.reduce((s, m) => s + m.income, 0);
  const yearExpense = state.monthly.months.reduce((s, m) => s + m.expense, 0);

  $('#main').innerHTML = `<div class="page">
    ${reportHead(`Income &amp; expense breakdown · ${MONTHS_LONG[state.month]} ${state.year}`)}
    ${monthStrip()}
    <div class="seg">
      <button class="income-tab ${!isExpense ? 'active' : ''}" data-type="INCOME">Income<strong class="num">${money(state.reports.INCOME.total)}</strong></button>
      <button class="expense-tab ${isExpense ? 'active' : ''}" data-type="EXPENSE">Expenses<strong class="num">${money(state.reports.EXPENSE.total)}</strong></button>
    </div>
    <div class="report-grid">
      <div class="card">
        <div class="donut-wrap">${donut(items, rep.total)}
          <div class="donut-center"><small>${isExpense ? 'Spent' : 'Earned'}</small><strong class="num">${compact(rep.total)}</strong></div>
        </div>
      </div>
      <div class="card" style="overflow:hidden">
        <div class="lvl lvl-main"><i class="bar" style="background:${isExpense ? 'var(--expense)' : 'var(--income)'}"></i>
          <span class="label">${isExpense ? 'Expenses' : 'Income'}<small>${plural(items.length, 'sub-group')} · click one to see its ledgers</small></span>
          <span class="amt num ${isExpense ? 'expense' : 'income'}">${money(rep.total)}</span></div>
        ${rows || `<div class="empty">No ${isExpense ? 'expenses' : 'income'} in ${MONTHS_LONG[state.month]}.</div>`}
      </div>
    </div>
    <div class="card card-pad" style="margin-top:20px">
      <div style="display:flex;align-items:center;gap:16px;margin-bottom:8px">
        <h3 class="card-title" style="margin:0">${state.year} by month</h3>
        <div class="legend"><span><i class="dot income"></i>Income ${money(yearIncome)}</span><span><i class="dot expense"></i>Expenses ${money(yearExpense)}</span></div>
      </div>
      <div class="bars">${bars}</div>
    </div>
  </div>`;

  const main = $('#main');
  bindReportHead(main);
  bindMonthStrip(main);
  $$('.seg button', main).forEach((b) => b.addEventListener('click', () => { state.reportType = b.dataset.type; renderStats(); }));
  $$('.bar-col', main).forEach((b) => b.addEventListener('click', () => setMonth(state.year, +b.dataset.m)));
  const svg = $('.donut', main);
  $$('.brk', main).forEach((b) => {
    b.addEventListener('click', () => {
      const id = b.dataset.cat;
      if (state.openCategories.has(id)) state.openCategories.delete(id); else state.openCategories.add(id);
      renderReports();
    });
    b.addEventListener('mouseenter', () => highlight(svg, b.dataset.i));
    b.addEventListener('mouseleave', () => highlight(svg, null));
  });
  $$('.donut path', main).forEach((p) => {
    p.addEventListener('mouseenter', () => highlight(svg, p.dataset.i));
    p.addEventListener('mouseleave', () => highlight(svg, null));
  });
}

function highlight(svg, index) {
  if (!svg) return;
  svg.classList.toggle('focus', index !== null);
  $$('path', svg).forEach((p) => p.classList.toggle('on', p.dataset.i === index));
}

/* ---------------------------------------------------------------- Entry drawer */

let drawerState = null;

function categoryList(type) {
  return (state.boot.categories[type === 'INCOME' ? 'income' : 'expense'] || []);
}

function accountChoices(selected) {
  const list = [];
  state.boot.accounts.mainGroups.forEach((mg) => mg.subGroups.forEach((sg) => sg.ledgers.forEach((l) => {
    list.push({ value: l.id, label: l.name, hint: `${mg.name} › ${sg.name}` });
  })));
  if (selected && !list.some((o) => o.value === selected)) list.unshift({ value: selected, label: '(archived account)', hint: '' });
  return list;
}

const LEDGER_SEP = '|';

function ledgerKey(categoryId, ledger) {
  return `${categoryId}${LEDGER_SEP}${ledger || ''}`;
}

function splitLedgerValue(value) {
  if (!value) return { categoryId: '', subcategory: '' };
  const i = value.indexOf(LEDGER_SEP);
  return i < 0 ? { categoryId: value, subcategory: '' } : { categoryId: value.slice(0, i), subcategory: value.slice(i + 1) };
}

// Income and expense entries pick one ledger; its sub-group comes with it.
// A sub-group without ledgers can be picked on its own.
function ledgerChoices(type, categoryId, selected) {
  const list = [];
  categoryList(type).forEach((mg) => mg.subGroups.forEach((sg) => {
    const group = mg.name && mg.name !== 'General' ? ` · ${mg.name}` : '';
    if (sg.ledgers.length) {
      sg.ledgers.forEach((l) => list.push({ value: ledgerKey(sg.id, l), label: l, hint: `${sg.name}${group}`, search: `${l} ${sg.name} ${mg.name}`, color: sg.color }));
    } else {
      list.push({ value: ledgerKey(sg.id, ''), label: sg.name, hint: `Sub-group${group}`, search: `${sg.name} ${mg.name}`, color: sg.color });
    }
  }));
  if (categoryId) {
    const key = ledgerKey(categoryId, selected).toLowerCase();
    if (!list.some((o) => o.value.toLowerCase() === key)) {
      const sg = categoryList(type).flatMap((mg) => mg.subGroups).find((x) => x.id === categoryId);
      list.unshift({ value: ledgerKey(categoryId, selected), label: selected || (sg ? sg.name : 'Ledger'), hint: sg ? `${sg.name} · not in the list any more` : 'Not in the list any more' });
    }
  }
  return list;
}

// A text box that filters a list as you type. The picked value sits in a hidden input with the given id.
function comboHtml(id, label, choices, selected, placeholder) {
  const wanted = String(selected || '').toLowerCase();
  const pick = selected ? choices.find((o) => o.value === selected) || choices.find((o) => o.value.toLowerCase() === wanted) : null;
  return `<div class="field combo" data-combo="${id}">
    <label for="${id}-text">${label}</label>
    <input type="hidden" id="${id}" value="${esc(pick ? pick.value : '')}">
    <div class="combo-box">
      <input id="${id}-text" role="combobox" aria-expanded="false" aria-autocomplete="list" aria-controls="${id}-list" autocomplete="off" spellcheck="false"
        placeholder="${esc(placeholder)}" value="${esc(pick ? pick.label : '')}">
      <svg class="combo-caret" viewBox="0 0 24 24" width="16" height="16" aria-hidden="true"><path d="m6 9 6 6 6-6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/></svg>
    </div>
    <div class="combo-list hidden" id="${id}-list" role="listbox"></div>
    <span class="combo-hint">${esc(pick && pick.hint ? pick.hint : '')}</span>
  </div>`;
}

function bindCombo(root, id, choices, onPick) {
  const wrap = $(`[data-combo="${id}"]`, root);
  if (!wrap) return;
  const hidden = $('#' + id, wrap);
  const text = $(`#${id}-text`, wrap);
  const hint = $('.combo-hint', wrap);
  const list = $(`#${id}-list`, wrap);
  let shown = [];
  let active = 0;
  const isOpen = () => !list.classList.contains('hidden');
  const current = () => choices.find((o) => o.value === hidden.value);
  const highlightActive = () => {
    $$('.combo-opt', list).forEach((el, i) => el.classList.toggle('active', i === active));
    const a = $('.combo-opt.active', list);
    if (a) a.scrollIntoView({ block: 'nearest' });
  };
  const show = (query) => {
    const words = query.toLowerCase().split(/\s+/).filter(Boolean);
    shown = choices.filter((o) => {
      const hay = (o.search || `${o.label} ${o.hint || ''}`).toLowerCase();
      return words.every((w) => hay.includes(w));
    });
    // Names that start with what was typed come first.
    if (words.length) {
      const first = words[0];
      shown.sort((x, y) => Number(!x.label.toLowerCase().startsWith(first)) - Number(!y.label.toLowerCase().startsWith(first)));
    }
    shown = shown.slice(0, 200);
    const cur = hidden.value;
    active = words.length ? 0 : Math.max(0, shown.findIndex((o) => o.value === cur));
    list.innerHTML = shown.length
      ? shown.map((o, i) => `<div class="combo-opt ${o.value === cur ? 'picked' : ''}" role="option" data-i="${i}">
          ${o.color ? `<i class="dot" style="background:${safeColor(o.color)}"></i>` : ''}<span class="combo-label">${esc(o.label)}</span><small>${esc(o.hint || '')}</small></div>`).join('')
      : '<div class="combo-empty">No match. Add it on the Accounts or Income &amp; Expenses page.</div>';
    list.classList.remove('hidden');
    text.setAttribute('aria-expanded', 'true');
    highlightActive();
  };
  const close = () => {
    list.classList.add('hidden');
    text.setAttribute('aria-expanded', 'false');
    const c = current();
    text.value = c ? c.label : '';
    hint.textContent = c && c.hint ? c.hint : '';
  };
  const choose = (o) => {
    hidden.value = o.value;
    text.value = o.label;
    hint.textContent = o.hint || '';
    list.classList.add('hidden');
    text.setAttribute('aria-expanded', 'false');
    if (onPick) onPick(o);
  };
  text.addEventListener('focus', () => { text.select(); show(''); });
  text.addEventListener('click', () => { if (!isOpen()) show(''); });
  text.addEventListener('input', () => { hint.textContent = ''; show(text.value); });
  text.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      if (!isOpen()) show('');
      else if (shown.length) { active = (active + 1) % shown.length; highlightActive(); }
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      if (shown.length) { active = (active - 1 + shown.length) % shown.length; highlightActive(); }
    } else if (e.key === 'Enter') {
      if (isOpen() && shown[active]) { e.preventDefault(); e.stopPropagation(); choose(shown[active]); }
    } else if (e.key === 'Escape') {
      if (isOpen()) { e.preventDefault(); e.stopPropagation(); close(); }
    } else if (e.key === 'Tab') {
      if (isOpen() && text.value.trim() && text.value !== (current() || {}).label && shown[active]) choose(shown[active]);
      else close();
    }
  });
  list.addEventListener('mousedown', (e) => {
    e.preventDefault();
    const el = e.target.closest('.combo-opt');
    if (el) choose(shown[+el.dataset.i]);
  });
  text.addEventListener('blur', () => setTimeout(() => { if (isOpen()) close(); }, 0));
}

function ensureDrawer() {
  if ($('#drawer')) return;
  document.body.insertAdjacentHTML('beforeend', `
    <div class="scrim hidden" id="scrim"></div>
    <aside class="drawer hidden" id="drawer" role="dialog" aria-modal="true" aria-labelledby="drawer-title">
      <form id="entry-form" style="display:contents" autocomplete="off">
        <div class="drawer-head"><h2 id="drawer-title">New entry</h2><span style="flex:1"></span><button type="button" class="icon-btn" id="drawer-close" aria-label="Close">${icon.close}</button></div>
        <div class="drawer-body" id="drawer-body"></div>
        <div class="drawer-foot">
          <button type="button" class="btn btn-danger hidden" id="delete-btn">Delete</button>
          <button type="button" class="btn hidden" id="copy-btn" title="Copy this entry (C)">${icon.copy}Copy</button>
          <span class="spacer"></span>
          <button type="button" class="btn" id="cancel-btn">Cancel</button>
          <button type="submit" class="btn btn-primary" id="save-btn">Save</button>
        </div>
      </form>
    </aside>`);
  $('#scrim').addEventListener('click', () => closeDrawer());
  $('#drawer-close').addEventListener('click', () => closeDrawer());
  $('#cancel-btn').addEventListener('click', () => closeDrawer());
  $('#entry-form').addEventListener('submit', (e) => { e.preventDefault(); saveEntry(); });
  $('#delete-btn').addEventListener('click', deleteEntry);
  $('#copy-btn').addEventListener('click', copyEntry);
}

function copyEntry() {
  if (!drawerState || !drawerState.id) return;
  captureForm();
  const copy = { ...drawerState.values, id: null, repeat: null, epochDay: state.boot.today };
  drawerState = { id: null, type: drawerState.type, deleteArmed: false, values: copy, copiedFrom: true };
  $('#drawer-title').textContent = 'Copy entry';
  $('#delete-btn').classList.add('hidden');
  $('#copy-btn').classList.add('hidden');
  renderDrawerBody();
  toast('Copied. Pick the date and save.');
  setTimeout(() => { const a = $('#f-date'); if (a) a.focus(); }, 60);
}

function openDrawer(tx, prefill = null) {
  ensureDrawer();
  const [from, to] = currentRange();
  const today = state.boot.today;
  const defaultDay = today >= from && today <= to ? today : from;
  drawerState = {
    id: tx ? tx.id : null,
    type: tx ? tx.type : 'EXPENSE',
    deleteArmed: false,
    values: tx ? { ...tx } : { epochDay: defaultDay, amount: '', fee: 0, favorite: false, ...(prefill || {}) },
  };
  $('#drawer-title').textContent = tx ? 'Edit entry' : 'New entry';
  $('#delete-btn').classList.toggle('hidden', !tx);
  $('#copy-btn').classList.toggle('hidden', !tx);
  $('#delete-btn').textContent = 'Delete';
  renderDrawerBody();
  const scrim = $('#scrim');
  const drawer = $('#drawer');
  scrim.classList.remove('hidden');
  drawer.classList.remove('hidden');
  requestAnimationFrame(() => { scrim.classList.add('open'); drawer.classList.add('open'); });
  setTimeout(() => { const a = $('#f-amount'); if (a) { a.focus(); a.select(); } }, 60);
}

function captureForm() {
  if (!drawerState || !$('#f-amount')) return;
  const v = drawerState.values;
  const val = (id) => { const el = $(id); return el ? el.value : undefined; };
  v.amount = val('#f-amount');
  v.epochDay = inputToEd(val('#f-date')) ?? v.epochDay;
  v.accountId = val('#f-account');
  v.toAccountId = val('#f-to-account') ?? v.toAccountId;
  v.fee = val('#f-fee') ?? v.fee;
  const ledger = val('#f-ledger');
  if (ledger !== undefined) {
    const parts = splitLedgerValue(ledger);
    v.categoryId = parts.categoryId;
    v.subcategory = parts.subcategory;
  }
  v.note = val('#f-note');
  v.note2 = val('#f-note2');
  v.tagging = val('#f-tag');
  v.toTagging = val('#f-to-tag') ?? v.toTagging;
  v.description = val('#f-desc');
  v.favorite = $('#f-fav').checked;
}

function renderDrawerBody() {
  const s = drawerState;
  const v = s.values;
  const isTransfer = s.type === 'TRANSFER';
  const tags = state.boot.taggings.map((t) => `<option value="${esc(t)}">`).join('');
  $('#drawer-body').innerHTML = `
    <div class="type-seg" role="tablist">
      ${['EXPENSE', 'INCOME', 'TRANSFER'].map((t) => `<button type="button" data-type="${t}" class="${s.type === t ? 'on' : ''}" role="tab" aria-selected="${s.type === t}">${TYPE_LABEL[t]}</button>`).join('')}
    </div>
    <div class="amount-box ${s.type.toLowerCase()}">
      <label for="f-amount">Amount</label>
      <input id="f-amount" inputmode="decimal" placeholder="0.00" value="${esc(v.amount === '' ? '' : v.amount)}" required>
    </div>
    <div class="form-stack">
      <div class="field"><label for="f-date">Date</label><input id="f-date" type="date" value="${edToInput(v.epochDay)}" required></div>
      <div class="field-pair">
        ${comboHtml('f-account', isTransfer ? 'From account' : 'Account', accountChoices(v.accountId), v.accountId, 'Type to search accounts')}
        <div class="field"><label for="f-tag">${isTransfer ? 'From tagging' : 'Tagging'}</label><input id="f-tag" list="tag-list" maxlength="60" value="${esc(v.tagging)}" placeholder="None"></div>
      </div>
      ${isTransfer ? `
        <div class="field-pair">
          ${comboHtml('f-to-account', 'To account', accountChoices(v.toAccountId), v.toAccountId, 'Type to search accounts')}
          <div class="field"><label for="f-to-tag">To tagging</label><input id="f-to-tag" list="tag-list" maxlength="60" value="${esc(v.toTagging)}" placeholder="None"></div>
        </div>
        <div class="field"><label for="f-fee">Transfer fee</label><input id="f-fee" inputmode="decimal" placeholder="0.00" value="${esc(v.fee || '')}"></div>
      ` : comboHtml('f-ledger', s.type === 'INCOME' ? 'Income ledger' : 'Expense ledger', ledgerChoices(s.type, v.categoryId, v.subcategory), v.categoryId ? ledgerKey(v.categoryId, v.subcategory) : '', 'Type to search ledgers')}
      <div class="field"><label for="f-note">Note 1</label><input id="f-note" maxlength="140" value="${esc(v.note)}" placeholder="What was it?"></div>
      <div class="field"><label for="f-note2">Note 2</label><input id="f-note2" maxlength="140" value="${esc(v.note2)}"></div>
      <div class="field"><label for="f-desc">Description</label><textarea id="f-desc" maxlength="500">${esc(v.description)}</textarea></div>
      <label class="check field"><input type="checkbox" id="f-fav" ${v.favorite ? 'checked' : ''}> Favourite ★</label>
    </div>
    <datalist id="tag-list">${tags}</datalist>
    ${v.repeat ? `<p class="faint" style="font-size:13px;margin-top:14px">Repeats: ${esc(v.repeat)}. Repeat rules are changed on the phone.</p>` : ''}
    <div class="form-error" id="form-error"></div>`;

  $$('.type-seg button').forEach((b) => b.addEventListener('click', () => {
    captureForm();
    if (s.type !== b.dataset.type) {
      const wasTransfer = s.type === 'TRANSFER';
      s.type = b.dataset.type;
      if (!wasTransfer && s.type !== 'TRANSFER') { s.values.categoryId = ''; s.values.subcategory = ''; }
    }
    renderDrawerBody();
  }));
  const body = $('#drawer-body');
  bindCombo(body, 'f-account', accountChoices(v.accountId));
  bindCombo(body, 'f-to-account', accountChoices(v.toAccountId));
  bindCombo(body, 'f-ledger', ledgerChoices(s.type, v.categoryId, v.subcategory));
}

async function saveEntry() {
  if (!drawerState) return;
  captureForm();
  const v = drawerState.values;
  const amount = parseFloat(String(v.amount).replace(/,/g, '').replace('\u2212', '-'));
  const err = $('#form-error');
  if (!(Math.abs(amount) >= 0.005)) { err.textContent = 'Enter an amount other than zero.'; $('#f-amount').focus(); return; }
  if (!v.accountId) { err.textContent = 'Pick an account.'; return; }
  const body = {
    type: drawerState.type,
    amount,
    epochDay: v.epochDay,
    accountId: v.accountId,
    note: v.note || '',
    note2: v.note2 || '',
    tagging: v.tagging || '',
    description: v.description || '',
    favorite: !!v.favorite,
  };
  if (drawerState.type === 'TRANSFER') {
    if (!v.toAccountId) { err.textContent = 'Pick the account the money goes to.'; return; }
    if (v.toAccountId === v.accountId) {
      const a = (v.tagging || '').trim(); const b = (v.toTagging || '').trim();
      if (!a || !b || a.toLowerCase() === b.toLowerCase()) {
        err.textContent = 'Within one account, give From and To two different taggings (for example Home → Trip). Otherwise pick another account.';
        return;
      }
    }
    body.toAccountId = v.toAccountId;
    body.fee = parseFloat(String(v.fee || '0').replace(/,/g, '')) || 0;
    body.toTagging = v.toTagging || '';
  } else {
    body.categoryId = v.categoryId || '';
    body.subcategory = v.subcategory || '';
  }
  const btn = $('#save-btn');
  btn.disabled = true;
  try {
    if (drawerState.id) await api('/transactions/' + encodeURIComponent(drawerState.id), { method: 'PUT', body });
    else await api('/transactions', { method: 'POST', body });
    toast(drawerState.id ? 'Entry updated' : drawerState.copiedFrom ? 'Entry copied' : 'Entry added');
    const ed = body.epochDay;
    closeDrawer();
    const d = edDate(ed);
    if (state.range === 'month' && (d.getUTCFullYear() !== state.year || d.getUTCMonth() !== state.month)) {
      state.year = d.getUTCFullYear(); state.month = d.getUTCMonth(); state.monthly = null;
    }
    await refresh(false);
  } catch (e) {
    if (e instanceof AuthError) { handleError(e); return; }
    err.textContent = e.message;
  } finally {
    btn.disabled = false;
  }
}

async function deleteEntry() {
  if (!drawerState || !drawerState.id) return;
  const btn = $('#delete-btn');
  if (!drawerState.deleteArmed) {
    drawerState.deleteArmed = true;
    btn.textContent = 'Click again to delete';
    setTimeout(() => { if (drawerState) { drawerState.deleteArmed = false; btn.textContent = 'Delete'; } }, 3500);
    return;
  }
  try {
    await api('/transactions/' + encodeURIComponent(drawerState.id), { method: 'DELETE' });
    toast('Entry deleted');
    closeDrawer();
    await refresh(false);
  } catch (e) {
    handleError(e);
  }
}

function closeDrawer(immediate = false) {
  const scrim = $('#scrim');
  const drawer = $('#drawer');
  drawerState = null;
  if (!drawer) return;
  scrim.classList.remove('open');
  drawer.classList.remove('open');
  const hide = () => { scrim.classList.add('hidden'); drawer.classList.add('hidden'); };
  if (immediate) hide(); else setTimeout(hide, 260);
}

/* ---------------------------------------------------------------- Refresh & keys */

async function refresh(announce, onlyIfChanged = false) {
  if (state.loading) return;
  state.loading = true;
  try {
    const fresh = await api('/bootstrap');
    const same = state.boot && fresh.revision != null && fresh.revision === state.boot.revision && fresh.today === state.boot.today;
    state.boot = fresh;
    // The automatic check redraws only when something changed on the phone, so a page being read
    // or hovered is never disturbed (and the phone is not asked for the same entries again).
    if (onlyIfChanged && same) return;
    state.monthly = null;
    await renderView(false);
    if (announce) toast('Up to date with the phone');
  } catch (e) {
    handleError(e);
  } finally {
    state.loading = false;
  }
}

function typing(e) {
  const t = e.target;
  return t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.tagName === 'SELECT' || t.isContentEditable);
}

document.addEventListener('keydown', (e) => {
  if (!state.boot || !$('#main')) return;
  if ($('#modal')) { if (e.key === 'Escape') closeModal(); return; }
  if (drawerState) {
    if (e.key === 'Escape') { e.preventDefault(); closeDrawer(); }
    if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) { e.preventDefault(); saveEntry(); }
    if ((e.key === 'c' || e.key === 'C') && !typing(e) && !e.ctrlKey && !e.metaKey && drawerState.id) { e.preventDefault(); copyEntry(); }
    return;
  }
  if (typing(e) || e.ctrlKey || e.metaKey || e.altKey) {
    if (e.key === 'Escape' && e.target.id === 'search') e.target.blur();
    return;
  }
  if (e.key === 'n' || e.key === 'N') { e.preventDefault(); openDrawer(null); }
  else if (e.key === '/') { const s = $('#search'); if (s) { e.preventDefault(); s.focus(); } }
  else if (e.key === 'ArrowLeft' && $('.months')) stepMonth(-1);
  else if (e.key === 'ArrowRight' && $('.months')) stepMonth(1);
  else if (/^[1-6]$/.test(e.key)) go(VIEWS[+e.key - 1]);
});

// Pick up changes made on the phone: when the tab comes back into view, and every 20 seconds.
const idle = () => !document.hidden && state.boot && !drawerState && !$('#modal') && $('#main') && !(document.activeElement && ['INPUT', 'SELECT', 'TEXTAREA'].includes(document.activeElement.tagName));
document.addEventListener('visibilitychange', () => { if (idle()) refresh(false, true); });
setInterval(() => { if (idle()) refresh(false, true); }, 20000);

/* ---------------------------------------------------------------- Start */

async function startApp() {
  state.boot = await api('/bootstrap');
  const code = state.boot.settings.currencyCode;
  numberFormat = new Intl.NumberFormat(code === 'INR' ? 'en-IN' : 'en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  if (!state.year) {
    const today = edDate(state.boot.today);
    state.year = today.getUTCFullYear();
    state.month = today.getUTCMonth();
  }
  document.title = state.appName;
  renderShell();
  const fromHash = location.hash.replace('#', '');
  go(VIEWS.includes(fromHash) ? fromHash : 'transactions');
}

(async function init() {
  applyTheme(localStorage.getItem('ml-theme'));
  window.matchMedia('(prefers-color-scheme: light)').addEventListener('change', () => applyTheme(localStorage.getItem('ml-theme')));
  try {
    const session = await api('/session');
    state.appName = session.appName || state.appName;
    if (session.authenticated) await startApp(); else renderLogin();
  } catch (e) {
    if (e instanceof AuthError) renderLogin();
    else $('#app').innerHTML = `<div class="login"><div class="login-card"><div class="logo">${icon.logo}</div><h1>Can't reach the phone</h1><p>${esc(e.message)}</p></div></div>`;
  }
})();
