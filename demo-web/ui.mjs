export const escape = value => String(value ?? '').replace(/[&<>"']/g, char => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
})[char]);
export const idOf = value => /^\d+$/.test(value ?? '') ? String(value) : '';
export const money = value => value != null && Number.isFinite(Number(value))
  ? '¥' + Number(value).toLocaleString('zh-CN', {maximumFractionDigits: 2})
  : '—';
export const stamp = value => value ? escape(String(value).replace('T', ' ').slice(0, 16)) : '—';
export const datesLabel = (start, end) => escape(start || '—') + ' 至 ' + escape(end || '—');

export function href(page, params = {}) {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value != null && value !== '') query.set(key, String(value));
  }
  return '#/' + page + (query.size ? '?' + query : '');
}
export function link(label, page, params, style = 'outline') {
  return '<a class="button compact ' + style + '" href="' + escape(href(page, params)) + '">' + escape(label) + '</a>';
}
export function button(label, action, style = 'outline', id) {
  return '<button type="button" class="button compact ' + style + '" data-action="' + action + '"' +
    (id == null ? '' : ' data-id="' + escape(id) + '"') + '>' + escape(label) + '</button>';
}
export const submit = (label, style = 'primary') =>
  '<button type="submit" class="button compact ' + style + '">' + escape(label) + '</button>';
export const back = (label, page, params) =>
  '<a class="back-link" href="' + escape(href(page, params)) + '">‹ ' + escape(label) + '</a>';

export function heading(title, description = '', actions = '', caption = '') {
  return (caption ? '<div class="page-caption">' + caption + '</div>' : '') +
    '<header class="page-head"><div><h1>' + escape(title) + '</h1>' +
    (description ? '<p>' + escape(description) + '</p>' : '') + '</div>' +
    (actions ? '<div class="page-actions">' + actions + '</div>' : '') + '</header>';
}
export const tag = (label, tone = '') =>
  '<span class="tag ' + tone + '">' + escape(label) + '</span>';
export const empty = message => '<div class="empty">' + escape(message) + '</div>';
export const errorText = error => '<p class="notice error" role="alert">' + escape(error.message) + '</p>';
export const formError = '<p class="form-error" role="alert" hidden></p>';
export function showError(form, error) {
  const message = form.querySelector('.form-error');
  message.textContent = error.message;
  message.hidden = false;
}

export const valuesOf = form => Object.fromEntries(new FormData(form));
export const field = (label, name, type = 'text', value = '', attributes = '') =>
  '<label>' + escape(label) + '<input type="' + type + '" name="' + name + '" value="' + escape(value) + '" ' + attributes + '></label>';
export const textarea = (label, name, value = '', attributes = '') =>
  '<label>' + escape(label) + '<textarea name="' + name + '" ' + attributes + '>' + escape(value) + '</textarea></label>';
export const select = (label, name, options, chosen, attributes = '') =>
  '<label>' + escape(label) + '<select name="' + name + '" ' + attributes + '>' + options.map(([id, title]) =>
    '<option value="' + escape(id) + '"' + (String(id) === String(chosen) ? ' selected' : '') + '>' + escape(title) + '</option>').join('') + '</select></label>';
export const checkbox = (label, name, checked) =>
  '<label class="checkbox"><input type="checkbox" name="' + name + '"' + (checked ? ' checked' : '') + '>' + escape(label) + '</label>';

export const table = (headers, rows) => '<div class="table-wrap" tabindex="0"><table><thead><tr>' +
  headers.map(label => '<th scope="col">' + escape(label) + '</th>').join('') + '</tr></thead><tbody>' + rows + '</tbody></table></div>';

export const tabs = (label, entries, active) => '<nav class="subnav" aria-label="' + escape(label) + '">' +
  entries.map(([page, title]) => '<a href="' + escape(href(page)) + '"' + (page === active ? ' aria-current="page"' : '') + '>' +
    escape(title) + '</a>').join('') + '</nav>';

export const facts = values => '<dl class="facts">' + values.map(([label, value]) =>
  '<div><dt>' + escape(label) + '</dt><dd>' + escape(value ?? '—') + '</dd></div>').join('') + '</dl>';
export const costs = (rows, total) => '<dl class="costs">' + rows.map(([label, amount]) =>
  '<div><dt>' + escape(label) + '</dt><dd>' + money(amount) + '</dd></div>').join('') +
  (total ? '<div class="total"><dt>' + escape(total[0]) + '</dt><dd>' + money(total[1]) + '</dd></div>' : '') + '</dl>';

export const orderStates = ['', '待支付', '待取件', '使用中', '待验收', '已完成', '已取消'];
export const depositStates = ['', '未冻结', '冻结中', '已退回', '已扣减'];
export const orderTag = order => tag(orderStates[order.status] || order.statusText || '未知状态',
  [1, 2, 4].includes(order.status) ? 'warn' : [3, 5].includes(order.status) ? 'good' : '');
