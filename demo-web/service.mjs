const DAY = 86400000;
export const today = () => {
  const now = new Date();
  return new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
};
export const addDays = (date, days) => new Date(Date.parse(date) + days * DAY).toISOString().slice(0, 10);
export const dayCount = (start, end) => (Date.parse(end) - Date.parse(start)) / DAY;

const params = data => '?' + new URLSearchParams(data);
export function liveService(auth, onSessionExpired) {
  async function call(path, method = 'GET', data) {
    const role = path.startsWith('/admin/') ? 'admin' : 'user';
    const session = auth[role];
    const headers = {};
    if (session?.token) headers.token = session.token;
    if (data) headers['Content-Type'] = 'application/json';
    let response;
    try {
      response = await fetch('/api' + path, {method, headers, body: data ? JSON.stringify(data) : undefined});
    } catch {
      throw new Error('连接中断，请确认前端和后端仍在运行。提交类操作请先刷新核对结果。');
    }
    const body = await response.json().catch(() => null);
    if (!response.ok || body?.code !== 200) {
      const error = new Error(body?.msg || '器约后端返回异常，请检查服务状态。');
      error.code = body?.code || response.status;
      if (error.code === 401 && session && auth[role] === session) {
        delete auth[role];
        onSessionExpired(role);
      }
      throw error;
    }
    return body.data;
  }
  return {
    async status() {
      let response;
      try { response = await fetch('/api/status', {signal:AbortSignal.timeout(4200)}); }
      catch { throw new Error('无法连接器约本机站点。请确认前端服务仍在运行。'); }
      const body = await response.json().catch(()=>null);
      if (!response.ok || body?.code !== 200) throw new Error(body?.msg || '后端状态无法确认，请重新连接。');
      return body.data;
    },
    login: (role, fields) => call(role === 'admin' ? '/admin/login' : '/user/login', 'POST', fields),
    logout: () => call('/user/logout', 'POST'),
    code: phone => call('/user/sendCode' + params({phone}), 'POST'),
    catalog: (start, end) => call('/user/booking/models' + params({start, end})),
    calendars: (id, start, end) => call('/user/booking/calendar/model/' + id + params({start, end})),
    calendar: (id, start, end) => call('/user/booking/calendar/' + id + params({start, end})),
    hot: topN => call('/user/hot/top' + params({topN})),
    rank: id => call('/user/hot/rank/' + id),
    orders: role => call('/' + role + '/order/list'),
    orderDetail: id => call('/user/order/' + id),
    submit: data => call('/user/order/submit', 'POST', data),
    pay: id => call('/user/order/pay/' + id, 'POST'),
    returnOrder: id => call('/user/order/return/' + id, 'POST'),
    take: id => call('/admin/order/' + id + '/take', 'POST'),
    check: data => call('/admin/order/check', 'POST', data),
    dispute: id => call('/admin/order/' + id + '/dispute'),
    closeDispute: data => call('/admin/order/dispute/close', 'POST', data),
    deposit: (role, id) => call(role === 'admin' ? '/admin/deposit/' + id : '/user/order/' + id + '/deposit'),
    logs: (role, id) => call(role === 'admin' ? '/admin/deposit/' + id + '/logs' : '/user/order/' + id + '/deposit/logs'),
    unfreeze: (id, remark) => call('/admin/deposit/' + id + '/unfreeze' + params({remark}), 'POST'),
    deduct: (id, deduct, reason) => call('/admin/deposit/' + id + '/deduct' + params({deduct,reason}), 'POST'),
    models: () => call('/admin/item/model/list'),
    model: id => call('/admin/item/model/' + id),
    deleteModel: id => call('/admin/item/model/' + id, 'DELETE'),
    items: id => call('/admin/item/list' + params({modelId:id})),
    saveModel: data => call('/admin/item/model', data.id ? 'PUT' : 'POST', data),
    saveItem: data => call('/admin/item', data.id ? 'PUT' : 'POST', data),
    reconcile: kind => call('/admin/reconcile/' + kind),
    rebuildHot: () => call('/admin/reconcile/rebuild-hot', 'POST'),
    scan: kind => call('/admin/ops/scan-' + kind, 'POST'),
  };
}
