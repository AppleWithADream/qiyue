import {today, addDays, dayCount} from './service.mjs';
import {
  back, button, checkbox, costs, datesLabel, empty, errorText, escape, facts, field, formError,
  heading, idOf, link, money, select, showError, submit, table, tag, textarea, valuesOf,
} from './ui.mjs';

const categories = ['相机', '无人机', '镜头', '收音', '灯光', '其他'];
const hotLimits = [5, 10, 20];

function artInfo(model) {
  const name = model.name || '';
  if (/无人机|Mini\s*3|Mavic|航拍/i.test(name)) return ['无人机', 100, 0];
  if (/镜头|\d\s*mm|^索尼 FE/i.test(name)) return ['镜头', 0, 100];
  if (/麦克风|收音|Wireless|RØDE/i.test(name)) return ['收音', 50, 100];
  if (/灯|amaran|爱图仕/i.test(name)) return ['灯光', 100, 100];
  if (/佳能|Canon/i.test(model.brand + ' ' + name)) return ['相机', 50, 0];
  if (/索尼|Sony|尼康|Nikon|相机|微单|A7|EOS/i.test(model.brand + ' ' + name)) return ['相机', 0, 0];
  return ['其他', 0, 0];
}

function art(model, label) {
  const [type, x, y] = artInfo(model);
  const fallback = type === '其他' ? '' :
    '<div class="photo" style="--tile-x:' + x + '%;--tile-y:' + y + '%" aria-hidden="true"></div>';
  const source = String(model.image || '').trim();
  const image = /^https?:\/\//i.test(source) ?
    '<img class="equipment-image" src="' + escape(source) + '" alt="" loading="lazy" referrerpolicy="no-referrer">' : '';
  return '<div class="product-art">' + fallback + image + '<span class="stock">' + escape(label) + '</span></div>';
}

function validRange({start, end}) {
  const format = /^\d{4}-\d{2}-\d{2}$/;
  const length = dayCount(start, end);
  return format.test(start) && format.test(end) && start >= today() && Number.isInteger(length) && length > 0 && length <= 90;
}

function readRange(params, fallback) {
  const range = {start: params.get('start'), end: params.get('end')};
  if (validRange(range)) return range;
  if (fallback && validRange(fallback)) return fallback;
  const start = today();
  return {start, end: addDays(start, 2)};
}

function dateFields(range) {
  return field('取件日期', 'start', 'date', range.start, 'required min="' + today() + '"') +
    field('归还日期', 'end', 'date', range.end, 'required min="' + addDays(range.start, 1) + '"');
}

function useDates(form, onSubmit) {
  const {start, end} = form.elements;
  form.onchange = event => {
    if (event.target === start && start.value) {
      end.min = addDays(start.value, 1);
      if (end.value < end.min) end.value = end.min;
    }
  };
  form.onsubmit = event => {
    event.preventDefault();
    const values = valuesOf(form);
    if (!validRange(values)) {
      showError(form, new Error('请选择 1 到 90 天的租期，归还日期应晚于取件日期。'));
      return;
    }
    form.querySelector('.form-error').hidden = true;
    onSubmit(values);
  };
}

export async function equipment(ctx) {
  const range = readRange(ctx.params, ctx.state.catalogRange);
  ctx.state.catalogRange = range;
  const filters = ctx.state.equipmentFilters ??= {q: '', category: '', available: false};
  const title = heading('装备目录', '按型号找设备，查看哪台机器在你的租期有空。',
    link('档期查询', 'availability', range));
  const query = '<form class="panel query-bar" id="equipment-filter">' +
    field('型号或品牌', 'q', 'search', filters.q, 'placeholder="搜索装备"') +
    select('分类', 'category', [['', '全部分类'], ...categories.map(name => [name, name])], filters.category) +
    dateFields(range) + checkbox('只看整段可租', 'available', filters.available) + submit('查询') + formError + '</form>';
  const root = ctx.mount(title + query + '<div id="gear-results" aria-live="polite">' + empty('正在读取装备…') + '</div>');
  if (!root) return;
  useDates(root.querySelector('#equipment-filter'), values => {
    Object.assign(filters, {q: values.q.trim(), category: values.category, available: Boolean(values.available)});
    ctx.go('equipment', {start: values.start, end: values.end});
  });
  const models = await ctx.service.catalog(range.start, range.end) || [];
  if (!ctx.active()) return;
  const search = filters.q.toLowerCase();
  const shown = models.filter(model =>
    (!search || [model.name, model.brand].join(' ').toLowerCase().includes(search)) &&
    (!filters.category || artInfo(model)[0] === filters.category) &&
    (!filters.available || Number(model.availableCount) > 0));
  const cards = shown.map(model => '<article class="gear-card">' +
    art(model, Number(model.availableCount) > 0 ? '整段可租 ' + model.availableCount + ' 台' : '本时段无整段空闲') +
    '<div class="gear-copy"><h2>' + escape(model.name) + '</h2><p class="muted">' + escape(model.brand) + '</p>' +
    '<div class="gear-bottom"><div class="price">' + money(model.dayPrice) + ' <small>/ 天</small></div>' +
    link('看设备与档期', 'availability', {model: model.id, ...range}) + '</div></div></article>').join('');
  root.querySelector('#gear-results').innerHTML = '<div class="section-heading"><h2>型号列表</h2><p>' +
    shown.length + ' 个型号 · ' + shown.filter(model => Number(model.availableCount) > 0).length +
    ' 个整段可租</p></div><div class="gear-grid">' + (cards || empty('找不到符合条件的型号，可以换日期或清除筛选。')) + '</div>';
}

function availabilityParams(ctx, range) {
  const fromHot = ctx.params.get('from') === 'hot';
  const limit = Number(ctx.params.get('limit'));
  return {model: idOf(ctx.params.get('model')), ...range,
    from: fromHot ? 'hot' : '', limit: fromHot && hotLimits.includes(limit) ? limit : ''};
}

export async function availability(ctx) {
  const range = readRange(ctx.params, ctx.state.catalogRange);
  const params = availabilityParams(ctx, range);
  const title = heading('设备与档期', '按型号查机器，按序列号看单台日历。归还日不计入租期。', '',
    params.from ? back('热租榜', 'hot', {limit: params.limit}) : back('装备目录', 'equipment'));
  ctx.mount(title + empty('正在读取型号…'));
  const models = await ctx.service.catalog(range.start, range.end) || [];
  const model = models.find(row => String(row.id) === params.model);
  const options = [['', '请选择型号'], ...models.map(row => [row.id, row.name])];
  const query = '<form class="panel query-bar" id="availability-filter">' +
    select('装备型号', 'model', options, params.model, 'required') + dateFields(range) +
    submit('查看档期') + formError + '</form>';
  const result = model ? empty('正在读取该型号下的机器…') :
    empty(params.model ? '该型号当前不可查询，请重新选择型号。' : '选型号和租期后，这里会出现每台机器的档期。');
  const root = ctx.mount(title + query + '<div id="availability-results" class="stack" aria-live="polite">' + result + '</div>');
  if (!root) return;
  useDates(root.querySelector('#availability-filter'), values => ctx.go('availability', {...params,
    model: values.model, start: values.start, end: values.end,
  }));
  if (!model) return;

  const results = root.querySelector('#availability-results');
  let units;
  try {
    units = await ctx.service.calendars(model.id, range.start, range.end) || [];
  } catch (error) {
    if (ctx.active()) results.innerHTML = errorText(error);
    return;
  }
  if (!ctx.active()) return;
  const rows = units.map(unit => {
    const taken = unit.occupiedDates || [];
    const occupied = taken.slice(0, 5).map(date => String(date).slice(5)).join('、');
    return '<tr><td><strong>' + escape(unit.serialNo) + '</strong></td><td>' +
      tag(unit.allAvailable ? '整段可租' : '有日期已占', unit.allAvailable ? 'good' : 'warn') +
      '</td><td>' + escape(occupied || '—') + (taken.length > 5 ? ' 等 ' + taken.length + ' 天' : '') +
      '</td><td>' + button('查看日历', 'calendar', 'outline', unit.itemId) + '</td></tr>';
  }).join('');
  results.innerHTML = '<section class="panel"><div class="panel-header"><div><h2>' + escape(model.name) +
    '</h2><p>' + units.length + ' 台设备 · ' + units.filter(unit => unit.allAvailable).length +
    ' 台整段可租 · ' + money(model.dayPrice) + ' / 天</p></div><span id="model-rank"></span></div>' +
    (rows ? table(['设备序列号', '整段档期', '已占日期', '单台日历'], rows) :
      empty('该型号当前没有开放出租的设备。')) + '</section><section id="unit-calendar" class="panel" hidden></section>';
  ctx.service.rank(model.id).then(rank => {
    if (ctx.active() && rank != null) results.querySelector('#model-rank').innerHTML = tag('热租第 ' + rank + ' 名');
  }).catch(() => {});

  let request = 0;
  const calendar = results.querySelector('#unit-calendar');
  async function showUnit(id) {
    const unit = units.find(row => String(row.itemId) === id);
    if (!unit) return;
    const version = ++request;
    for (const control of results.querySelectorAll('[data-action="calendar"]')) {
      control.setAttribute('aria-pressed', String(control.dataset.id === id));
    }
    calendar.hidden = false;
    calendar.innerHTML = '<h2>' + escape(unit.serialNo) + '</h2>' + empty('正在读取单台档期…');
    try {
      const current = await ctx.service.calendar(id, range.start, range.end);
      if (!current) throw new Error('后端没有返回这台设备的档期。');
      if (!ctx.active() || version !== request) return;
      const available = new Set(current.availableDates || []);
      const occupied = new Set(current.occupiedDates || []);
      const days = Array.from({length: dayCount(range.start, range.end)}, (_, index) => {
        const date = addDays(range.start, index);
        const tone = available.has(date) ? 'good' : occupied.has(date) ? 'warn' : '';
        return '<li class="' + tone + '"><strong>' + date.slice(5) + '</strong><span>' +
          (tone === 'good' ? '可租' : tone === 'warn' ? '已占' : '未知') + '</span></li>';
      }).join('');
      calendar.innerHTML = '<div class="panel-header"><div><h2>单台日历 · ' + escape(current.serialNo) +
        '</h2><p>' + datesLabel(range.start, range.end) + '</p></div>' +
        (current.allAvailable ? link('去下单', 'checkout', {...params, item: id}, 'primary') :
          tag('租期内有占用，可改日期或换一台', 'warn')) + '</div><ul class="calendar-days">' + days + '</ul>';
    } catch (error) {
      if (ctx.active() && version === request) calendar.innerHTML = errorText(error);
    }
  }
  results.onclick = event => {
    const control = event.target.closest('[data-action="calendar"]');
    if (control) showUnit(control.dataset.id);
  };
  const retained = idOf(ctx.params.get('item'));
  if (retained) await showUnit(retained);
}

export async function checkout(ctx) {
  const range = {start: ctx.params.get('start'), end: ctx.params.get('end')};
  const params = availabilityParams(ctx, range);
  const item = idOf(ctx.params.get('item'));
  const title = heading('确认租赁', '核对设备、租期和费用，确认后提交订单。', '',
    back('设备与档期', 'availability', {...params, item}));
  ctx.mount(title + empty('正在核对设备和租期…'));
  if (!params.model || !item || !validRange(range)) {
    ctx.mount(title + empty('请从设备档期页选择一台整段可租的设备。'));
    return;
  }
  const [models, units] = await Promise.all([ctx.service.catalog(range.start, range.end),
    ctx.service.calendars(params.model, range.start, range.end)]);
  const model = models?.find(row => String(row.id) === params.model);
  const unit = units?.find(row => String(row.itemId) === item);
  if (!model || !unit?.allAvailable) {
    ctx.mount(title + empty('这台设备在所选日期已不可租，请返回档期页重查。'));
    return;
  }
  const length = dayCount(range.start, range.end);
  const rent = length * Number(model.dayPrice);
  const details = '<section class="panel stack"><h2>' + escape(model.name) + '</h2>' + facts([
    ['设备序列号', unit.serialNo], ['取件日', range.start], ['归还日', range.end], ['租赁天数', length + ' 天'],
  ]) + '</section>';
  const orderForm = '<section class="panel stack"><h2>订单费用</h2>' + costs([
    ['租金', rent], ['押金', model.depositAmount],
  ], ['应付合计', rent + Number(model.depositAmount)]) + '<form id="checkout-form" class="stack">' +
    textarea('备注（选填）', 'remark', '', 'maxlength="200"') + formError + submit('提交订单') + '</form></section>';
  const root = ctx.mount(title + '<div class="split-view">' + details + orderForm + '</div>');
  if (!root) return;
  const form = root.querySelector('#checkout-form');
  form.onsubmit = async event => {
    event.preventDefault();
    const control = form.querySelector('[type="submit"]');
    if (control.disabled) return;
    control.disabled = true;
    form.querySelector('.form-error').hidden = true;
    try {
      const response = await ctx.service.submit({
        itemId: unit.itemId, startDate: range.start, endDate: range.end, remark: valuesOf(form).remark.trim(),
      });
      if (!idOf(response?.id)) throw new Error('后端未返回订单编号。请到「我的订单」核对提交结果。');
      ctx.notify('订单已提交，档期已占用。');
      ctx.go('my-order', {id: response.id}, {replace: true});
    } catch (error) {
      if (ctx.active()) showError(form, error);
    } finally {
      control.disabled = false;
    }
  };
}

export async function hot(ctx) {
  const requested = Number(ctx.params.get('limit'));
  const limit = hotLimits.includes(requested) ? requested : 10;
  const title = heading('热租榜', '查看热门型号的租赁次数。', link('装备目录', 'equipment'));
  const control = '<div class="panel-header"><h2>热门型号</h2>' +
    select('榜单范围', 'limit', hotLimits.map(value => [value, '前 ' + value + ' 名']), limit) + '</div>';
  const root = ctx.mount(title + '<section class="panel">' + control + '<div id="hot-results">' +
    empty('正在读取热租榜…') + '</div></section>');
  if (!root) return;
  root.querySelector('[name="limit"]').onchange = event => ctx.go('hot', {limit: event.target.value}, {replace: true});
  const ranked = await ctx.service.hot(limit) || [];
  if (!ctx.active()) return;
  const rows = ranked.map(row => '<tr><td><strong>' + escape(row.rank) + '</strong></td><td>' + escape(row.modelName) +
    '<small>' + escape(row.brand) + '</small></td><td>' + escape(row.rentCount) + '</td><td>' + money(row.dayPrice) +
    '</td><td>' + link('看设备与档期', 'availability', {model: row.modelId, from: 'hot', limit}) + '</td></tr>').join('');
  root.querySelector('#hot-results').innerHTML = rows ?
    table(['排名', '型号', '租赁次数', '日租金', '档期'], rows) : empty('热租榜暂无记录。');
}
