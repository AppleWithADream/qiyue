import {liveService} from './service.mjs';
import {availability, checkout, equipment, hot} from './equipment.mjs';
import {dispute, orderDetail, orders} from './orders.mjs';
import {checks, finance, memberDeposit} from './finance.mjs';
import {inventory, modelEditor, ops, units} from './merchant.mjs';
import {empty, errorText, escape, field, formError, heading, href, showError, submit, valuesOf} from './ui.mjs';

const memberPages = {
  equipment: [equipment, 'equipment', '装备目录'],
  availability: [availability, 'equipment', '设备与档期'],
  checkout: [checkout, 'equipment', '确认租赁'],
  'my-orders': [orders, 'my-orders', '我的订单'],
  'my-order': [orderDetail, 'my-orders', '订单详情'],
  'my-deposit': [memberDeposit, 'my-orders', '押金与流水'],
  hot: [hot, 'hot', '热租榜'],
};
const merchantPages = {
  fulfillment: [orders, 'fulfillment', '履约订单'],
  order: [orderDetail, 'fulfillment', '订单详情'],
  dispute: [dispute, 'fulfillment', '损坏工单'],
  inventory: [inventory, 'inventory', '型号管理'],
  units: [units, 'inventory', '设备台账'],
  'model-editor': [modelEditor, 'inventory', '型号编辑'],
  finance: [finance, 'finance', '押金账本'],
  checks: [checks, 'finance', '对账检查'],
  ops: [ops, 'ops', '运维工具'],
};
const homes = {user: 'equipment', admin: 'fulfillment'};
const navItems = {
  user: [['equipment', '装备'], ['my-orders', '我的订单'], ['hot', '热租榜']],
  admin: [['fulfillment', '履约'], ['inventory', '设备'], ['finance', '账务'], ['ops', '运维']],
};
const routes = {user: memberPages, admin: merchantPages};
const element = id => document.getElementById(id);
const main = element('main');
const modal = element('modal');
const login = element('login-page');
const toast = element('toast');
const accounts = {};
const states = {};
const lastRoute = {};
const service = liveService(accounts, sessionExpired);
let activeRole = Object.hasOwn(merchantPages, readRoute().page) ? 'admin' : 'user';
let loginRole;
let revision = 0;
let backendState = 'checking';
let backendMessage = '';
let checkingBackend = false;
let toastTimeout;

function readRoute() {
  const [page, query] = location.hash.slice(2).split('?');
  return {page, params: new URLSearchParams(query)};
}

function routeForRole() {
  const available = routes[activeRole];
  let route = readRoute();
  if (!Object.hasOwn(available, route.page)) {
    history.replaceState(null, '', lastRoute[activeRole] || href(homes[activeRole]));
    route = readRoute();
  }
  lastRoute[activeRole] = location.hash;
  return route;
}

function navigate(page, params, {replace = false} = {}) {
  if (!Object.hasOwn(routes[activeRole], page)) return;
  const target = href(page, params);
  const changed = location.hash !== target;
  if (changed) history[replace ? 'replaceState' : 'pushState'](null, '', target);
  return renderPage(changed);
}

function switchIdentity(role) {
  if (!routes[role] || role === activeRole) return;
  activeRole = role;
  history.replaceState(null, '', lastRoute[role] || href(homes[role]));
  renderPage(true);
}

function notify(message, error = false) {
  toast.textContent = message;
  toast.classList.toggle('error', error);
  toast.hidden = false;
  clearTimeout(toastTimeout);
  toastTimeout = setTimeout(() => { toast.hidden = true; }, 4300);
}

function showDialog(title, content) {
  modal.innerHTML = '<header class="modal-head"><h2 id="modal-title">' + escape(title) +
    '</h2><button type="button" class="close" data-auth="close" aria-label="关闭">×</button></header>' +
    '<div class="modal-body">' + content + '</div>';
  if (!modal.open) modal.showModal();
}

function confirm(title, fields, label, run) {
  showDialog(title, '<form class="stack">' + fields + formError + submit(label) + '</form>');
  const form = modal.querySelector('form');
  const close = modal.querySelector('[data-auth="close"]');
  form.onsubmit = async event => {
    event.preventDefault();
    const control = form.querySelector('[type="submit"]');
    if (control.disabled) return;
    control.disabled = true;
    close.disabled = true;
    modal.dataset.pending = 'true';
    form.querySelector('.form-error').hidden = true;
    try {
      await run(valuesOf(form));
      if (form.isConnected && modal.open) modal.close();
    } catch (error) {
      if (form.isConnected && modal.open) showError(form, error);
    } finally {
      if (form.isConnected) delete modal.dataset.pending;
      control.disabled = false;
      close.disabled = false;
    }
  };
}

function updateConnection() {
  const status = element('backend-status');
  status.dataset.state = backendState;
  status.querySelector('b').textContent = {
    checking: '正在连接后端', ready: '后端已连接', offline: '器约后端未连接',
  }[backendState];
  const message = element('backend-message');
  message.hidden = backendState !== 'offline';
  message.textContent = backendMessage + (accounts[activeRole] ? ' 服务恢复后会重新读取当前页面。' : '');
  const retry = element('retry-backend');
  retry.hidden = backendState !== 'offline';
  retry.disabled = checkingBackend;
  for (const control of document.querySelectorAll('#login-form button')) {
    control.disabled = backendState !== 'ready' || control.dataset.pending === 'true';
  }
}

function showLogin(role) {
  if (loginRole !== role) {
    loginRole = role;
    const shop = role === 'admin';
    const phone = field('手机号码', 'phone', 'tel', '', 'required pattern="1[3-9][0-9]{9}" maxlength="11" autocomplete="username"');
    const credentials = shop ? field('密码', 'password', 'password', '', 'required autocomplete="current-password"') :
      '<div class="auth-field-row">' + field('验证码', 'code', 'text', '', 'required inputmode="numeric" maxlength="6" autocomplete="one-time-code"') +
      '<button type="button" class="button outline compact" data-auth="send-code">获取验证码</button></div>' +
      '<p class="muted">本地验证码由器约后端生成，获取后会自动填入。</p>';
    element('login-fields').innerHTML = '<form id="login-form" class="stack">' + phone + credentials +
      formError + submit(shop ? '进入商家工作台' : '登录并浏览装备') + '</form>';
    for (const control of login.querySelectorAll('[data-auth="login-role"]')) {
      control.setAttribute('aria-pressed', String(control.dataset.id === role));
    }
  }
  updateConnection();
}

function navigation(active) {
  return navItems[activeRole].map(([page, label]) => '<a href="' + href(page) + '"' +
    (active === page ? ' aria-current="page"' : '') + '>' + label + '</a>').join('');
}

async function renderPage(scroll = false) {
  const current = ++revision;
  const role = activeRole;
  const route = routeForRole();
  if (modal.open) modal.close();
  modal.innerHTML = '';
  delete modal.dataset.pending;
  const allowed = backendState === 'ready' && Boolean(accounts[role]?.token);
  login.hidden = allowed;
  element('app-header').hidden = !allowed;
  element('workspace').hidden = !allowed;
  if (!allowed) {
    main.replaceChildren();
    showLogin(role);
    return;
  }
  const [view, section, label] = routes[role][route.page];
  const merchant = role === 'admin';
  element('workspace').classList.toggle('merchant-layout', merchant);
  element('member-nav').hidden = merchant;
  element('merchant-nav').hidden = !merchant;
  element(merchant ? 'merchant-nav' : 'member-nav').innerHTML = navigation(section);
  element('app-brand').href = href(homes[role]);
  element('role-label').textContent = merchant ? '商家端' : '会员端';
  element('account').textContent = accounts[role].name || (merchant ? '商家账号' : '会员账号');
  document.title = label + ' · 器约';
  if (scroll) {
    window.scrollTo({top: 0, behavior: 'instant'});
    main.focus({preventScroll: true});
  }
  main.onclick = null;
  main.replaceChildren();
  const locationAtStart = location.hash;
  const active = () => revision === current && location.hash === locationAtStart;
  const ctx = {
    active, role, service, params: route.params, state: states[role] ??= {},
    mount(html) {
      if (!active()) return null;
      main.onclick = null;
      main.innerHTML = html;
      return main;
    },
    go(page, params, options) {
      if (active()) return navigate(page, params, options);
    },
    reload() {
      if (active()) return renderPage();
    },
    notify(message) {
      if (active()) notify(message);
    },
    confirm(title, fields, label, action) {
      if (active()) confirm(title, fields, label, action);
    },
  };
  try {
    await view(ctx);
  } catch (error) {
    if (active()) {
      ctx.mount(heading(label, '', '<button type="button" class="button outline compact" id="retry-page">重新读取</button>') +
        errorText(error));
      element('retry-page').onclick = ctx.reload;
    }
  }
}

function sessionExpired(role) {
  delete states[role];
  if (activeRole === role) {
    renderPage();
    notify('登录已过期，请重新登录。', true);
  }
}

async function refreshBackend() {
  if (checkingBackend) return;
  checkingBackend = true;
  updateConnection();
  let next = 'ready';
  try {
    await service.status();
    backendMessage = '';
  } catch (error) {
    next = 'offline';
    backendMessage = error.message;
  } finally {
    checkingBackend = false;
  }
  if (backendState === next) {
    updateConnection();
  } else {
    backendState = next;
    await renderPage();
  }
}

function switchDialog() {
  const next = activeRole === 'admin' ? 'user' : 'admin';
  const label = next === 'admin' ? '商家' : '会员';
  const signedIn = Boolean(accounts[next]);
  showDialog('切换身份', '<div class="stack"><p class="muted">' +
    (signedIn ? label + '已登录，可以直接切换。' : '请先登录' + label + '账号。') +
    '</p><button type="button" class="button primary" data-auth="login-role" data-id="' + next + '">' +
    (signedIn ? '切换到' + label : '去' + label + '登录') + '</button></div>');
}

async function sendCode(button) {
  if (backendState !== 'ready') return;
  const form = element('login-form');
  const phoneField = form.elements.phone;
  if (!phoneField.reportValidity()) return;
  const phone = phoneField.value.trim();
  button.dataset.pending = 'true';
  updateConnection();
  form.querySelector('.form-error').hidden = true;
  try {
    const code = await service.code(phone);
    if (!form.isConnected || phoneField.value.trim() !== phone) return;
    if (!code) throw new Error('后端未返回验证码，请查看 Java 控制台。');
    form.elements.code.value = code;
    form.elements.code.focus();
    notify('验证码已填入，可以登录。');
  } catch (error) {
    if (form.isConnected) showError(form, error);
  } finally {
    delete button.dataset.pending;
    updateConnection();
  }
}

document.addEventListener('submit', async event => {
  const form = event.target;
  if (form.id !== 'login-form') return;
  event.preventDefault();
  const control = form.querySelector('[type="submit"]');
  if (backendState !== 'ready' || control.disabled) return;
  const role = loginRole;
  const fields = valuesOf(form);
  fields.phone = fields.phone.trim();
  control.dataset.pending = 'true';
  updateConnection();
  form.querySelector('.form-error').hidden = true;
  try {
    const session = await service.login(role, fields);
    if (!session?.token) throw new Error('登录响应缺少令牌。');
    if (!form.isConnected) return;
    accounts[role] = session;
    states[role] = {};
    if (activeRole === role) {
      form.reset();
      await renderPage(true);
    }
  } catch (error) {
    if (form.isConnected) showError(form, error);
  } finally {
    delete control.dataset.pending;
    updateConnection();
  }
});

document.addEventListener('click', async event => {
  const control = event.target.closest('[data-auth]');
  if (!control || control.disabled) return;
  switch (control.dataset.auth) {
    case 'retry': return refreshBackend();
    case 'login-role': return switchIdentity(control.dataset.id);
    case 'switch-role': return switchDialog();
    case 'account':
      showDialog('当前账号', '<div class="stack"><p class="muted">' + escape(element('account').textContent) +
        '</p><button type="button" class="button outline" data-auth="logout">退出当前身份</button></div>');
      return;
    case 'close': return modal.close();
    case 'send-code': return sendCode(control);
    case 'logout': {
      const role = activeRole;
      control.disabled = true;
      try { if (role === 'user') await service.logout(); }
      catch (error) { notify(error.message, true); }
      delete accounts[role];
      delete states[role];
      return renderPage();
    }
  }
});
modal.addEventListener('cancel', event => {
  if (modal.dataset.pending) event.preventDefault();
});
document.addEventListener('error', event => {
  if (event.target instanceof HTMLImageElement && event.target.classList.contains('equipment-image')) event.target.hidden = true;
}, true);
window.addEventListener('hashchange', () => {
  renderPage(true);
});
document.addEventListener('visibilitychange', () => {
  if (!document.hidden) refreshBackend();
});

renderPage();
refreshBackend();
setInterval(() => { if (!document.hidden) refreshBackend(); }, 5000);
