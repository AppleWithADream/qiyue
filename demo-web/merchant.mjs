import {
  back, button, empty, escape, field, formError, heading, idOf, link, money, select, showError, submit,
  table, tabs, tag, textarea, valuesOf,
} from './ui.mjs';

const conditions = [[1, '全新'], [2, '良好'], [3, '一般'], [4, '有瑕疵']];
const itemStates = [[1, '可租'], [2, '维修中'], [3, '停租']];
const inventoryTabs = active => tabs('设备管理', [['inventory', '型号管理'], ['units', '设备台账']], active);
const nameOf = (options, value) => options.find(([id]) => id === value)?.[1] || '未知';

export async function inventory(ctx) {
  const title = heading('型号管理', '管理每个型号的价格、押金和上下架状态。',
    link('新增型号', 'model-editor', {}, 'primary')) + inventoryTabs('inventory');
  ctx.mount(title + empty('正在读取门店型号…'));
  const models = await ctx.service.models() || [];
  const rows = models.map(model => '<tr><td><strong>' + escape(model.name) + '</strong><small>' + escape(model.brand) +
    '</small></td><td>' + money(model.dayPrice) + '</td><td>' + money(model.depositAmount) + '</td><td>' +
    escape(model.totalCount ?? '—') + '</td><td>' +
    tag(model.status === 1 ? '已上架' : '已下架', model.status === 1 ? 'good' : '') + '</td><td><div class="row-actions">' +
    link('查看设备', 'units', {model: model.id}) + link('编辑型号', 'model-editor', {id: model.id}) + '</div></td></tr>').join('');
  ctx.mount(title + '<section class="panel">' + (rows ?
    table(['型号 / 品牌', '日租金', '押金', '设备台数', '状态', '操作'], rows) : empty('还没有装备型号。')) + '</section>');
}

export async function modelEditor(ctx) {
  const id = idOf(ctx.params.get('id'));
  const label = id ? '编辑型号' : '新增型号';
  const caption = back('型号管理', 'inventory');
  ctx.mount(heading(label, '', '', caption) + empty('正在读取型号…'));
  const model = id ? await ctx.service.model(id) : {status: 1};
  if (!model) throw new Error('找不到该型号，可能已经被删除。');
  const title = heading(label, model.name, id ? button('删除型号', 'delete-model') : '', caption);
  const fields = '<div class="form-pair">' +
    field('型号名称', 'name', 'text', model.name, 'required maxlength="128"') +
    field('品牌', 'brand', 'text', model.brand, 'required maxlength="64"') +
    field('日租金', 'dayPrice', 'number', model.dayPrice, 'required min="0.01" step="0.01"') +
    field('押金', 'depositAmount', 'number', model.depositAmount, 'required min="0" step="0.01"') + '</div>' +
    select('上架状态', 'status', [[1, '上架'], [0, '下架']], model.status) +
    field('图片链接（选填）', 'image', 'text', model.image, 'maxlength="255"') +
    textarea('装备说明（选填）', 'description', model.description, 'maxlength="250"');
  const root = ctx.mount(title + '<section class="panel form-panel"><form id="model-form" class="stack">' +
    fields + formError + submit('保存型号') + '</form></section>');
  if (!root) return;
  const form = root.querySelector('#model-form');
  form.onsubmit = async event => {
    event.preventDefault();
    const control = form.querySelector('[type="submit"]');
    if (control.disabled) return;
    const data = valuesOf(form);
    if (!data.name.trim() || !data.brand.trim()) return showError(form, new Error('请填写型号名称与品牌。'));
    control.disabled = true;
    form.querySelector('.form-error').hidden = true;
    try {
      await ctx.service.saveModel({
        id: model.id, name: data.name.trim(), brand: data.brand.trim(), image: data.image.trim(),
        description: data.description.trim(), dayPrice: Number(data.dayPrice),
        depositAmount: Number(data.depositAmount), status: Number(data.status),
      });
      ctx.notify('型号已保存。');
      ctx.go('inventory', {}, {replace: true});
    } catch (error) {
      if (ctx.active()) showError(form, error);
    } finally {
      control.disabled = false;
    }
  };
  if (id) root.querySelector('[data-action="delete-model"]').onclick = () => ctx.confirm(
    '删除型号', '<p class="notice error">确认删除「' + escape(model.name) +
    '」？后端会检查该型号是否仍有设备。</p>', '确认删除', async () => {
      await ctx.service.deleteModel(id);
      ctx.notify('型号已删除。');
      ctx.go('inventory', {}, {replace: true});
    });
}

export async function units(ctx) {
  const title = heading('设备台账', '按型号管理实体设备。设备状态和某天有没有被预订分别记录。') + inventoryTabs('units');
  ctx.mount(title + empty('正在读取门店型号…'));
  const models = await ctx.service.models() || [];
  const requested = idOf(ctx.params.get('model'));
  const model = requested ? models.find(row => String(row.id) === requested) : models[0];
  const options = [['', '请选择型号'], ...models.map(row => [row.id, row.name])];
  const toolbar = '<form id="unit-search" class="panel query-bar compact-query">' +
    select('装备型号', 'model', options, model?.id ?? '', 'required') + submit('查看设备') + '</form>';
  const result = model ? empty('正在读取机器…') : empty('请先选择一个在本门店登记的型号。');
  const root = ctx.mount(title + toolbar + '<div id="unit-inventory">' + result + '</div>');
  if (!root) return;
  const search = root.querySelector('#unit-search');
  search.onsubmit = event => {
    event.preventDefault();
    ctx.go('units', {model: valuesOf(search).model});
  };
  if (!model) return;
  const items = await ctx.service.items(model.id) || [];
  if (!ctx.active()) return;
  const filters = ctx.state.unitFilters ??= {};
  const resultSlot = root.querySelector('#unit-inventory');
  resultSlot.innerHTML = '<section class="panel stack"><div class="panel-header"><div><h2>' + escape(model.name) +
    '</h2><p>' + items.length + ' 台登记设备</p></div>' + button('新增设备', 'new-unit', 'primary') +
    '</div>' + field('查找序列号', 'serial-search', 'search', filters[model.id], 'placeholder="输入序列号"') +
    '<div id="unit-rows" aria-live="polite"></div></section>';
  const list = root.querySelector('#unit-rows');
  function display() {
    const term = (filters[model.id] || '').toLowerCase();
    const found = items.filter(item => String(item.serialNo || '').toLowerCase().includes(term));
    const rows = found.map(item => '<tr><td><strong>' + escape(item.serialNo) + '</strong></td><td>' +
      escape(nameOf(conditions, item.itemCondition)) + '</td><td>' +
      tag(nameOf(itemStates, item.status), item.status === 1 ? 'good' : 'warn') + '</td><td>' +
      button('编辑设备', 'edit-unit', 'outline', item.id) + '</td></tr>').join('');
    list.innerHTML = rows ? table(['设备序列号', '成色', '实物状态', '操作'], rows) :
      empty(term ? '没有匹配这个序列号的设备。' : '该型号还未登记设备。');
  }
  root.querySelector('[name="serial-search"]').oninput = event => {
    filters[model.id] = event.target.value.trim();
    display();
  };
  resultSlot.onclick = event => {
    const control = event.target.closest('[data-action]');
    if (control?.dataset.action !== 'new-unit' && control?.dataset.action !== 'edit-unit') return;
    const item = control.dataset.action === 'new-unit' ? {status: 1, itemCondition: 1} :
      items.find(row => String(row.id) === control.dataset.id);
    if (!item) return;
    const fields = field('设备序列号', 'serialNo', 'text', item.serialNo, 'required maxlength="64"') +
      select('实物状态', 'status', itemStates, item.status) + select('成色', 'itemCondition', conditions, item.itemCondition);
    ctx.confirm(item.id ? '编辑设备' : '新增设备', fields, '保存设备', async data => {
      if (!data.serialNo.trim()) throw new Error('请输入设备序列号。');
      await ctx.service.saveItem({
        id: item.id, modelId: model.id, serialNo: data.serialNo.trim(),
        status: Number(data.status), itemCondition: Number(data.itemCondition),
      });
      delete filters[model.id];
      ctx.notify('设备已保存。');
      await ctx.reload();
    });
  };
  display();
}

const tasks = {
  timeout: {
    name: '超时未支付扫描',
    description: '运行兜底任务，取消已超过 30 分钟的待支付订单并释放其档期。',
  },
  overdue: {
    name: '逾期费用扫描',
    description: '补算已超过应还日、仍在使用中的订单费用。',
  },
  rebuild: {
    name: '重建热租榜',
    description: '从已完成订单重新统计租赁次数并更新热租榜。',
  },
};

async function runTask(ctx, id) {
  if (id === 'rebuild') {
    await ctx.service.rebuildHot();
    return {time: new Date(), text: '后端已完成重建，可切到会员端查看热租榜。'};
  }
  const before = await ctx.service.orders('admin') || [];
  await ctx.service.scan(id);
  try {
    const after = await ctx.service.orders('admin') || [];
    const oldOrders = new Map(before.map(order => [order.id, order]));
    const changes = after.filter(order => {
      const old = oldOrders.get(order.id);
      if (!old) return false;
      return id === 'timeout' ? old.status === 1 && order.status === 6 :
        Number(old.overdueFee) !== Number(order.overdueFee);
    }).map(order => ({order, was: oldOrders.get(order.id)}));
    return {time: new Date(), changes};
  } catch {
    return {time: new Date(), text: '扫描已返回，订单重读失败。到履约订单可刷新核对。'};
  }
}

function taskResult(id, result) {
  if (!result) return '';
  const time = '<small>执行时间 ' + escape(result.time.toLocaleTimeString('zh-CN', {hour12: false})) + '</small>';
  if (result.text) return '<div class="task-result"><p>' + result.text + '</p>' + time + '</div>';
  const details = result.changes.map(({order, was}) => '<li><a href="#/order?id=' + escape(order.id) + '">' +
    escape(order.orderNo) + '</a>　' + (id === 'timeout' ? '待支付 → 已取消' : money(was.overdueFee) + ' → ' +
    money(order.overdueFee)) + '</li>').join('');
  return '<div class="task-result"><p>后端已返回 · 本门店前后有 ' + result.changes.length + ' 笔变化</p>' + time +
    (details ? '<ul>' + details + '</ul>' : '') + '</div>';
}

export function ops(ctx) {
  const results = ctx.state.tasks ??= {};
  const sections = Object.entries(tasks).map(([id, task]) => '<section class="panel stack"><div class="panel-header"><div>' +
    '<h2>' + task.name + '</h2><p>' + task.description + '</p></div>' +
    button('运行', 'run-task', 'outline', id) + '</div>' + taskResult(id, results[id]) + '</section>').join('');
  const root = ctx.mount(heading('运维工具', '手动运行后端的兜底任务。扫描完成后，显示本门店订单的前后变化。') +
    '<div class="stack">' + sections + '</div>');
  if (!root) return;
  root.onclick = event => {
    const control = event.target.closest('[data-action="run-task"]');
    const id = control?.dataset.id;
    const task = tasks[id];
    if (!task) return;
    ctx.confirm(task.name, '<p class="notice">' + task.description + ' 将立即执行后台任务。</p>', '确认运行', async () => {
      results[id] = await runTask(ctx, id);
      await ctx.reload();
    });
  };
}
