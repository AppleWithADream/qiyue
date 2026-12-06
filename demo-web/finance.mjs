import {fetchOrder} from './orders.mjs';
import {
  back, button, costs, depositStates, empty, errorText, escape, field, formError, heading, idOf, link,
  money, orderTag, select, showError, stamp, submit, table, tabs, tag, textarea, valuesOf,
} from './ui.mjs';

const financeTabs = active => tabs('账务', [['finance', '押金账本'], ['checks', '对账检查']], active);
const terminal = order => [5, 6].includes(order?.status);
const canCompensate = (order, deposit, issue) =>
  terminal(order) && deposit?.status === 2 && Number(deposit.frozenAmount) > 0 && !issue;

async function balances(ctx, id) {
  return Promise.allSettled([ctx.service.deposit(ctx.role, id), ctx.service.logs(ctx.role, id)]);
}

function ledger([balance, logs], actions = '') {
  const deposit = balance.value;
  const rows = logs.value || [];
  const ledgerRows = rows.map(row => '<tr><td>' +
    escape(['', '冻结', '退回', '扣减'][row.type] || '押金变动') + '</td><td>' + money(row.amount) +
    '</td><td>' + money(row.afterFrozen) + '</td><td class="nowrap">' + stamp(row.createTime) +
    '</td><td class="wrap-cell">' + escape(row.remark || '—') +
    (row.idempotentKey ? '<small>' + escape(row.idempotentKey) + '</small>' : '') + '</td></tr>').join('');
  return '<section class="panel stack"><div class="panel-header"><h2>押金余额</h2>' +
    (deposit ? tag(depositStates[deposit.status] || '未知状态', deposit.status === 2 ? 'warn' : '') : '') + '</div>' +
    (balance.status === 'rejected' ? errorText(balance.reason) : deposit ? costs([
      ['冻结余额', deposit.frozenAmount], ['累计扣减', deposit.deductedAmount], ['累计退回', deposit.refundedAmount],
    ], ['押金总额', deposit.amount]) : empty('这笔订单暂无押金记录。')) + actions +
    '</section><section class="panel stack"><h2>押金流水</h2>' +
    (logs.status === 'rejected' ? errorText(logs.reason) : ledgerRows ?
      table(['变动', '金额', '变动后冻结余额', '时间', '备注 / 幂等键'], ledgerRows) : empty('这笔订单暂无押金流水。')) + '</section>';
}

export async function memberDeposit(ctx) {
  const id = idOf(ctx.params.get('id'));
  const caption = back('返回订单详情', 'my-order', {id});
  ctx.mount(heading('押金与流水', '', '', caption) + empty('正在读取账本…'));
  const order = await fetchOrder(ctx, id);
  if (!ctx.active()) return;
  const records = await balances(ctx, id);
  const root = ctx.mount(heading('押金与流水', '订单 ' + order.orderNo + ' · ' + (order.serialNo || order.modelName || ''),
    button('刷新账本', 'refresh-ledger'), caption) + '<div class="ledger-stack">' + ledger(records) + '</div>');
  if (root) root.querySelector('[data-action="refresh-ledger"]').onclick = ctx.reload;
}

export async function finance(ctx) {
  const id = idOf(ctx.params.get('id'));
  const title = heading('押金账本', '按订单查看冻结余额、扣减、退回和流水。') + financeTabs('finance');
  ctx.mount(title + empty('正在读取门店订单…'));
  const orders = await ctx.service.orders('admin') || [];
  const order = orders.find(row => String(row.id) === id);
  const options = [['', '选择一笔订单'], ...orders.map(row => [row.id, [row.orderNo, row.serialNo].filter(Boolean).join(' · ')])];
  const search = '<form id="ledger-search" class="panel query-bar compact-query">' +
    select('订单号', 'order', options, id, 'required') + submit('查看账本') + formError + '</form>';
  const root = ctx.mount(title + search + '<div id="ledger-content" class="ledger-stack">' +
    empty(order ? '正在读取该订单的账本…' : id ? '该订单不在本门店的订单列表中。' : '选择订单后，这里会显示押金账本。') + '</div>');
  if (!root) return;
  const form = root.querySelector('#ledger-search');
  form.onsubmit = event => {
    event.preventDefault();
    const selected = valuesOf(form).order;
    if (!selected) return showError(form, new Error('请选择订单。'));
    ctx.go('finance', {id: selected});
  };
  if (!order) return;

  const records = await balances(ctx, id);
  if (!ctx.active()) return;
  const deposit = records[0].value;
  let issue;
  let issueError;
  if (terminal(order) && deposit?.status === 2 && Number(deposit.frozenAmount) > 0) {
    try { issue = await ctx.service.dispute(id); }
    catch (error) { issueError = error; }
  }
  if (!ctx.active()) return;
  const actions = issueError ? errorText(issueError) : canCompensate(order, deposit, issue) ?
    '<details class="compensation"><summary>异常押金补偿</summary><p class="muted">订单已经结束，仍有押金留在冻结余额。</p>' +
    '<div class="page-actions">' + button('全额解冻', 'unfreeze') + button('扣减并退余款', 'deduct') + '</div></details>' : '';
  root.querySelector('#ledger-content').innerHTML = '<div class="panel-header"><div><h2>订单 ' +
    escape(order.orderNo) + '</h2><p class="muted">' + escape(order.serialNo) + '</p></div>' +
    '<div class="page-actions">' + orderTag(order) + link('查看履约', 'order', {id}) + '</div></div>' + ledger(records, actions);
  root.onclick = event => {
    const action = event.target.closest('[data-action]')?.dataset.action;
    if (action !== 'unfreeze' && action !== 'deduct') return;
    const deduct = action === 'deduct';
    const name = deduct ? '扣减押金并退余款' : '全额解冻';
    const fields = (deduct ?
      field('扣减金额', 'deduct', 'number', '', 'required min="0.01" step="0.01" max="' + Number(deposit.frozenAmount) + '"') : '') +
      textarea('补偿说明', 'remark', '', 'maxlength="250"') +
      '<p class="notice error">本次操作会写入押金账本和流水。当前冻结余额 ' + money(deposit.frozenAmount) + '。</p>' +
      '<label class="checkbox confirm-check"><input type="checkbox" name="confirmed" required>我已核对订单和押金流水</label>';
    ctx.confirm(name, fields, '确认' + name, async data => {
      if (!data.confirmed) throw new Error('请先确认补偿操作。');
      const [current, currentBalance, openIssue] = await Promise.all([
        fetchOrder(ctx, id), ctx.service.deposit('admin', id), ctx.service.dispute(id),
      ]);
      if (!canCompensate(current, currentBalance, openIssue)) throw new Error('订单或押金状态已变化，请刷新账本核对。');
      if (deduct && Number(data.deduct) > Number(currentBalance.frozenAmount)) {
        throw new Error('扣减金额超过当前冻结余额。');
      }
      if (deduct) await ctx.service.deduct(id, data.deduct, data.remark.trim() || '商家手动扣减');
      else await ctx.service.unfreeze(id, data.remark.trim() || '商家手动解冻');
      ctx.notify('补偿已提交，正在刷新账本。');
      await ctx.reload();
    });
  };
}

const checkNames = [
  ['deposit', '押金余额', '核对冻结、扣减与退回金额是否对得上。'],
  ['booking', '档期占用', '核对订单状态与机器的占用日期。'],
  ['deposit-log', '押金流水', '核对流水变动与账本余额。'],
];

export function checks(ctx) {
  const reports = ctx.state.reports ??= {};
  const content = checkNames.map(([id, label, explanation]) => '<section class="panel stack"><div class="panel-header"><div>' +
    '<h2>' + label + '</h2><p>' + explanation + '</p></div>' + button('运行检查', 'check', 'outline', id) +
    '</div><div id="check-' + id + '" aria-live="polite">' + reportContent(reports[id]) + '</div></section>').join('');
  const root = ctx.mount(heading('对账检查', '逐项运行，查看后端返回的检查条数和异常。') +
    financeTabs('checks') + '<div class="stack">' + content + '</div>');
  if (!root) return;
  root.onclick = async event => {
    const control = event.target.closest('[data-action="check"]');
    if (!control || control.disabled) return;
    const id = control.dataset.id;
    const result = root.querySelector('#check-' + id);
    control.disabled = true;
    result.innerHTML = empty('正在检查…');
    try {
      const report = await ctx.service.reconcile(id);
      if (!report) throw new Error('后端未返回检查结果。');
      reports[id] = report;
      if (ctx.active()) result.innerHTML = reportContent(report);
    } catch (error) {
      if (ctx.active()) result.innerHTML = errorText(error);
    } finally {
      control.disabled = false;
    }
  };
}

function reportContent(report) {
  if (!report) return '<p class="muted">等待检查</p>';
  return '<p class="check-summary">已检查 ' + escape(report.totalChecked) + ' 条 ' +
    tag(report.abnormalCount + ' 条异常', report.healthy ? 'good' : 'warn') + '</p>' +
    (report.details?.length ? '<ul class="check-details">' +
      report.details.map(detail => '<li>' + escape(detail) + '</li>').join('') + '</ul>' : '');
}
