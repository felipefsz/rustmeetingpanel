// Desempenho local honesto (docs/FAULT-INJECTION.md): latência
// comando -> frame SSE do overlay e CPU/memória em repouso, medidos no
// processo real, sem rede (proxy local 500, como fault-injection.cjs).
//   cargo build --release --locked && npm run test:perf-local
//   node tests/perf-local.cjs [--bin=...] [--idle-sec=10] [--samples=40]
// Limites do que isto prova: mede até o frame SSE chegar ao cliente
// (transporte servidor->overlay), NÃO o paint no OBS/navegador; CPU/RSS
// vêm de /proc (Linux; no Windows saem null e só a latência conta).
// Números são desta máquina — compare tendências, não absolutos.
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const net = require("node:net");

const args = process.argv.slice(2);
const opt = (name, fallback) => {
  const hit = args.find((a) => a.startsWith(`--${name}=`));
  return hit ? Number(hit.split("=")[1]) : fallback;
};
const binArg = args.find((a) => a.startsWith("--bin="))?.split("=")[1];
const releaseBin = path.join(__dirname, "..", "target", "release",
  process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
const bin = binArg || process.env.MEETINGPANEL_BIN || releaseBin;
if (!fs.existsSync(bin)) {
  console.error(`FAIL binário não encontrado: ${bin} (rode cargo build --release --locked antes)`);
  process.exit(2);
}
const idleSec = opt("idle-sec", 10);
const samples = opt("samples", 40);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function procStat(pid) {
  try {
    const stat = fs.readFileSync(`/proc/${pid}/stat`, "utf8");
    const fields = stat.slice(stat.lastIndexOf(")") + 2).split(" ");
    const status = fs.readFileSync(`/proc/${pid}/status`, "utf8");
    return {
      // utime+stime em ticks (USER_HZ=100 no Linux x86_64/arm64 usual).
      cpuTicks: Number(fields[11]) + Number(fields[12]),
      threads: Number(fields[17]),
      rssKb: Number(status.match(/VmRSS:\s+(\d+)/)?.[1]) || null,
      fds: fs.readdirSync(`/proc/${pid}/fd`).length,
    };
  } catch { return null; }
}
const percentile = (sorted, p) => sorted[Math.min(sorted.length - 1, Math.floor(p * sorted.length))];
function summarize(label, values) {
  const sorted = [...values].sort((a, b) => a - b);
  const mean = values.reduce((s, v) => s + v, 0) / values.length;
  const out = { n: values.length, meanMs: +mean.toFixed(2), p50Ms: +percentile(sorted, 0.5).toFixed(2),
    p95Ms: +percentile(sorted, 0.95).toFixed(2), maxMs: +sorted[sorted.length - 1].toFixed(2) };
  console.log(`${label}: n=${out.n} média=${out.meanMs}ms p50=${out.p50Ms}ms p95=${out.p95Ms}ms max=${out.maxMs}ms`);
  return out;
}

(async () => {
  const proxy = net.createServer((socket) => {
    socket.once("data", () => socket.end(
      "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"));
    socket.on("error", () => {});
  });
  await new Promise((r) => proxy.listen(36557, "127.0.0.1", r));
  const proxyPort = proxy.address().port;

  const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-perf-"));
  fs.mkdirSync(path.join(root, "storage"), { recursive: true });
  fs.writeFileSync(path.join(root, "storage/state.json"), "{}");
  const port = 40529; // pool fixo aprovado (AGENTS.md)
  const bootStart = performance.now();
  const child = spawn(bin, [], {
    env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
      MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_LAN: "0",
      HTTPS_PROXY: `http://127.0.0.1:${proxyPort}`, HTTP_PROXY: `http://127.0.0.1:${proxyPort}`,
      NO_PROXY: "127.0.0.1,localhost" },
    stdio: "ignore",
  });
  const base = `http://127.0.0.1:${port}`;
  let failures = 0;
  try {
    let up = false;
    while (!up && performance.now() - bootStart < 20000) {
      try { up = (await fetch(`${base}/api/health`)).ok; } catch {}
      if (!up) await sleep(100);
    }
    if (!up) { console.log("FAIL servidor não subiu"); process.exit(1); }
    const bootMs = performance.now() - bootStart;
    console.log(`perf-local bin=${bin}`);
    console.log(`boot->health: ${bootMs.toFixed(0)}ms (inclui spawn; root vazio, upstream 500)`);

    // Repouso sem clientes (só o tick do timer parado + tarefas de fundo).
    await sleep(1000); // backup do boot/catalog assentam
    const idle0 = procStat(child.pid);
    const idleStart = Date.now();
    await sleep(idleSec * 1000);
    const idle1 = procStat(child.pid);
    const idleWallSec = (Date.now() - idleStart) / 1000;
    let idle = null;
    if (idle0 && idle1) {
      const cpuSec = (idle1.cpuTicks - idle0.cpuTicks) / 100;
      idle = { sec: +idleWallSec.toFixed(1), cpuPercentOneCore: +(100 * cpuSec / idleWallSec).toFixed(3),
        rssKbStart: idle0.rssKb, rssKbEnd: idle1.rssKb, threads: idle1.threads, fds: idle1.fds };
      console.log(`repouso ${idle.sec}s sem clientes: CPU=${idle.cpuPercentOneCore}% de 1 núcleo ` +
        `RSS=${idle.rssKbStart}->${idle.rssKbEnd} kB threads=${idle.threads} fd=${idle.fds}`);
    } else {
      console.log("repouso: /proc indisponível nesta plataforma (CPU/RSS não medidos)");
    }

    // SSE do overlay aberto: comando -> frame com a revisão nova.
    const controller = new AbortController();
    const response = await fetch(`${base}/api/events?client=overlay&clientId=perf-local`,
      { signal: controller.signal });
    if (!response.ok) { console.log(`FAIL SSE status=${response.status}`); process.exit(1); }
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = "";
    const waiters = [];
    (async () => {
      try {
        for (;;) {
          const { value, done } = await reader.read();
          if (done) break;
          buffer += decoder.decode(value, { stream: true });
          let cut;
          while ((cut = buffer.indexOf("\n\n")) >= 0) {
            const frame = buffer.slice(0, cut);
            buffer = buffer.slice(cut + 2);
            const match = frame.match(/"revision":(\d+)/);
            if (match) {
              const revision = Number(match[1]);
              for (let i = waiters.length - 1; i >= 0; i--) {
                if (revision > waiters[i].after) {
                  waiters[i].resolve(performance.now());
                  waiters.splice(i, 1);
                }
              }
            }
          }
        }
      } catch {}
    })();
    const stateNow = async () => (await (await fetch(`${base}/api/state`)).json());
    let revision = (await stateNow()).revision;
    await sleep(300); // frame inicial do SSE

    const postLat = [], sseLat = [];
    for (let i = 0; i < samples; i++) {
      const arrived = new Promise((resolve) => waiters.push({ after: revision, resolve }));
      const t0 = performance.now();
      const res = await fetch(`${base}/api/action`, {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-MeetingPanel-Action": "1" },
        body: JSON.stringify({ action: i % 2 ? "hide" : "cover" }),
      });
      const body = await res.json();
      postLat.push(performance.now() - t0);
      const frameAt = await Promise.race([arrived, sleep(5000).then(() => null)]);
      if (frameAt === null) { console.log(`FAIL amostra ${i}: frame SSE não chegou em 5s`); failures++; break; }
      sseLat.push(frameAt - t0);
      revision = body.state?.revision ?? body.revision ?? revision + 1;
      await sleep(50);
    }
    const post = summarize("POST /api/action (resposta)", postLat);
    const sse = summarize("comando -> frame SSE overlay", sseLat);
    if (sse.p95Ms > 500) { console.log("FAIL p95 comando->SSE acima de 500ms local"); failures++; }

    const getLat = [];
    let stateBytes = 0;
    for (let i = 0; i < samples; i++) {
      const t0 = performance.now();
      const text = await (await fetch(`${base}/api/state`)).text();
      getLat.push(performance.now() - t0);
      stateBytes = Buffer.byteLength(text);
    }
    const get = summarize(`GET /api/state (${stateBytes} B)`, getLat);

    // Repouso com overlay conectado (ping SSE a cada 15 s incluso se a
    // janela cobrir; com idle curto pode não cobrir — dito no relatório).
    const withSse0 = procStat(child.pid);
    const withSseStart = Date.now();
    await sleep(Math.min(idleSec, 10) * 1000);
    const withSse1 = procStat(child.pid);
    let idleSse = null;
    if (withSse0 && withSse1) {
      const wall = (Date.now() - withSseStart) / 1000;
      idleSse = { sec: +wall.toFixed(1),
        cpuPercentOneCore: +(100 * ((withSse1.cpuTicks - withSse0.cpuTicks) / 100) / wall).toFixed(3),
        rssKb: withSse1.rssKb, threads: withSse1.threads, fds: withSse1.fds };
      console.log(`repouso ${idleSse.sec}s com overlay SSE: CPU=${idleSse.cpuPercentOneCore}% de 1 núcleo ` +
        `RSS=${idleSse.rssKb} kB threads=${idleSse.threads} fd=${idleSse.fds}`);
    }
    controller.abort();
    console.log(JSON.stringify({ bootMs: +bootMs.toFixed(0), idle, idleSse, post, sse, get, stateBytes }));
  } finally {
    child.kill("SIGKILL");
    proxy.close();
    fs.rmSync(root, { recursive: true, force: true });
  }
  console.log(failures ? `FAIL perf-local: ${failures}` : "PASS perf-local");
  process.exit(failures ? 1 : 0);
})().catch((error) => { console.error(error); process.exit(1); });
