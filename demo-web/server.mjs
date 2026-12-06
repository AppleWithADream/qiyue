import {createServer, request} from 'node:http';
import {readFile} from 'node:fs/promises';
import {execFile} from 'node:child_process';

const port = Number(process.env.QIYUE_WEB_PORT || 4176);
const backend = Number(process.env.QIYUE_API_PORT || 8090);
const loopbackHosts = new Set(['127.0.0.1:' + port,'localhost:' + port]);
const files = new Map([
  ['/', ['index.html','text/html; charset=utf-8']],
  ['/styles.css',['styles.css','text/css; charset=utf-8']],
  ['/app.mjs',['app.mjs','text/javascript; charset=utf-8']],
  ['/service.mjs',['service.mjs','text/javascript; charset=utf-8']],
  ['/ui.mjs',['ui.mjs','text/javascript; charset=utf-8']],
  ['/equipment.mjs',['equipment.mjs','text/javascript; charset=utf-8']],
  ['/orders.mjs',['orders.mjs','text/javascript; charset=utf-8']],
  ['/finance.mjs',['finance.mjs','text/javascript; charset=utf-8']],
  ['/merchant.mjs',['merchant.mjs','text/javascript; charset=utf-8']],
  ['/assets/studio.png',['assets/studio.png','image/png']],
  ['/assets/equipment.png',['assets/equipment.png','image/png']],
]);
const routes = {
  GET: /^\/(user\/(booking\/(models|calendar\/(model\/)?\d+)|order\/(list|\d+(\/deposit(\/logs)?)?)|hot\/(top|rank\/\d+))|admin\/(order\/(list|\d+\/dispute)|deposit\/\d+(\/logs)?|item\/(model\/(list|\d+)|list)|reconcile\/(deposit|booking|deposit-log)))$/,
  POST: /^\/(user\/(login|logout|sendCode|order\/(submit|(pay|return)\/\d+))|admin\/(login|item(\/model)?|order\/(\d+\/take|check|dispute\/close)|deposit\/\d+\/(unfreeze|deduct)|reconcile\/rebuild-hot|ops\/scan-(overdue|timeout)))$/,
  PUT: /^\/admin\/item(\/model)?$/,
  DELETE: /^\/admin\/item\/model\/\d+$/,
};

function fail(res, status, msg) {
  res.writeHead(status, {'Content-Type':'application/json; charset=utf-8'});
  res.end(JSON.stringify({code:status,msg}));
}

async function readiness(res) {
  const address = '127.0.0.1:' + backend;
  try {
    const reply = await fetch('http://' + address + '/user/order/list', {signal:AbortSignal.timeout(2500)});
    const body = await reply.json();
    if (![200,401].includes(reply.status) || ![200,401].includes(body?.code)) throw new Error('unexpected backend');
    res.writeHead(200,{'Content-Type':'application/json; charset=utf-8'});
    res.end(JSON.stringify({code:200,data:{address}}));
  } catch {
    fail(res,503,'无法连接 ' + address + ' 的器约后端。请启动 QiyueApplication 后重新连接。');
  }
}

createServer(async (req,res) => {
  const host = req.headers.host;
  res.setHeader('Cache-Control','no-store');
  res.setHeader('X-Content-Type-Options','nosniff');
  if (!loopbackHosts.has(host) || (req.headers.origin && req.headers.origin !== 'http://' + host)) {
    return fail(res,403,'请从器约的本机地址打开页面。');
  }
  if (!req.url?.startsWith('/') || req.url.startsWith('//')) return fail(res,400,'请求地址无效。');
  const url = new URL(req.url,'http://' + host);
  if (url.pathname === '/api/status' && req.method === 'GET') return readiness(res);
  const file = files.get(url.pathname);
  if (file && req.method === 'GET') {
    try {
      const bytes = await readFile(new URL(file[0],import.meta.url));
      res.writeHead(200,{'Content-Type':file[1]});
      res.end(bytes);
    } catch { fail(res,404,'页面文件无法读取。'); }
    return;
  }
  const endpoint = url.pathname.slice(4);
  if (!url.pathname.startsWith('/api/') || !routes[req.method]?.test(endpoint)) return fail(res,404,'该接口未接入器约前端。');
  const headers = {'accept':'application/json'};
  for (const name of ['token','content-type','content-length']) {
    if (req.headers[name]) headers[name] = req.headers[name];
  }
  const upstream = request({host:'127.0.0.1',port:backend,method:req.method,path:endpoint+url.search,headers}, reply => {
    res.writeHead(reply.statusCode,{'Content-Type':'application/json; charset=utf-8'});
    reply.on('error',()=>res.destroy());
    reply.pipe(res);
  });
  upstream.setTimeout(30000,()=>upstream.destroy(new Error('timeout')));
  upstream.on('error', error => {
    if (res.headersSent) res.destroy();
    else if (error.message === 'timeout') fail(res,504,'后端响应超时，请刷新记录确认结果。');
    else fail(res,502,'未连接器约后端，请启动本机的 QiyueApplication。');
  });
  res.on('close',()=>upstream.destroy());
  req.pipe(upstream);
}).listen(port,'127.0.0.1',()=>{
  const url = 'http://127.0.0.1:' + port + '/';
  console.log('器约 ' + url + ' → Java 后端 127.0.0.1:' + backend);
  if (process.platform === 'win32' && process.argv.includes('--open')) {
    execFile('explorer.exe',[url],{windowsHide:true},()=>{});
  }
});
