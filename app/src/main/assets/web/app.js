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
};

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
function money(n) { return numberFormat.format(Number(n) || 0); }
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
        <button class="nav-item" data-view="reports">${icon.chart}<span>Reports</span><kbd>3</kbd></button>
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

function go(view) {
  state.view = view;
  history.replaceState(null, '', '#' + view);
  $$('.nav-item[data-view]').forEach((b) => b.classList.toggle('active', b.dataset.view === view));
  renderView(true);
}

async function renderView(showSkeleton) {
  const main = $('#main');
  if (!main) return;
  if (showSkeleton) main.innerHTML = skeleton();
  try {
    if (state.view === 'accounts') {
      renderAccounts();
    } else if (state.view === 'reports') {
      await loadReports();
      renderReports();
    } else {
      await loadTransactions();
      renderTransactions();
    }
  } catch (err) {
    handleError(err);
  }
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
      ${MONTHS[m]}<small>${active ? y : "'" + String(y).slice(2)}</small></button>`);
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
  if (state.view === 'accounts') return;
  renderView(false);
}

/* ---------------------------------------------------------------- Transactions */

async function loadTransactions() {
  const [from, to] = monthBounds(state.year, state.month);
  state.txData = await api(`/transactions?from=${from}&to=${to}`);
}

function visibleTransactions() {
  const q = state.query.trim().toLowerCase();
  return state.txData.items.filter((t) => {
    if (state.typeFilter === 'FAV' && !t.favorite) return false;
    if (['INCOME', 'EXPENSE', 'TRANSFER'].includes(state.typeFilter) && t.type !== state.typeFilter) return false;
    if (!q) return true;
    return [t.note, t.note2, t.description, t.subcategory, t.tagging, t.toTagging, t.accountName, t.toAccountName, t.categoryName, money(t.amount)]
      .some((v) => v && String(v).toLowerCase().includes(q));
  });
}

function txTitle(t) {
  return t.note || t.subcategory || t.categoryName || (t.type === 'TRANSFER' ? 'Transfer' : TYPE_LABEL[t.type]);
}

function txRow(t) {
  const color = safeColor(t.categoryColor, t.type === 'INCOME' ? '#2FC7B2' : '#8C7BFF');
  const avatar = t.type === 'TRANSFER'
    ? `<div class="avatar" style="background:var(--surface-3);color:var(--text-2)">${icon.swap}</div>`
    : `<div class="avatar" style="background:color-mix(in srgb, ${color} 18%, transparent);color:${color}">${esc((t.categoryName || txTitle(t)).trim().charAt(0).toUpperCase() || '•')}</div>`;
  const route = t.type === 'TRANSFER'
    ? `${esc(t.accountName)} → ${esc(t.toAccountName)}`
    : `${esc(t.accountName)}${t.categoryName ? ' · ' + esc(t.categoryName) + (t.subcategory && t.subcategory !== txTitle(t) ? ' / ' + esc(t.subcategory) : '') : ''}`;
  const typeClass = t.type.toLowerCase();
  return `<button class="tx row-grid" data-id="${esc(t.id)}">
    ${avatar}
    <div class="tx-main">
      <div class="tx-title">${esc(txTitle(t))}${t.favorite ? '<span class="star" title="Favourite">★</span>' : ''}</div>
      <div class="tx-meta">
        <span class="pill ${typeClass}">${TYPE_LABEL[t.type]}</span>
        ${t.tagging ? `<span class="pill tag">${esc(t.tagging)}</span>` : ''}
        ${t.repeat ? `<span class="pill repeat">${esc(t.repeat)}</span>` : ''}
        <span class="route">${route}</span>
      </div>
    </div>
    <div class="tx-amount num ${t.type === 'TRANSFER' ? 'transfer' : typeClass}">${money(t.amount)}${t.fee > 0 ? `<small>fee ${money(t.fee)}</small>` : ''}</div>
  </button>`;
}

function renderTransactions() {
  const d = state.txData;
  const list = visibleTransactions();
  const byDay = new Map();
  list.forEach((t) => { if (!byDay.has(t.epochDay)) byDay.set(t.epochDay, []); byDay.get(t.epochDay).push(t); });
  const today = state.boot.today;

  const days = Array.from(byDay.entries()).map(([ed, items], i) => {
    const date = edDate(ed);
    const income = items.filter((t) => t.type === 'INCOME').reduce((s, t) => s + t.amount, 0);
    const expense = items.filter((t) => t.type === 'EXPENSE').reduce((s, t) => s + t.amount, 0);
    const label = ed === today ? `Today · ${WEEKDAYS[date.getUTCDay()]}` : ed === today - 1 ? `Yesterday · ${WEEKDAYS[date.getUTCDay()]}` : WEEKDAYS[date.getUTCDay()];
    const total = expense > 0
      ? `<span class="expense">${money(expense)}</span>${income > 0 ? `<small class="income">+${money(income)}</small>` : ''}`
      : income > 0 ? `<span class="income">${money(income)}</span>` : '<span class="faint">—</span>';
    return `<section class="day" style="animation-delay:${Math.min(i, 8) * 25}ms">
      <div class="day-head row-grid">
        <div class="day-num num">${String(date.getUTCDate()).padStart(2, '0')}</div>
        <div><div class="day-title">${label}</div><div class="day-sub">${MONTHS[date.getUTCMonth()]} ${date.getUTCFullYear()} · ${items.length} ${items.length === 1 ? 'entry' : 'entries'}</div></div>
        <div class="day-total num">${total}</div>
      </div>
      <div class="tx-list">${items.map(txRow).join('')}</div>
    </section>`;
  }).join('');

  const net = d.net;
  const topSpend = topCategories(d.items);
  const filters = [['ALL', 'All'], ['EXPENSE', 'Expenses'], ['INCOME', 'Income'], ['TRANSFER', 'Transfers'], ['FAV', '★ Favourites']];

  $('#main').innerHTML = `<div class="page">
    <div class="page-head">
      <div>
        <div class="eyebrow">${MONTHS[state.month]} ${state.year} · ${d.count} ${d.count === 1 ? 'entry' : 'entries'}</div>
        <h1 class="page-title">Transactions</h1>
      </div>
      <div class="page-actions">
        <label class="search">${icon.search}<input id="search" type="search" placeholder="Search notes, accounts, amounts" value="${esc(state.query)}"><kbd>/</kbd></label>
        <button class="icon-btn" id="refresh" title="Refresh from phone">${icon.refresh}</button>
        <button class="btn btn-primary" id="new-entry">${icon.plus}New entry</button>
      </div>
    </div>
    ${monthStrip()}
    <div class="split">
      <div>
        <div class="chips">${filters.map(([k, l]) => `<button class="chip-btn ${state.typeFilter === k ? 'active' : ''}" data-filter="${k}">${l}</button>`).join('')}</div>
        <div id="days">${days || emptyState(state.query || state.typeFilter !== 'ALL' ? 'No entries match' : 'No entries this month', state.query || state.typeFilter !== 'ALL' ? 'Try another search or filter.' : 'Add one here or on the phone. It shows up in both places.')}</div>
      </div>
      <aside class="aside">
        <div class="hero">
          <div class="hero-label">Net for ${MONTHS[state.month]} ${state.year}</div>
          <div class="hero-value num">${money(net)}<span class="badge">${net >= 0 ? 'Surplus' : 'Deficit'}</span></div>
          <div class="hero-split">
            <div><span><i class="dot income"></i>Income</span><strong class="num">${money(d.income)}</strong></div>
            <div><span><i class="dot expense"></i>Expenses</span><strong class="num">${money(d.expense)}</strong></div>
          </div>
        </div>
        <div class="card card-pad">
          <h3 class="card-title">Top spending</h3>
          ${topSpend.length ? topSpend.map((c) => `<div class="mini-row"><i class="dot" style="background:${safeColor(c.color)}"></i><span class="name">${esc(c.name)}</span><span class="num">${money(c.amount)}</span></div>`).join('') : '<div class="faint">No expenses this month.</div>'}
        </div>
        <div class="card card-pad">
          <h3 class="card-title">Shortcuts</h3>
          <div class="shortcuts"><kbd>N</kbd><span>New entry</span><kbd>/</kbd><span>Search</span><kbd>← →</kbd><span>Previous / next month</span><kbd>1 2 3</kbd><span>Switch page</span><kbd>Ctrl ↵</kbd><span>Save entry</span></div>
        </div>
      </aside>
    </div>
  </div>`;

  const main = $('#main');
  bindMonthStrip(main);
  $('#new-entry').addEventListener('click', () => openDrawer(null));
  $('#refresh').addEventListener('click', () => refresh(true));
  const search = $('#search');
  search.addEventListener('input', () => {
    state.query = search.value;
    const pos = search.selectionStart;
    renderTransactions();
    const again = $('#search');
    again.focus();
    again.setSelectionRange(pos, pos);
  });
  $$('[data-filter]', main).forEach((b) => b.addEventListener('click', () => { state.typeFilter = b.dataset.filter; renderTransactions(); }));
  $$('.tx', main).forEach((row) => row.addEventListener('click', () => {
    const tx = state.txData.items.find((t) => t.id === row.dataset.id);
    if (tx) openDrawer(tx);
  }));
}

function topCategories(items) {
  const map = new Map();
  items.filter((t) => t.type === 'EXPENSE').forEach((t) => {
    const key = t.categoryId || '-';
    const e = map.get(key) || { name: t.categoryName || 'Uncategorised', color: t.categoryColor, amount: 0 };
    e.amount += t.amount;
    map.set(key, e);
  });
  return Array.from(map.values()).sort((a, b) => b.amount - a.amount).slice(0, 5);
}

function emptyState(title, text) {
  return `<div class="card empty"><div class="empty-icon">${icon.empty}</div><h3>${esc(title)}</h3><div>${esc(text)}</div></div>`;
}

/* ---------------------------------------------------------------- Accounts */

function renderAccounts() {
  const a = state.boot.accounts;
  const amountClass = (n) => (n < 0 ? 'neg' : '');
  const trees = a.mainGroups.map((mg) => {
    const barColor = mg.nature === 'LIABILITY' ? 'var(--expense)' : 'var(--income)';
    const subs = mg.subGroups.map((sg) => {
      const collapsed = state.collapsed.has(sg.id);
      const ledgers = collapsed ? '' : sg.ledgers.map((l) => `
        <div class="lvl lvl-leaf"><i class="node"></i><span class="label">${esc(l.name)}</span><span class="amt num ${amountClass(l.balance)}">${money(l.balance)}</span></div>`).join('');
      return `<button class="lvl lvl-sub ${collapsed ? 'collapsed' : ''}" data-sub="${esc(sg.id)}" aria-expanded="${!collapsed}">
          ${icon.chevron}<span class="label">${esc(sg.name)}<small>${sg.ledgers.length} ${sg.ledgers.length === 1 ? 'ledger' : 'ledgers'}</small></span>
          <span class="amt num ${amountClass(sg.total)}">${money(sg.total)}</span></button>${ledgers}`;
    }).join('');
    return `<section class="card tree-card">
      <div class="lvl lvl-main"><i class="bar" style="background:${barColor}"></i><span class="label">${esc(mg.name)}<small>${mg.subGroups.length} sub-groups</small></span><span class="amt num ${amountClass(mg.total)}">${money(mg.total)}</span></div>
      ${subs || '<div class="lvl lvl-leaf"><i class="node"></i><span class="label faint">No sub-groups yet</span><span></span></div>'}
    </section>`;
  }).join('');

  $('#main').innerHTML = `<div class="page">
    <div class="page-head">
      <div><div class="eyebrow">Balances today</div><h1 class="page-title">Accounts</h1></div>
      <div class="page-actions">
        <button class="icon-btn" id="refresh" title="Refresh from phone">${icon.refresh}</button>
        <button class="btn" id="toggle-all">Collapse all</button>
      </div>
    </div>
    <div class="totals">
      <div class="card stat"><div class="stat-label"><i class="dot income"></i>Assets</div><div class="stat-value num">${money(a.totalAssets)}</div></div>
      <div class="card stat"><div class="stat-label"><i class="dot expense"></i>Liabilities</div><div class="stat-value num">${money(a.totalLiabilities)}</div></div>
      <div class="card stat hero-stat"><div class="stat-label">Net worth</div><div class="stat-value num">${money(a.netWorth)}</div></div>
    </div>
    <div class="tree">${trees || emptyState('No accounts yet', 'Create accounts on the phone first.')}</div>
  </div>`;

  const allSubIds = a.mainGroups.flatMap((mg) => mg.subGroups.map((s) => s.id));
  const anyOpen = allSubIds.some((id) => !state.collapsed.has(id));
  $('#toggle-all').textContent = anyOpen ? 'Collapse all' : 'Expand all';
  $('#toggle-all').addEventListener('click', () => {
    if (anyOpen) allSubIds.forEach((id) => state.collapsed.add(id)); else state.collapsed.clear();
    renderAccounts();
  });
  $('#refresh').addEventListener('click', () => refresh(true));
  $$('[data-sub]').forEach((b) => b.addEventListener('click', () => {
    const id = b.dataset.sub;
    if (state.collapsed.has(id)) state.collapsed.delete(id); else state.collapsed.add(id);
    renderAccounts();
  }));
}

/* ---------------------------------------------------------------- Reports */

async function loadReports() {
  const [from, to] = monthBounds(state.year, state.month);
  const [expense, income, monthly] = await Promise.all([
    api(`/reports/categories?from=${from}&to=${to}&type=EXPENSE`),
    api(`/reports/categories?from=${from}&to=${to}&type=INCOME`),
    state.monthly && state.monthly.year === state.year ? Promise.resolve(state.monthly) : api(`/reports/monthly?year=${state.year}`),
  ]);
  state.reports = { EXPENSE: expense, INCOME: income };
  state.monthly = monthly;
}

function donut(items, total) {
  const size = 240; const r = 100; const inner = 64; const c = size / 2;
  if (!items.length || total <= 0) {
    return `<svg class="donut" width="${size}" height="${size}" viewBox="0 0 ${size} ${size}"><circle cx="${c}" cy="${c}" r="${(r + inner) / 2}" fill="none" stroke="var(--surface-3)" stroke-width="${r - inner}"/></svg>`;
  }
  let angle = -Math.PI / 2;
  const paths = items.map((it, i) => {
    const sweep = Math.max((it.amount / total) * Math.PI * 2, 0.0001);
    const a0 = angle; const a1 = angle + Math.min(sweep, Math.PI * 2 - 0.0001);
    angle += sweep;
    const large = a1 - a0 > Math.PI ? 1 : 0;
    const p = (rad, a) => `${(c + rad * Math.cos(a)).toFixed(2)} ${(c + rad * Math.sin(a)).toFixed(2)}`;
    const d = `M ${p(r, a0)} A ${r} ${r} 0 ${large} 1 ${p(r, a1)} L ${p(inner, a1)} A ${inner} ${inner} 0 ${large} 0 ${p(inner, a0)} Z`;
    return `<path d="${d}" fill="${safeColor(it.color)}" data-i="${i}" stroke="var(--surface)" stroke-width="2"><title>${esc(it.name)} · ${it.share}%</title></path>`;
  }).join('');
  return `<svg class="donut" width="${size}" height="${size}" viewBox="0 0 ${size} ${size}">${paths}</svg>`;
}

function renderReports() {
  const type = state.reportType;
  const rep = state.reports[type];
  const isExpense = type === 'EXPENSE';
  const items = rep.items;
  const maxMonth = Math.max(1, ...state.monthly.months.map((m) => Math.max(m.income, m.expense)));

  const rows = items.map((it, i) => {
    const color = safeColor(it.color);
    const open = state.openCategories.has(it.categoryId);
    const ledgers = open && it.ledgers.length ? `<div class="brk-ledgers">${it.ledgers.map((l) => `<div class="mini-row"><span class="name">${esc(l.name)}</span><span class="num">${money(l.amount)}</span></div>`).join('')}</div>` : '';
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
    <div class="page-head">
      <div><div class="eyebrow">Income &amp; expense breakdown</div><h1 class="page-title">Reports</h1></div>
      <div class="page-actions"><button class="icon-btn" id="refresh" title="Refresh from phone">${icon.refresh}</button></div>
    </div>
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
          <span class="label">${isExpense ? 'Expenses' : 'Income'}<small>${items.length} sub-groups · click one to see its ledgers</small></span>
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
  bindMonthStrip(main);
  $('#refresh').addEventListener('click', () => refresh(true));
  $$('.seg button', main).forEach((b) => b.addEventListener('click', () => { state.reportType = b.dataset.type; renderReports(); }));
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

function accountOptions(selected) {
  const groups = state.boot.accounts.mainGroups.flatMap((mg) => mg.subGroups.map((sg) => ({ label: `${mg.name} › ${sg.name}`, ledgers: sg.ledgers })));
  const known = groups.some((g) => g.ledgers.some((l) => l.id === selected));
  return (selected && !known ? `<option value="${esc(selected)}" selected>(archived account)</option>` : '<option value="">Select account</option>') +
    groups.filter((g) => g.ledgers.length).map((g) => `<optgroup label="${esc(g.label)}">${g.ledgers.map((l) => `<option value="${esc(l.id)}" ${l.id === selected ? 'selected' : ''}>${esc(l.name)}</option>`).join('')}</optgroup>`).join('');
}

function categoryList(type) {
  return (state.boot.categories[type === 'INCOME' ? 'income' : 'expense'] || []);
}

function categoryOptions(type, selected) {
  return '<option value="">Select sub-group</option>' + categoryList(type).map((mg) =>
    `<optgroup label="${esc(mg.name)}">${mg.subGroups.map((s) => `<option value="${esc(s.id)}" ${s.id === selected ? 'selected' : ''}>${esc(s.name)}</option>`).join('')}</optgroup>`).join('');
}

function ledgerOptions(type, categoryId, selected) {
  const cat = categoryList(type).flatMap((mg) => mg.subGroups).find((s) => s.id === categoryId);
  const ledgers = cat ? cat.ledgers : [];
  const extra = selected && !ledgers.some((l) => l.toLowerCase() === selected.toLowerCase()) ? `<option selected>${esc(selected)}</option>` : '';
  return '<option value="">No ledger</option>' + extra + ledgers.map((l) => `<option ${selected && l.toLowerCase() === selected.toLowerCase() ? 'selected' : ''}>${esc(l)}</option>`).join('');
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
}

function openDrawer(tx) {
  ensureDrawer();
  const [from, to] = monthBounds(state.year, state.month);
  const today = state.boot.today;
  const defaultDay = today >= from && today <= to ? today : from;
  drawerState = {
    id: tx ? tx.id : null,
    type: tx ? tx.type : 'EXPENSE',
    deleteArmed: false,
    values: tx ? { ...tx } : { epochDay: defaultDay, amount: '', fee: 0, favorite: false },
  };
  $('#drawer-title').textContent = tx ? 'Edit entry' : 'New entry';
  $('#delete-btn').classList.toggle('hidden', !tx);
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
  v.categoryId = val('#f-category') ?? v.categoryId;
  v.subcategory = val('#f-ledger') ?? v.subcategory;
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
    <div class="amount-box">
      <label for="f-amount">Amount</label>
      <input id="f-amount" inputmode="decimal" placeholder="0.00" value="${esc(v.amount === '' ? '' : v.amount)}" required>
    </div>
    <div class="form-grid">
      <div class="field"><label for="f-date">Date</label><input id="f-date" type="date" value="${edToInput(v.epochDay)}" required></div>
      <div class="field"><label for="f-account">${isTransfer ? 'From account' : 'Account'}</label><select id="f-account" required>${accountOptions(v.accountId)}</select></div>
      ${isTransfer ? `
        <div class="field"><label for="f-to-account">To account</label><select id="f-to-account" required>${accountOptions(v.toAccountId)}</select></div>
        <div class="field"><label for="f-fee">Transfer fee</label><input id="f-fee" inputmode="decimal" placeholder="0.00" value="${esc(v.fee || '')}"></div>
      ` : `
        <div class="field"><label for="f-category">Sub-group</label><select id="f-category">${categoryOptions(s.type, v.categoryId)}</select></div>
        <div class="field"><label for="f-ledger">Ledger</label><select id="f-ledger">${ledgerOptions(s.type, v.categoryId, v.subcategory)}</select></div>
      `}
      <div class="field"><label for="f-note">Note 1</label><input id="f-note" maxlength="140" value="${esc(v.note)}" placeholder="What was it?"></div>
      <div class="field"><label for="f-note2">Note 2</label><input id="f-note2" maxlength="140" value="${esc(v.note2)}"></div>
      <div class="field ${isTransfer ? '' : 'full'}"><label for="f-tag">${isTransfer ? 'From tagging' : 'Tagging'}</label><input id="f-tag" list="tag-list" maxlength="60" value="${esc(v.tagging)}"></div>
      ${isTransfer ? `<div class="field"><label for="f-to-tag">To tagging</label><input id="f-to-tag" list="tag-list" maxlength="60" value="${esc(v.toTagging)}"></div>` : ''}
      <div class="field full"><label for="f-desc">Description</label><textarea id="f-desc" maxlength="500">${esc(v.description)}</textarea></div>
      <label class="check field full"><input type="checkbox" id="f-fav" ${v.favorite ? 'checked' : ''}> Favourite ★</label>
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
  const cat = $('#f-category');
  if (cat) cat.addEventListener('change', () => { $('#f-ledger').innerHTML = ledgerOptions(s.type, cat.value, ''); });
}

async function saveEntry() {
  if (!drawerState) return;
  captureForm();
  const v = drawerState.values;
  const amount = parseFloat(String(v.amount).replace(/,/g, ''));
  const err = $('#form-error');
  if (!(amount > 0)) { err.textContent = 'Enter an amount greater than zero.'; $('#f-amount').focus(); return; }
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
    toast(drawerState.id ? 'Entry updated' : 'Entry added');
    const ed = body.epochDay;
    closeDrawer();
    const d = edDate(ed);
    if (d.getUTCFullYear() !== state.year || d.getUTCMonth() !== state.month) {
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

async function refresh(announce) {
  if (state.loading) return;
  state.loading = true;
  try {
    state.boot = await api('/bootstrap');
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
  if (drawerState) {
    if (e.key === 'Escape') { e.preventDefault(); closeDrawer(); }
    if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) { e.preventDefault(); saveEntry(); }
    return;
  }
  if (typing(e) || e.ctrlKey || e.metaKey || e.altKey) {
    if (e.key === 'Escape' && e.target.id === 'search') e.target.blur();
    return;
  }
  if (e.key === 'n' || e.key === 'N') { e.preventDefault(); openDrawer(null); }
  else if (e.key === '/') { const s = $('#search'); if (s) { e.preventDefault(); s.focus(); } }
  else if (e.key === 'ArrowLeft' && state.view !== 'accounts') stepMonth(-1);
  else if (e.key === 'ArrowRight' && state.view !== 'accounts') stepMonth(1);
  else if (e.key === '1') go('transactions');
  else if (e.key === '2') go('accounts');
  else if (e.key === '3') go('reports');
});

// Pick up changes made on the phone: when the tab comes back into view, and every 20 seconds.
document.addEventListener('visibilitychange', () => { if (!document.hidden && state.boot && !drawerState) refresh(false); });
setInterval(() => { if (!document.hidden && state.boot && !drawerState && $('#main')) refresh(false); }, 20000);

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
  go(['transactions', 'accounts', 'reports'].includes(fromHash) ? fromHash : 'transactions');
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
