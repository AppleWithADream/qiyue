import {
  back, button, datesLabel, empty, errorText, escape, facts, field, formError, heading, idOf, link,
  money, orderStates, orderTag, select, stamp, table, tag, textarea, valuesOf,
} from './ui.mjs';

const listPage = role => role === 'admin' ? 'fulfillment' : 'my-orders';
const detailPage = role => role === 'admin' ? 'order' : 'my-order';
const ledgerPage = role => role === 'admin' ? 'finance' : 'my-deposit';
const taskByStatus = [
  '',
  '会员完成支付，订单才会进入待取件。',
  '门店交付设备后，订单进入使用中。',
  '会员使用完毕后提交归还申请。',
  '门店验收设备，并按验收结果结算押金。',
  '履约已结束，可以查看结算结果。',
  '这笔订单已取消，可以查看取消原因。',
];

export async function fetchOrder(ctx, id) {
  if (!id) throw new Error('请选择需要查看的订单。');
  const order = ctx.role === 'admin' ?
    (await ctx.service.orders('admin') || []).find(row => String(row.id) === id) :
    await ctx.service.orderDetail(id);
  if (!order) throw new Error('找不到这笔订单，请返回订单列表。');
  return order;
}

export async function orders(ctx) {
  const shop = ctx.role === 'admin';
  const filters = ctx.state.orderFilters ??= {term: '', status: ''};
  const title = heading(shop ? '履约订单' : '我的订单',
    shop ? '按订单状态找取件和验收任务。' : '查看租期、当前进度和本单费用。',
    button('刷新订单', 'refresh-orders'));
  const root = ctx.mount(title + '<section class="panel"><form id="order-filters" class="query-bar compact-query">' +
    field('订单号、设备或序列号', 'term', 'search', filters.term, 'placeholder="搜索订单"') +
    select('订单状态', 'status', [['', '全部状态'], ...orderStates.slice(1).map((label, i) => [i + 1, label])], filters.status) +
    '<button type="submit" class="button compact primary">筛选</button></form>' +
    '<div id="order-results" aria-live="polite">' + empty('正在读取订单…') + '</div></section>');
  if (!root) return;
  root.querySelector('[data-action="refresh-orders"]').onclick = ctx.reload;
  const records = await ctx.service.orders(ctx.role) || [];
  if (!ctx.active()) return;
  const results = root.querySelector('#order-results');
  function display() {
    const term = filters.term.toLowerCase();
    const shown = records.filter(order =>
      (!filters.status || String(order.status) === filters.status) &&
      (!term || [order.orderNo, order.modelName, order.serialNo].join(' ').toLowerCase().includes(term)));
    const rows = shown.map(order => '<tr><td><strong>' + escape(order.orderNo) + '</strong></td><td>' +
      escape(order.modelName || '设备 #' + order.itemId) + '<small>' + escape(order.serialNo) + '</small></td>' +
      '<td class="nowrap">' + datesLabel(order.startDate, order.endDate) + '</td><td>' + orderTag(order) +
      '</td><td>' + money(order.overdueFee) + '</td><td>' +
      link('查看订单', detailPage(ctx.role), {id: order.id}) + '</td></tr>').join('');
    results.innerHTML = '<p class="result-count">显示 ' + shown.length + ' 笔订单</p>' + (rows ?
      table(['订单号', '设备', '租期', '当前状态', '已记逾期费', '详情'], rows) : empty('没有符合条件的订单。'));
  }
  const form = root.querySelector('#order-filters');
  form.onsubmit = event => {
    event.preventDefault();
    const values = valuesOf(form);
    Object.assign(filters, {term: values.term.trim(), status: values.status});
    display();
  };
  form.elements.status.onchange = () => form.requestSubmit();
  display();
}

function progress(order) {
  const timestamps = [order.createTime, order.payTime, order.takeTime, order.returnTime, order.finishTime];
  if (order.status === 6) {
    return '<p class="notice">订单已取消' + (order.cancelReason ? ' · ' + escape(order.cancelReason) : '') + '</p>';
  }
  return '<ol class="status-flow" aria-label="订单进度">' + orderStates.slice(1, 6).map((label, index) => {
    const step = index + 1;
    return '<li class="' + (step === order.status ? 'current' : step < order.status ? 'done' : '') + '"' +
      (step === order.status ? ' aria-current="step"' : '') + '><span>' + step + '</span><strong>' +
      label + '</strong>' + (timestamps[index] ? '<small>' + stamp(timestamps[index]) + '</small>' : '') + '</li>';
  }).join('') + '</ol>';
}

export async function orderDetail(ctx) {
  const id = idOf(ctx.params.get('id'));
  const ordersLink = back(ctx.role === 'admin' ? '履约订单' : '我的订单', listPage(ctx.role));
  ctx.mount(heading('订单详情', '', '', ordersLink) + empty('正在读取最新订单…'));
  const order = await fetchOrder(ctx, id);
  if (!ctx.active()) return;

  let work = '';
  let note = taskByStatus[order.status] || '请刷新订单核对当前状态。';
  let issueError;
  if (ctx.role === 'user') {
    if (order.status === 1) work = button('模拟支付', 'pay-order', 'primary');
    if (order.status === 3) work = button('申请归还', 'return-order', 'primary');
  } else if (order.status === 2) {
    work = button('确认取件', 'take-order', 'primary');
  } else if (order.status === 4) {
    try {
      const issue = await ctx.service.dispute(id);
      if (issue) {
        note = '损坏工单处理中，结案后会结算押金并完成订单。';
        work = link('查看损坏工单', 'dispute', {id}, 'primary');
      } else {
        work = button('验收完好', 'accept-return', 'primary') + link('登记损坏', 'dispute', {id});
      }
    } catch (error) {
      issueError = error;
    }
  }

  const title = heading('订单 ' + order.orderNo, '', button('刷新订单', 'refresh-order') +
    link('押金与流水', ledgerPage(ctx.role), {id}), ordersLink);
  const status = '<section class="panel stack"><div class="panel-header"><h2>履约进度</h2>' + orderTag(order) +
    '</div>' + progress(order) + '<div class="next-step"><div><h3>当前处理</h3><p>' + escape(note) +
    '</p></div>' + (work ? '<div class="page-actions">' + work + '</div>' : '') + '</div>' +
    (issueError ? errorText(issueError) : '') + '</section>';
  const details = '<section class="panel stack"><h2>订单信息</h2>' + facts([
    ['设备型号', order.modelName || '设备 #' + order.itemId], ['设备序列号', order.serialNo || '—'],
    ['取件日', order.startDate], ['归还日', order.endDate],
    ['租金', money(order.itemAmount)], ['下单押金', money(order.depositAmount)], ['已记逾期费', money(order.overdueFee)],
    ...(order.shopAddress ? [['取还地址', order.shopAddress]] : []),
    ...(order.remark ? [['订单备注', order.remark]] : []),
  ]) + '</section>';
  const root = ctx.mount(title + '<div class="stack">' + status + details + '</div>');
  if (!root) return;
  const actions = {
    'pay-order': ['模拟支付', '支付成功后，后端会冻结 ' + money(order.depositAmount) + ' 的押金。',
      '确认模拟支付', () => ctx.service.pay(id)],
    'return-order': ['申请归还', '提交后，订单会进入待验收，由门店处理。',
      '确认申请归还', () => ctx.service.returnOrder(id)],
    'take-order': ['确认取件', '请确认设备已交给会员。', '确认已交付', () => ctx.service.take(id)],
    'accept-return': ['完好验收', '后端会按本单实际费用结算押金。', '确认验收完好',
      () => ctx.service.check({orderId: order.id, result: 1})],
  };
  root.onclick = event => {
    const action = event.target.closest('[data-action]')?.dataset.action;
    if (action === 'refresh-order') return ctx.reload();
    const operation = actions[action];
    if (!operation) return;
    const [title, text, label, run] = operation;
    ctx.confirm(title, '<p class="muted">' + escape(text) + '</p>', label, async () => {
      await run();
      ctx.notify('操作已提交，正在刷新订单。');
      await ctx.reload();
    });
  };
}

export async function dispute(ctx) {
  const id = idOf(ctx.params.get('id'));
  const orderLink = back('返回履约订单详情', 'order', {id});
  const title = heading('损坏工单', '', '', orderLink);
  ctx.mount(title + empty('正在读取订单及工单…'));
  const order = await fetchOrder(ctx, id);
  if (!ctx.active()) return;
  if (order.status !== 4) {
    ctx.mount(title + empty('这笔订单当前没有待处理的验收工单。'));
    return;
  }
  const issue = await ctx.service.dispute(id);
  const intro = heading(issue ? '处理损坏工单' : '登记损坏', '订单 ' + order.orderNo + ' · ' +
    (order.serialNo || order.modelName || '租赁设备'), '', orderLink);
  if (!issue) {
    const root = ctx.mount(intro + '<section class="panel form-panel"><form id="damage-form" class="stack">' +
      '<p class="muted">登记后押金继续冻结，结案时按协商金额处理。</p>' +
      field('索赔金额', 'claim', 'number', '', 'required min="0.01" step="0.01" max="' + Number(order.depositAmount) + '"') +
      textarea('损坏情况', 'description', '', 'required maxlength="250" placeholder="例如镜头外壳在哪一处受损"') +
      formError + '<button type="submit" class="button primary">创建工单</button></form></section>');
    if (!root) return;
    const form = root.querySelector('#damage-form');
    form.onsubmit = async event => {
      event.preventDefault();
      const control = form.querySelector('[type="submit"]');
      if (control.disabled) return;
      const data = valuesOf(form);
      if (!data.description.trim()) return showError(form, new Error('请填写损坏情况。'));
      control.disabled = true;
      form.querySelector('.form-error').hidden = true;
      try {
        await ctx.service.check({orderId: order.id, result: 2, claimAmount: Number(data.claim), damageDesc: data.description.trim()});
        ctx.notify('已登记损坏，押金等待工单结算。');
        await ctx.reload();
      } catch (error) {
        if (ctx.active()) showError(form, error);
      } finally {
        control.disabled = false;
      }
    };
    return;
  }
  const root = ctx.mount(intro + '<section class="panel stack"><div class="panel-header"><h2>工单记录</h2>' +
    tag(['', '待定责', '协商中', '已结案'][issue.status] || '待处理', 'warn') + '</div>' + facts([
      ['损坏情况', issue.description || '—'], ['索赔金额', money(issue.claimAmount)], ['本单押金', money(order.depositAmount)],
    ]) + '<div class="page-actions">' + button('结案并结算', 'close-dispute', 'primary') +
    link('押金与流水', 'finance', {id}) + '</div></section>');
  if (!root) return;
  root.querySelector('[data-action="close-dispute"]').onclick = () => {
    const claim = Number(issue.claimAmount ?? order.depositAmount);
    ctx.confirm('结案并结算',
      '<p class="muted">提交后会按协商金额扣减押金，并退回剩余金额。</p>' +
      field('协商扣款', 'amount', 'number', claim, 'required min="0" step="0.01" max="' + claim + '"') +
      textarea('结案说明', 'result', '', 'maxlength="250"'),
      '确认结案', async data => {
        await ctx.service.closeDispute({id: issue.id, agreeAmount: Number(data.amount), result: data.result.trim()});
        ctx.notify('已提交结案，可查看最新订单与押金流水。');
        ctx.go('order', {id}, {replace: true});
      });
  };
}
